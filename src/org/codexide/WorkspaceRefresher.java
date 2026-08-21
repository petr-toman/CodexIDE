package org.codexide;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.codexide.codex.event.CodexEventListener;
import org.codexide.codex.model.ThreadItem;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.resources.WorkspaceJob;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.Status;

/**
 * Keeps the Eclipse UI in sync with files Codex touches. Listens (for every
 * thread of the shared session) to completed items:
 *
 * <ul>
 * <li>{@code fileChange} : refreshes the parent container of each changed
 * path (covers creation, modification and deletion of the file);</li>
 * <li>{@code commandExecution} : a shell command can touch anything under its
 * working directory, so the project containing the command's {@code cwd} is
 * refreshed in depth (the whole workspace when the cwd is the workspace root
 * or unknown).</li>
 * </ul>
 *
 * <p>Callbacks arrive on the transport reader thread; requests are coalesced
 * and executed shortly after in a single background {@link WorkspaceJob}, so a
 * burst of commands triggers one refresh, not one per command. Paths outside
 * any open project are ignored.
 */
public final class WorkspaceRefresher implements CodexEventListener {

    private static final long COALESCE_DELAY_MS = 500;

    private final Object lock = new Object();
    /** Guarded by {@link #lock}: absolute paths of individually changed files. */
    private final Set<String> pendingFiles = new LinkedHashSet<String>();
    /** Guarded by {@link #lock}: cwd of executed commands (deep refresh). */
    private final Set<String> pendingDirs = new LinkedHashSet<String>();
    /** Guarded by {@link #lock}: a command without cwd → refresh everything. */
    private boolean pendingFullRefresh;
    private boolean scheduled;

    private final WorkspaceJob job = new WorkspaceJob("Refreshing resources modified by Codex") {
        @Override
        public IStatus runInWorkspace(final IProgressMonitor monitor) {
            refreshPending(monitor);
            return Status.OK_STATUS;
        }
    };

    public WorkspaceRefresher() {
        job.setRule(ResourcesPlugin.getWorkspace().getRoot());
        job.setSystem(true);
    }

    @Override
    public void onItemCompleted(final ThreadItem item, final JSONObject params) {
        if (item == null) {
            return;
        }
        if (item.isType("fileChange")) {
            final JSONArray changes = item.raw().optJSONArray("changes");
            if (changes == null) {
                return;
            }
            boolean added = false;
            synchronized (lock) {
                for (int i = 0; i < changes.size(); i++) {
                    final JSONObject change = changes.optJSONObject(i);
                    final String path = change == null ? null : change.optString("path", null);
                    if (path != null && !path.isEmpty()) {
                        pendingFiles.add(path);
                        added = true;
                    }
                }
            }
            if (added) {
                schedule();
            }
        } else if (item.isType("commandExecution")) {
            final String cwd = item.raw().optString("cwd", null);
            synchronized (lock) {
                if (cwd != null && !cwd.isEmpty()) {
                    pendingDirs.add(cwd);
                } else {
                    pendingFullRefresh = true;
                }
            }
            schedule();
        }
    }

    private void schedule() {
        synchronized (lock) {
            if (scheduled) {
                return;
            }
            scheduled = true;
        }
        job.schedule(COALESCE_DELAY_MS);
    }

    /** Drains the pending requests and refreshes each target once. */
    private void refreshPending(final IProgressMonitor monitor) {
        final List<String> files;
        final List<String> dirs;
        final boolean full;
        synchronized (lock) {
            scheduled = false;
            files = new ArrayList<String>(pendingFiles);
            dirs = new ArrayList<String>(pendingDirs);
            full = pendingFullRefresh;
            pendingFiles.clear();
            pendingDirs.clear();
            pendingFullRefresh = false;
        }
        final IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
        if (full) {
            refresh(root, IResource.DEPTH_INFINITE, monitor);
            return;
        }
        // Deep targets first (command cwds → projects)…
        final Set<IResource> deepTargets = new LinkedHashSet<IResource>();
        for (final String dir : dirs) {
            final IResource target = containerFor(root, dir);
            if (target instanceof IWorkspaceRoot) {
                refresh(root, IResource.DEPTH_INFINITE, monitor);
                return;
            }
            if (target != null) {
                deepTargets.add(target);
            }
        }
        for (final IResource target : deepTargets) {
            refresh(target, IResource.DEPTH_INFINITE, monitor);
        }
        // …then individual files not already covered by a deep refresh.
        final Set<IResource> fileTargets = new LinkedHashSet<IResource>();
        for (final String path : files) {
            final IResource target = resourceForFile(root, path);
            if (target != null && !coveredBy(target, deepTargets)) {
                fileTargets.add(target);
            }
        }
        for (final IResource target : fileTargets) {
            refresh(target, IResource.DEPTH_ONE, monitor);
        }
    }

    private static void refresh(final IResource target, final int depth, final IProgressMonitor monitor) {
        try {
            target.refreshLocal(depth, monitor);
        } catch (final CoreException ex) {
            CodexPlugin.log(IStatus.WARNING, "Unable to refresh " + target.getFullPath(), ex);
        }
    }

    private static boolean coveredBy(final IResource target, final Set<IResource> deepTargets) {
        for (final IResource deep : deepTargets) {
            if (deep.getFullPath().isPrefixOf(target.getFullPath())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Project (or workspace root) to deep-refresh for a command working
     * directory. Null when the directory lies outside every open project.
     */
    private static IResource containerFor(final IWorkspaceRoot root, final String rawPath) {
        final IPath location = new Path(new java.io.File(rawPath).getAbsolutePath());
        final IContainer container = root.getContainerForLocation(location);
        if (container == null || container instanceof IWorkspaceRoot) {
            return container;
        }
        final IProject project = container.getProject();
        return project != null ? project : container;
    }

    /**
     * Workspace resource to refresh for a changed file path: its parent
     * container (covers creation, modification and deletion of the file in
     * one DEPTH_ONE refresh). Null when the path lies outside every open
     * project.
     */
    private static IResource resourceForFile(final IWorkspaceRoot root, final String rawPath) {
        final IPath location = new Path(new java.io.File(rawPath).getAbsolutePath());
        if (location.toFile().isDirectory()) {
            return root.getContainerForLocation(location);
        }
        final IFile file = root.getFileForLocation(location);
        return file == null ? null : file.getParent();
    }
}

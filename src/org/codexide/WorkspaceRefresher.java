package org.codexide;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.codexide.codex.event.CodexEventListener;
import org.codexide.codex.model.ThreadItem;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;
import org.eclipse.core.resources.IFile;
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

/** Refreshes changed paths and the affected directory of a command that may have written files. */
public final class WorkspaceRefresher implements CodexEventListener {

    private static final long COALESCE_DELAY_MS = 500;

    private final Object lock = new Object();
    /** Guarded by {@link #lock}: absolute paths of individually changed files. */
    private final Set<String> pendingFiles = new LinkedHashSet<>();
    private final Set<String> pendingDirectories = new LinkedHashSet<>();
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
            if (added) { schedule(); }
        } else if (item.isType("commandExecution") && !isReadOnly(item.raw().optJSONArray("commandActions"))) {
            final String cwd = item.raw().optString("cwd", "");
            if (!cwd.isBlank()) {
                synchronized (lock) { pendingDirectories.add(cwd); }
                schedule();
            }
        }
    }

    static boolean isReadOnly(final JSONArray actions) {
        if (actions == null || actions.size() == 0) { return false; }
        for (int i = 0; i < actions.size(); i++) {
            final JSONObject action = actions.optJSONObject(i);
            if (action == null) { return false; }
            final String type = action.optString("type", "");
            if (!"read".equals(type) && !"listFiles".equals(type) && !"search".equals(type)) { return false; }
        }
        return true;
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
        final List<String> directories;
        synchronized (lock) {
            scheduled = false;
            files = new ArrayList<>(pendingFiles);
            directories = new ArrayList<>(pendingDirectories);
            pendingFiles.clear();
            pendingDirectories.clear();
        }
        final IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
        final Set<IResource> targets = new LinkedHashSet<>();
        for (final String path : files) {
            final IResource target = resourceForFile(root, path);
            if (target != null) { targets.add(target); }
        }
        for (final String directory : directories) {
            if (monitor.isCanceled()) { return; }
            final var location = new Path(new java.io.File(directory).getAbsolutePath());
            final var target = root.getContainerForLocation(location);
            if (target == null || target instanceof IWorkspaceRoot) { continue; }
            refresh(target, IResource.DEPTH_INFINITE, monitor);
            targets.removeIf(file -> target.getFullPath().isPrefixOf(file.getFullPath()));
        }
        for (final IResource target : targets) {
            if (monitor.isCanceled()) { return; }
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

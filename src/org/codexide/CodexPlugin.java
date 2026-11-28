package org.codexide;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.codexide.audio.AudioTranscriptionPreferences;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.BundleContext;

/**
 * Plugin activator. Owns the single {@link CodexUiSession} shared by every Codex view and command
 * in the workbench: one spawned {@code codex app-server} process for the whole IDE.
 *
 * <p>
 * The session is created and connected on first use ({@link #whenConnected}); {@link #start} kicks
 * off a first connection attempt so the model catalog is cached at plugin startup. Connection
 * callbacks are delivered on the SWT UI thread. A failed connection (e.g. {@code codex} CLI not on
 * the PATH) is retried on the next {@link #whenConnected} call.
 *
 * <p>
 * While the plugin is active, every {@code java.util.logging} record of level WARNING or above
 * emitted under {@code org.codexide.codex} (transport, RPC, UI) is forwarded to the platform log,
 * i.e. the Error Log view.
 */
public final class CodexPlugin extends AbstractUIPlugin {

    public static final String PLUGIN_ID = "org.codexide";
    static final String PREF_ENABLE_DESKTOP_BROWSER_TOOLS = "enableDesktopBrowserTools";
    static final String PREF_BENCHMARK_CWD = "threadStartBenchmarkCwd";
    static final String PREF_BENCHMARK_SANDBOX = "threadStartBenchmarkSandbox";
    static final String PREF_BENCHMARK_BROWSER_TOOLS = "threadStartBenchmarkBrowserTools";
    static final String PREF_BENCHMARK_MEDIAN = "threadStartBenchmarkMedian";
    /**
     * User overrides for experimental feature flags, serialized as {@code name=true|false}
     * entries separated by newlines. Applied at codex spawn via {@code -c features.<name>=...},
     * because the runtime {@code experimentalFeature/enablement/set} API does not persist and is
     * not reflected by {@code experimentalFeature/list} (see {@link ExperimentalFeaturesPreferencePage}).
     */
    static final String PREF_EXPERIMENTAL_FEATURE_OVERRIDES = "experimentalFeatureOverrides";

    /** Marker type declared in plugin.xml, shown in the Problems view. */
    public static final String MARKER_TYPE = PLUGIN_ID + ".codexProblem";

    private enum ConnectState {
        NOT_STARTED, CONNECTING, CONNECTED, FAILED
    }

    private static volatile CodexPlugin instance;

    private final Object connectLock = new Object();
    private CodexUiSession session;
    private ConnectState connectState = ConnectState.NOT_STARTED;
    private Exception connectError;
    private final List<Consumer<Exception>> pendingCallbacks = new ArrayList<Consumer<Exception>>();
    /** Guards the one-time attachment of the session-wide listeners to the client. */
    private boolean sessionListenersAttached;

    /** Strong reference: JUL only keeps weak references to its loggers. */
    private Logger julRootLogger;
    private Handler julBridge;

    public static CodexPlugin getDefault() {
        return instance;
    }

    @Override
    public void start(final BundleContext context) throws Exception {
        super.start(context);
        instance = this;
        getPreferenceStore().setDefault(PREF_ENABLE_DESKTOP_BROWSER_TOOLS, true);
        ConversationPreferences.initialize(getPreferenceStore());
        getPreferenceStore().setDefault(PREF_EXPERIMENTAL_FEATURE_OVERRIDES, "");
        AudioTranscriptionPreferences.initializeDefaults(getPreferenceStore());
        installJulBridge();
        // Software-rasterizing the plan icons is slow, so the whole set is built once here rather
        // than on first paint of a Plan tab.
        if (PlatformUI.isWorkbenchRunning()) {
            final Display ui = PlatformUI.getWorkbench().getDisplay();
            ui.asyncExec(() -> {
                if (ui.isDisposed() || instance != this) { return; }
                PlanStepIcons.initialize(ui);
                whenConnected(error -> { /* model catalog is warmed on the session worker */ });
            });
        }
    }

    /** Persist local choices immediately, rather than depending on a clean workbench shutdown. */
    static void flushPreferences() {
        final CodexPlugin plugin = getDefault();
        if (plugin == null) { return; }
        try {
            if (plugin.getPreferenceStore() instanceof org.eclipse.jface.preference.IPersistentPreferenceStore) {
                ((org.eclipse.jface.preference.IPersistentPreferenceStore) plugin.getPreferenceStore()).save();
            }
        } catch (final java.io.IOException ex) {
            log(IStatus.WARNING, "Unable to persist Codex preferences", ex);
        }
    }

    @Override
    public void stop(final BundleContext context) throws Exception {
        removeJulBridge();
        final CodexUiSession toClose;
        synchronized (connectLock) {
            toClose = session;
            session = null;
            connectState = ConnectState.NOT_STARTED;
            sessionListenersAttached = false;
            pendingCallbacks.clear();
        }
        if (toClose != null) {
            toClose.close();
        }
        PlanStepIcons.dispose();
        ConversationTabIcons.dispose();
        instance = null;
        super.stop(context);
    }

    /** The shared session (created lazily; may not be connected yet). */
    public CodexUiSession session() {
        synchronized (connectLock) {
            if (session == null) {
                session = new CodexUiSession(PlatformUI.getWorkbench().getDisplay());
            }
            return session;
        }
    }

    /**
     * Ensures the App Server connection is established, then invokes {@code callback} on the SWT UI
     * thread with null on success or the connection failure. Safe to call from any thread and any
     * number of times; a previous failure triggers a fresh connection attempt.
     */
    public void whenConnected(final Consumer<Exception> callback) {
        final Display display = PlatformUI.getWorkbench().getDisplay();
        final CodexUiSession target = session();
        boolean startConnect = false;
        Exception immediate = null;
        boolean invokeNow = false;
        synchronized (connectLock) {
            if (connectState == ConnectState.CONNECTED && !target.isConnected()) {
                connectState = ConnectState.FAILED;
                sessionListenersAttached = false;
            }
            switch (connectState) {
            case CONNECTED:
                invokeNow = true;
                break;
            case CONNECTING:
                pendingCallbacks.add(callback);
                break;
            case FAILED:
            case NOT_STARTED:
            default:
                connectState = ConnectState.CONNECTING;
                connectError = null;
                pendingCallbacks.add(callback);
                startConnect = true;
                break;
            }
            immediate = connectError;
        }
        if (invokeNow) {
            final Exception error = immediate;
            display.asyncExec(new Runnable() {
                @Override
                public void run() {
                    callback.accept(error);
                }
            });
            return;
        }
        if (startConnect) {
            target.connectAsync(new Consumer<Exception>() {
                @Override
                public void accept(final Exception error) {
                    final List<Consumer<Exception>> toRun;
                    boolean attachListeners = false;
                    synchronized (connectLock) {
                        connectState = error == null ? ConnectState.CONNECTED : ConnectState.FAILED;
                        connectError = error;
                        toRun = new ArrayList<Consumer<Exception>>(pendingCallbacks);
                        pendingCallbacks.clear();
                        if (error == null && !sessionListenersAttached) {
                            sessionListenersAttached = true;
                            attachListeners = true;
                        }
                    }
                    if (attachListeners) {
                        // Attached exactly once for the session's client, even if the connect
                        // callback fires again after a failed attempt and a later retry.
                        // Every file Codex touches gets refreshed in the workspace.
                        target.client().addListener(new WorkspaceRefresher());
                        // Server warnings (broken config, runtime warnings) reach the Error Log
                        // and the status line even when no conversation is open.
                        target.client().addListener(new CodexWarningListener(display));
                    }
                    if (error != null) {
                        log(IStatus.ERROR, "Unable to connect to codex app-server", error);
                    }
                    if (display.isDisposed()) {
                        return;
                    }
                    display.asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            for (final Consumer<Exception> pending : toRun) {
                                pending.accept(error);
                            }
                        }
                    });
                }
            });
        }
    }

    /**
     * Restarts the shared app-server process (picking up the current experimental feature overrides)
     * and invokes {@code callback} on the SWT UI thread with null on success or the failure. When no
     * process is running yet this is equivalent to {@link #whenConnected}; when one is already
     * connecting, the callback rides that attempt. Open conversations re-bind themselves to the new
     * process via {@link ChatPeer#onSessionRestarted()}.
     */
    public void restartSession(final Consumer<Exception> callback) {
        final Display display = PlatformUI.getWorkbench().getDisplay();
        final CodexUiSession target;
        boolean doRestart = false;
        boolean fallbackConnect = false;
        synchronized (connectLock) {
            target = session;
            final ConnectState state = target == null ? ConnectState.NOT_STARTED : connectState;
            if (state == ConnectState.CONNECTED) {
                connectState = ConnectState.CONNECTING;
                connectError = null;
                pendingCallbacks.add(callback);
                doRestart = true;
            } else if (state == ConnectState.CONNECTING) {
                // A connect/restart is already in flight; ride it rather than spawning a third process.
                pendingCallbacks.add(callback);
            } else {
                fallbackConnect = true;
            }
        }
        if (doRestart) {
            target.restart(restartCompletion(display, target));
        } else if (fallbackConnect) {
            // No live process to swap: a normal connect brings one up with the overrides applied.
            whenConnected(callback);
        }
    }

    /**
     * Completion handler for {@link #restartSession}: flips the connect state, re-attaches the
     * session-wide listeners to the new client (the previous ones went with the closed process),
     * and drains the pending callbacks on the UI thread. Mirrors the connect completion in
     * {@link #whenConnected}.
     */
    private Consumer<Exception> restartCompletion(final Display display, final CodexUiSession target) {
        return new Consumer<Exception>() {
            @Override
            public void accept(final Exception error) {
                final List<Consumer<Exception>> toRun;
                boolean attachListeners = false;
                synchronized (connectLock) {
                    connectState = error == null ? ConnectState.CONNECTED : ConnectState.FAILED;
                    connectError = error;
                    toRun = new ArrayList<Consumer<Exception>>(pendingCallbacks);
                    pendingCallbacks.clear();
                    if (error == null) {
                        // The old client (and its listeners) was closed; re-attach to the new one.
                        sessionListenersAttached = true;
                        attachListeners = true;
                    }
                }
                if (attachListeners) {
                    target.client().addListener(new WorkspaceRefresher());
                    target.client().addListener(new CodexWarningListener(display));
                }
                if (error != null) {
                    log(IStatus.ERROR, "Unable to restart codex app-server", error);
                }
                if (display.isDisposed()) {
                    return;
                }
                display.asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        for (final Consumer<Exception> pending : toRun) {
                            pending.accept(error);
                        }
                    }
                });
            }
        };
    }

    public static void log(final int severity, final String message, final Throwable error) {
        final CodexPlugin plugin = instance;
        if (plugin != null) {
            plugin.getLog().log(new Status(severity, PLUGIN_ID, message, error));
        }
    }

    // ------------------------------------------------------------------
    // Experimental feature overrides (persisted; applied at codex spawn)
    // ------------------------------------------------------------------

    /**
     * The persisted experimental feature overrides as a {@code name -> enabled} map, in insertion
     * order. Empty when the user has not toggled any feature. Safe to call from any thread.
     */
    public Map<String, Boolean> experimentalFeatureOverrides() {
        final Map<String, Boolean> overrides = new LinkedHashMap<String, Boolean>();
        final String raw = getPreferenceStore().getString(PREF_EXPERIMENTAL_FEATURE_OVERRIDES);
        if (raw == null) {
            return overrides;
        }
        for (final String line : raw.split("\n")) {
            final int eq = line.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            final String name = line.substring(0, eq).trim();
            if (!name.isEmpty()) {
                overrides.put(name, Boolean.valueOf("true".equals(line.substring(eq + 1).trim())));
            }
        }
        return overrides;
    }

    /**
     * Records a user override for one experimental feature and persists it. Takes effect the next
     * time the codex app-server is spawned (it is passed as {@code -c features.<name>=<enabled>}).
     */
    public void setExperimentalFeatureOverride(final String name, final boolean enabled) {
        if (name == null || name.isEmpty()) {
            return;
        }
        final Map<String, Boolean> overrides = experimentalFeatureOverrides();
        overrides.put(name, Boolean.valueOf(enabled));
        final StringBuilder serialized = new StringBuilder();
        for (final Map.Entry<String, Boolean> entry : overrides.entrySet()) {
            if (serialized.length() > 0) {
                serialized.append('\n');
            }
            serialized.append(entry.getKey()).append('=').append(entry.getValue());
        }
        getPreferenceStore().setValue(PREF_EXPERIMENTAL_FEATURE_OVERRIDES, serialized.toString());
    }

    /**
     * Forwards WARNING/SEVERE records of the {@code org.codexide.codex} JUL loggers to the platform
     * log so they show up in the Error Log view.
     */
    private void installJulBridge() {
        julRootLogger = Logger.getLogger("org.codexide.codex");
        julBridge = new Handler() {
            @Override
            public void publish(final LogRecord record) {
                if (record == null || record.getLevel().intValue() < Level.WARNING.intValue()) {
                    return;
                }
                final int severity = record.getLevel().intValue() >= Level.SEVERE.intValue() ? IStatus.ERROR : IStatus.WARNING;
                final String message = record.getMessage() == null ? "(no message)" : record.getMessage();
                log(severity, "[" + record.getLoggerName() + "] " + message, record.getThrown());
            }

            @Override
            public void flush() {
                // Nothing to flush.
            }

            @Override
            public void close() {
                // Nothing to close.
            }
        };
        julBridge.setLevel(Level.WARNING);
        julRootLogger.addHandler(julBridge);
    }

    private void removeJulBridge() {
        if (julRootLogger != null && julBridge != null) {
            julRootLogger.removeHandler(julBridge);
        }
        julRootLogger = null;
        julBridge = null;
    }
}

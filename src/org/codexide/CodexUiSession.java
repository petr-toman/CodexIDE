package org.codexide;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.codex.CodexClientOptions;
import org.codexide.codex.CodexHarnessClient;
import org.codexide.codex.event.CodexEventListener;
import org.codexide.codex.model.Capabilities;
import org.codexide.codex.model.ClientInfo;
import org.codexide.codex.model.McpServerStartupStatus;
import org.codexide.codex.model.RateLimits;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.swt.widgets.Display;

/**
 * Shared Codex client for all chat surfaces: one spawned App Server process,
 * a serial lane for ordinary calls, independent control/lifecycle lanes, and a registry mapping thread
 * ids to their open {@link ChatPeer} (used to route approvals and to focus an
 * already-open conversation instead of opening it twice).
 *
 * <p>
 * The session is also the account rate-limit hub: snapshots coming from the
 * {@code account/rateLimits/updated} notification or from an explicit
 * {@link #refreshRateLimits()} are broadcast to every registered
 * {@link RateLimitsListener}, so all open conversation surfaces stay in sync.
 */
public final class CodexUiSession {

    /** Notified with every fresh account rate-limit snapshot. */
    public interface RateLimitsListener {
        /** May be called on any thread; implementations marshal to their UI thread. */
        void rateLimitsUpdated(RateLimits rateLimits);
    }

    /**
     * Notified whenever the available skills may have changed: the server's
     * {@code skills/changed} notification (local skill files edited on disk) or
     * an explicit {@link #notifySkillsChanged()} after the UI mutates a skill.
     */
    public interface SkillsListener {
        /** May be called on any thread; implementations marshal to their UI thread. */
        void skillsChanged();
    }

    private static final Logger LOGGER = Logger.getLogger(CodexUiSession.class.getName());
    private static final long RATE_LIMITS_REFRESH_INTERVAL_MINUTES = 10L;
    private static final long RATE_LIMITS_REFRESH_INTERVAL_NANOS =
            TimeUnit.MINUTES.toNanos(RATE_LIMITS_REFRESH_INTERVAL_MINUTES);

    public enum ConnectionState { CONNECTING, CONNECTED, DISCONNECTED }
    public interface ConnectionListener { void connectionChanged(ConnectionState state); }
    private final List<ConnectionListener> connectionListeners = new CopyOnWriteArrayList<>();
    private volatile ConnectionState connectionState = ConnectionState.DISCONNECTED;
    private volatile boolean closed;
    private final java.util.concurrent.atomic.AtomicLong generation = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.ExecutorService lifecycleExecutor =
            Executors.newSingleThreadExecutor(r -> daemon(r, "codex-lifecycle"));
    private final java.util.concurrent.ExecutorService metadataExecutor =
            Executors.newSingleThreadExecutor(r -> daemon(r, "codex-metadata"));
    private final java.util.concurrent.ExecutorService controlExecutor =
            Executors.newSingleThreadExecutor(r -> daemon(r, "codex-control"));
    private static Thread daemon(final Runnable task, final String name) {
        final Thread t = new Thread(task, name); t.setDaemon(true); return t;
    }
    public ConnectionState connectionState() { return connectionState; }
    public boolean isConnected() {
        final CodexHarnessClient current = client;
        return connectionState == ConnectionState.CONNECTED && current != null && current.peer().isOpen();
    }
    public void addConnectionListener(final ConnectionListener listener) {
        connectionListeners.add(listener); listener.connectionChanged(connectionState);
    }
    public void removeConnectionListener(final ConnectionListener listener) { connectionListeners.remove(listener); }
    private void publishConnection(final ConnectionState state) {
        connectionState = state;
        for (final ConnectionListener listener : connectionListeners) { listener.connectionChanged(state); }
    }

    private final Display display;
    private final ScheduledExecutorService executor;
    private final Map<String, ChatPeer> chats = new HashMap<String, ChatPeer>();
    /** Guards MCP startup timestamps keyed by thread id and server name. */
    private final Map<String, Long> mcpStartupNanos = new HashMap<String, Long>();
    private record McpStartupKey(String threadId, String name) { }
    private final Map<McpStartupKey, String> mcpStartupStatus = new java.util.LinkedHashMap<>();
    private final List<RateLimitsListener> rateLimitsListeners = new CopyOnWriteArrayList<RateLimitsListener>();
    private final List<SkillsListener> skillsListeners = new CopyOnWriteArrayList<SkillsListener>();
    /** Models and their supported reasoning efforts, cached once per session at connect time. */
    private final ModelCatalog modelCatalog = new ModelCatalog();
    /** Coalesces bursts of {@link #refreshRateLimits()} into one queued read. */
    private final AtomicBoolean rateLimitsRefreshPending = new AtomicBoolean();
    /** Coalesces bursts of {@link #refreshModelCatalog()} into one queued read. */
    private final AtomicBoolean modelCatalogRefreshPending = new AtomicBoolean();
    private volatile RateLimits lastRateLimits;
    /** Monotonic timestamp of the last snapshot, used to avoid replaying a stale quota. */
    private volatile long lastRateLimitsUpdateNanos;
    /** One shared refresh timer for every open conversation surface. Guarded by {@code this}. */
    private ScheduledFuture<?> rateLimitsRefreshTask;
    private volatile CodexHarnessClient client;
    /** Whether the connected codex exposes the EXPERIMENTAL thread/realtime/* (voice) methods. */
    private volatile boolean realtimeSupported;
    /**
     * Whether the connected account can list connector "apps". The connectors directory is a
     * ChatGPT-web endpoint ({@code /backend-api/connectors/directory/list}); it is unavailable for
     * {@code apiKey} and {@code amazonBedrock} auth, where the request is rejected upstream.
     */
    private volatile boolean appsSupported;

    @FunctionalInterface
    interface ClientFactory { CodexHarnessClient spawn(org.codexide.codex.StderrSink sink) throws java.io.IOException; }
    private final ClientFactory clientFactory;

    public CodexUiSession(final Display display) { this(display, null); }

    /** In-memory app-server seam for deterministic connection/restart tests. */
    CodexUiSession(final Display display, final ClientFactory factory) {
        this.clientFactory = factory;
        this.display = display;
        this.executor = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(final Runnable runnable) {
                final Thread thread = new Thread(runnable, "codex-ui-client");
                thread.setDaemon(true);
                return thread;
            }
        });
    }

    /**
     * Spawns and initializes the App Server on the background executor, then
     * invokes {@code done} (on the background thread) with null on success or
     * the failure.
     */
    public void connectAsync(final Consumer<Exception> done) {
        reconnect(done);
    }

    /** Reconnect never waits behind metadata or turn RPCs, and never replays a user turn. */
    public void restart(final Consumer<Exception> done) { reconnect(done); }

    private void reconnect(final Consumer<Exception> done) {
        lifecycleExecutor.execute(() -> {
            if (closed) { return; }
            final CodexHarnessClient previous = client;
            generation.incrementAndGet();
            rateLimitsRefreshPending.set(false);
            modelCatalogRefreshPending.set(false);
            synchronized (mcpStartupNanos) {
                mcpStartupNanos.clear();
                mcpStartupStatus.clear();
            }
            publishConnection(ConnectionState.CONNECTING);
            // Wake the old executor's pending RPC and cancel its approvals first.
            // No queued operation is allowed to migrate to the fresh process.
            if (previous != null) { previous.close(); }
            try {
                final CodexHarnessClient started = spawnAndInitialize();
                if (closed) { started.close(); return; }
                synchronized (this) {
                    if (!started.peer().isOpen()) { throw new java.io.IOException("Codex closed during initialization"); }
                    publishConnection(ConnectionState.CONNECTED);
                }
            } catch (final Exception ex) {
                publishConnection(ConnectionState.DISCONNECTED);
                done.accept(ex);
                return;
            }
            done.accept(null);
            if (previous != null) { broadcastSessionRestarted(); }
        });
    }

    /**
     * Spawns, starts and initializes a fresh app-server, wires the session-wide listener, warms the
     * model catalog and the realtime flag, and publishes it as the current {@link #client}. Must run
     * on the executor. On any failure the previous {@link #client} is left in place.
     */
    private CodexHarnessClient spawnAndInitialize() throws Exception {
        final CodexClientOptions options = new CodexClientOptions();
        if (clientFactory == null) {
        org.codexide.codex.CodexExecutable.configure(options, CodexPlugin.getDefault()
                .getPreferenceStore().getString(ConversationPreferences.EXECUTABLE));
        final org.eclipse.jface.preference.IPreferenceStore preferences = CodexPlugin.getDefault().getPreferenceStore();
        if (preferences.getBoolean(ConversationPreferences.CUSTOM_PROXY)) {
            options.proxy(preferences.getString(ConversationPreferences.PROXY_URL),
                    preferences.getString(ConversationPreferences.NO_PROXY));
        }
        // Do not inject mcp_servers.node_repl.enabled=false: when node_repl is absent,
        // this creates an invalid MCP entry and the server exits before initialization.
        // Out of the box request_user_input is only offered to the model in plan
        // collaboration mode; this feature also offers it in default mode, so the
        // agent can ask multiple-choice questions in every mode. Unknown feature
        // keys are tolerated by codex, so this is safe across versions.
        options.addArgument("-c").addArgument("features.default_mode_request_user_input=true");
        // Voice mode: threads only support thread/realtime/* when the
        // realtime_conversation feature is on at process startup (the runtime
        // experimentalFeature/enablement/set API was observed to be a no-op for it).
        options.addArgument("-c").addArgument("features.realtime_conversation=true");
        // User-toggled experimental features from the preference page. The runtime
        // enablement/set API does not persist and is not reflected by the feature list,
        // so the choices are applied here, at spawn, as config overrides (last wins).
        for (final Map.Entry<String, Boolean> override
                : CodexPlugin.getDefault().experimentalFeatureOverrides().entrySet()) {
            options.addArgument("-c").addArgument(
                    "features." + override.getKey() + "=" + override.getValue());
        }
        }
        final java.util.Deque<String> startupErrors = new java.util.ArrayDeque<String>();
        final org.codexide.codex.StderrSink stderr = line -> {
            synchronized (startupErrors) {
                if (startupErrors.size() == 8) { startupErrors.removeFirst(); }
                startupErrors.addLast(line.length() > 500 ? line.substring(0, 500) : line);
            }
        };
        final CodexHarnessClient started = clientFactory == null ? CodexHarnessClient.spawn(options, stderr) : clientFactory.spawn(stderr);
        final SwtApprovalHandler approvals = new SwtApprovalHandler(display, CodexUiSession.this);
        started.setServerRequestHandler(approvals);
        started.peer().setDisconnectHandler(error -> {
            approvals.close();
            synchronized (CodexUiSession.this) {
                if (client != started || closed) { return; }
                generation.incrementAndGet();
                publishConnection(ConnectionState.DISCONNECTED);
            }
            for (final ChatPeer chat : chatSnapshot()) { chat.onSessionDisconnected(); }
        });
        started.start();
        // experimentalApi unlocks the experimental protocol surface, notably
        // turn/start.collaborationMode (plan mode with request_user_input questions).
        try {
            started.initialize(
                    new ClientInfo("codex_eclipse", "CodexIDE Community Fork", "1.5.4"),
                    new Capabilities().experimentalApi(true));
        } catch (final RuntimeException ex) {
            started.close();
            final String details;
            synchronized (startupErrors) { details = String.join("\n", startupErrors); }
            throw new java.io.IOException("Unable to initialize " + options.command().get(0)
                    + ": " + ex.getMessage() + (details.isEmpty() ? "" : "\n" + details), ex);
        }
        // One session-wide subscriber for the rolling rate-limit notification; the
        // snapshots fan out to every registered RateLimitsListener.
        final long startedGeneration = generation.get();
        started.addListener(new CodexEventListener() {
            @Override
            public void onAccountRateLimitsUpdated(final RateLimits rateLimits) {
                publishRateLimits(rateLimits);
            }

            @Override
            public void onServerRequestResolved(final org.codexide.json.JSONObject params) {
                // A pending approval was answered elsewhere: close its dialog.
                approvals.dismissResolved(params.opt("requestId"));
            }

            @Override
            public void onSkillsChanged() {
                notifySkillsChanged();
            }

            @Override
            public void onMcpServerStartupStatusUpdated(final McpServerStartupStatus status) {
                logMcpStartupStatus(status, startedGeneration);
            }
        });
        client = started;
        realtimeSupported = false;
        appsSupported = false;
        // Optional catalog/account reads must not delay a usable connection.
        executeMetadata(() -> {
            modelCatalog.load(started);
            boolean voice = false, apps = false;
            try { voice = realtimeFeatureEnabled(started); }
            catch (final RuntimeException ex) { LOGGER.log(Level.FINE, "Realtime detection failed", ex); }
            try {
                final org.codexide.codex.model.Account account = started.account().read(false);
                apps = account != null && "chatgpt".equals(account.type());
            } catch (final RuntimeException ex) { LOGGER.log(Level.FINE, "Account detection failed", ex); }
            if (client == started && started.peer().isOpen() && !closed) {
                realtimeSupported = voice; appsSupported = apps;
                for (final ChatPeer chat : chatSnapshot()) { chat.onCapabilitiesLoaded(); }
            }
        });
        return started;
    }

    /** Notifies every open conversation that the app-server process was swapped. Any thread. */
    private void broadcastSessionRestarted() {
        for (final ChatPeer peer : chatSnapshot()) {
            peer.onSessionRestarted();
        }
    }

    private synchronized List<ChatPeer> chatSnapshot() { return new java.util.ArrayList<>(chats.values()); }

    /** Null until {@link #connectAsync} has completed successfully. */
    public CodexHarnessClient client() {
        return client;
    }

    /** Whether the connected codex exposes the EXPERIMENTAL realtime (voice) methods. */
    public boolean realtimeSupported() {
        return realtimeSupported;
    }

    /**
     * Whether the connected account exposes the connector "apps" directory. Only ChatGPT auth does;
     * {@code apiKey} and {@code amazonBedrock} accounts cannot reach the upstream directory endpoint.
     */
    public boolean appsSupported() {
        return appsSupported;
    }

    /**
     * Whether the {@code realtime_conversation} feature flag ended up enabled in the connected
     * codex process (set via {@code -c features.realtime_conversation=true} at spawn; absent on
     * codex versions without voice support).
     */
    private static boolean realtimeFeatureEnabled(final CodexHarnessClient client) {
        for (final org.codexide.json.JSONObject feature : client.models().experimentalFeatureList(200).data()) {
            if ("realtime_conversation".equals(feature.optString("name", null))) {
                return feature.optBoolean("enabled", false);
            }
        }
        return false;
    }

    /** The session-wide model cache (filled at connect time; may be empty until then). */
    public ModelCatalog modelCatalog() {
        return modelCatalog;
    }

    /**
     * Re-reads {@code model/list} off the UI thread and publishes the snapshot to the catalog
     * listeners. Bursts collapse into a single queued read; used by selectors as a retry when the
     * startup load has not landed (or failed). No-op while disconnected.
     */
    public void refreshModelCatalog() {
        if (client == null || !modelCatalogRefreshPending.compareAndSet(false, true)) {
            return;
        }
        executeMetadata(new Runnable() {
            @Override
            public void run() {
                modelCatalogRefreshPending.set(false);
                modelCatalog.load(client);
            }
        });
    }

    public Display display() {
        return display;
    }

    /** Records MCP startup transitions without logging commands, arguments, environment or errors. */
    Map<String, String> mcpStartupStatus(final String threadId) {
        final Map<String, String> snapshot = new java.util.TreeMap<>();
        synchronized (mcpStartupNanos) {
            mcpStartupStatus.forEach((key, value) -> {
                if (java.util.Objects.equals(threadId, key.threadId())) {
                    snapshot.put(key.name(), value);
                }
            });
        }
        return snapshot;
    }

    private void logMcpStartupStatus(final McpServerStartupStatus startupStatus, final long expectedGeneration) {
        if (startupStatus == null) {
            return;
        }
        final String rawThreadId = startupStatus.threadId();
        final String threadId = rawThreadId == null ? "<app>" : rawThreadId;
        final String name = startupStatus.name() == null ? "<unknown>" : startupStatus.name();
        final String status = startupStatus.stateWire() == null ? "<unknown>" : startupStatus.stateWire();
        final String key = threadId + "\n" + name;
        long elapsedMillis = -1L;
        synchronized (mcpStartupNanos) {
            if (generation.get() != expectedGeneration) { return; }
            if (startupStatus.name() != null) {
                final var startupKey = new McpStartupKey(rawThreadId, name);
                mcpStartupStatus.remove(startupKey);
                mcpStartupStatus.put(startupKey, McpDiagnostics.startupStatus(startupStatus));
                if (mcpStartupStatus.size() > 256) {
                    mcpStartupStatus.remove(mcpStartupStatus.keySet().iterator().next());
                }
            }
            if ("starting".equals(status)) {
                mcpStartupNanos.put(key, Long.valueOf(System.nanoTime()));
            } else {
                final Long started = mcpStartupNanos.remove(key);
                if (started != null) {
                    elapsedMillis = (System.nanoTime() - started.longValue()) / 1000000L;
                }
            }
        }
        final String failureReason = startupStatus.failureReason();
        final StringBuilder message = new StringBuilder("Codex perf: MCP startup");
        message.append(" thread=").append(threadId);
        message.append(" server=").append(name);
        message.append(" status=").append(status);
        if (elapsedMillis >= 0L) {
            message.append(" elapsed=").append(elapsedMillis).append(" ms");
        }
        if (failureReason != null && !failureReason.isEmpty()) {
            message.append(" failureReason=").append(failureReason);
        }
        CodexPlugin.log(IStatus.INFO, message.toString(), null);
    }

    /** Runs a blocking client call off the UI thread (calls run in order). */
    public void execute(final Runnable task) {
        final long expected = generation.get();
        executor.execute(() -> { if (!closed && generation.get() == expected) { task.run(); } });
    }

    /** Optional reads do not hold up conversation operations. */
    void executeMetadata(final Runnable task) {
        final long expected = generation.get();
        metadataExecutor.execute(() -> { if (!closed && generation.get() == expected) { task.run(); } });
    }

    /** Urgent cancellation has its own serial lane. Capture the client at the call site. */
    public void executeControl(final Runnable task) {
        final long expected = generation.get();
        controlExecutor.execute(() -> { if (!closed && generation.get() == expected) { task.run(); } });
    }

    public synchronized void registerChat(final String threadId, final ChatPeer chat) {
        if (threadId != null && chat != null) {
            chats.put(threadId, chat);
        }
    }

    public synchronized void unregisterChat(final String threadId) {
        if (threadId != null) {
            chats.remove(threadId);
        }
    }

    public synchronized ChatPeer chatFor(final String threadId) {
        return threadId == null ? null : chats.get(threadId);
    }

    /** Whether any open conversation is currently running a turn. Callable from any thread. */
    public synchronized boolean anyTurnInProgress() {
        for (final ChatPeer chat : chats.values()) {
            if (chat.isTurnInProgress()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Registers a rate-limit listener. When a snapshot is already known it is replayed
     * immediately, so a freshly opened surface shows the current quota without a round-trip.
     */
    public void addRateLimitsListener(final RateLimitsListener listener) {
        if (listener == null) {
            return;
        }
        final RateLimits last;
        final boolean refreshNeeded;
        synchronized (this) {
            rateLimitsListeners.add(listener);
            startRateLimitsRefreshTask();
            last = lastRateLimits;
            refreshNeeded = last == null || rateLimitsSnapshotIsStale();
        }
        if (last != null) {
            listener.rateLimitsUpdated(last);
        }
        if (refreshNeeded) {
            refreshRateLimits();
        }
    }

    public void removeRateLimitsListener(final RateLimitsListener listener) {
        synchronized (this) {
            rateLimitsListeners.remove(listener);
            if (rateLimitsListeners.isEmpty()) {
                stopRateLimitsRefreshTask();
            }
        }
    }

    /** Starts the sole ten-minute quota timer while at least one chat surface is interested. */
    private void startRateLimitsRefreshTask() {
        if (rateLimitsRefreshTask != null || executor.isShutdown()) {
            return;
        }
        rateLimitsRefreshTask = executor.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                refreshRateLimits();
            }
        }, RATE_LIMITS_REFRESH_INTERVAL_MINUTES, RATE_LIMITS_REFRESH_INTERVAL_MINUTES,
                TimeUnit.MINUTES);
    }

    /** Stops periodic reads when the last chat surface closes. Guarded by {@code this}. */
    private void stopRateLimitsRefreshTask() {
        if (rateLimitsRefreshTask != null) {
            rateLimitsRefreshTask.cancel(false);
            rateLimitsRefreshTask = null;
        }
    }

    private boolean rateLimitsSnapshotIsStale() {
        final long updated = lastRateLimitsUpdateNanos;
        return updated == 0L || System.nanoTime() - updated >= RATE_LIMITS_REFRESH_INTERVAL_NANOS;
    }

    /** Registers a skills-change listener (e.g. an open chat surface's skill selector). */
    public void addSkillsListener(final SkillsListener listener) {
        if (listener != null) {
            skillsListeners.add(listener);
        }
    }

    public void removeSkillsListener(final SkillsListener listener) {
        skillsListeners.remove(listener);
    }

    /**
     * Signals every registered listener that the skills may have changed.
     * Callable from any thread; listeners marshal to their own UI thread.
     */
    public void notifySkillsChanged() {
        for (final SkillsListener listener : skillsListeners) {
            listener.skillsChanged();
        }
    }

    /** Broadcasts a snapshot to every registered listener. Callable from any thread. */
    public void publishRateLimits(final RateLimits rateLimits) {
        if (rateLimits == null) {
            return;
        }
        lastRateLimits = rateLimits;
        lastRateLimitsUpdateNanos = System.nanoTime();
        for (final RateLimitsListener listener : rateLimitsListeners) {
            listener.rateLimitsUpdated(rateLimits);
        }
    }

    /**
     * Re-reads {@code account/rateLimits/read} off the UI thread and broadcasts the result.
     * Bursts collapse into a single queued read; failures are quietly ignored (accounts without
     * a quota simply never publish).
     */
    public void refreshRateLimits() {
        if (client == null || !rateLimitsRefreshPending.compareAndSet(false, true)) {
            return;
        }
        executeMetadata(new Runnable() {
            @Override
            public void run() {
                try {
                    final CodexHarnessClient current = client;
                    if (current != null) {
                        publishRateLimits(current.account().rateLimitsRead());
                    }
                } catch (final Exception ex) {
                    LOGGER.log(Level.FINE, "Unable to read the account rate limits", ex);
                } finally {
                    rateLimitsRefreshPending.set(false);
                }
            }
        });
    }

    public void close() {
        closed = true;
        generation.incrementAndGet();
        lifecycleExecutor.shutdownNow();
        controlExecutor.shutdownNow();
        metadataExecutor.shutdownNow();
        synchronized (this) {
            stopRateLimitsRefreshTask();
        }
        executor.shutdownNow();
        final CodexHarnessClient current = client;
        if (current != null) {
            // Close on a throwaway thread: close() can block on process teardown.
            final Thread closer = new Thread(new Runnable() {
                @Override
                public void run() {
                    current.close();
                }
            }, "codex-ui-close");
            closer.setDaemon(true);
            closer.start();
        }
    }
}

package org.codexide.codex;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.codex.api.AccountApi;
import org.codexide.codex.api.ConfigApi;
import org.codexide.codex.api.ExecApi;
import org.codexide.codex.api.FsApi;
import org.codexide.codex.api.HookApi;
import org.codexide.codex.api.McpApi;
import org.codexide.codex.api.ModelApi;
import org.codexide.codex.api.PluginApi;
import org.codexide.codex.api.RealtimeApi;
import org.codexide.codex.api.ReviewApi;
import org.codexide.codex.api.SkillApi;
import org.codexide.codex.api.ThreadApi;
import org.codexide.codex.api.TurnApi;
import org.codexide.codex.api.WindowsSandboxApi;
import org.codexide.codex.event.CodexEventListener;
import org.codexide.codex.event.CodexServerRequestHandler;
import org.codexide.codex.event.NotificationDispatcher;
import org.codexide.codex.event.ServerRequestRouter;
import org.codexide.codex.model.Capabilities;
import org.codexide.codex.model.ClientInfo;
import org.codexide.codex.model.InitializeResult;
import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONObject;

/**
 * High-level client for the OpenAI Codex App Server (the "Codex harness").
 *
 * <p>Communicates over JSON-RPC 2.0 with newline-delimited JSON (JSONL) on
 * stdio. Create a client either by spawning {@code codex app-server}
 * ({@link #spawn()}) or by attaching to existing streams ({@link #attach}).
 * Then {@link #start()}, register listeners, {@link #initialize}, and drive
 * conversations through the typed sub-APIs.
 */
public final class CodexHarnessClient implements AutoCloseable {

    private static final Logger LOGGER = Logger.getLogger(CodexHarnessClient.class.getName());

    private final JsonRpcPeer peer;
    private final NotificationDispatcher dispatcher;
    private final ServerRequestRouter requestRouter;
    private final Process process;
    private final StderrSink stderrSink;
    private Thread stderrThread;

    private final ThreadApi threadApi;
    private final TurnApi turnApi;
    private final ReviewApi reviewApi;
    private final ModelApi modelApi;
    private final AccountApi accountApi;
    private final SkillApi skillApi;
    private final PluginApi pluginApi;
    private final McpApi mcpApi;
    private final ExecApi execApi;
    private final ConfigApi configApi;
    private final FsApi fsApi;
    private final WindowsSandboxApi windowsSandboxApi;
    private final HookApi hookApi;
    private final RealtimeApi realtimeApi;

    private CodexHarnessClient(final JsonRpcPeer peer,
                               final Process process,
                               final StderrSink stderrSink) {
        this.peer = peer;
        this.process = process;
        this.stderrSink = stderrSink;
        this.dispatcher = new NotificationDispatcher();
        this.requestRouter = new ServerRequestRouter();
        this.peer.setNotificationHandler(dispatcher);
        this.peer.setServerRequestHandler(requestRouter);
        this.threadApi = new ThreadApi(peer);
        this.turnApi = new TurnApi(peer);
        this.reviewApi = new ReviewApi(peer);
        this.modelApi = new ModelApi(peer);
        this.accountApi = new AccountApi(peer);
        this.skillApi = new SkillApi(peer);
        this.pluginApi = new PluginApi(peer);
        this.mcpApi = new McpApi(peer);
        this.execApi = new ExecApi(peer);
        this.configApi = new ConfigApi(peer);
        this.fsApi = new FsApi(peer);
        this.windowsSandboxApi = new WindowsSandboxApi(peer);
        this.hookApi = new HookApi(peer);
        this.realtimeApi = new RealtimeApi(peer);
    }

    /**
     * Attaches to an already-running App Server over the given streams. The
     * caller owns the underlying process lifecycle.
     *
     * @param serverOutput the server's stdout (messages from server to client)
     * @param serverInput  the server's stdin (messages from client to server)
     */
    public static CodexHarnessClient attach(final InputStream serverOutput, final OutputStream serverInput) {
        final JsonRpcPeer peer = new JsonRpcPeer(serverOutput, serverInput);
        return new CodexHarnessClient(peer, null, null);
    }

    /**
     * Spawns {@code codex app-server} with default options.
     */
    public static CodexHarnessClient spawn() throws IOException {
        return spawn(new CodexClientOptions(), null);
    }

    /**
     * Spawns the App Server process described by {@code options}.
     *
     * @param options    launch configuration
     * @param stderrSink optional consumer of the server's stderr lines; logs at
     *                   FINE level when null
     */
    public static CodexHarnessClient spawn(final CodexClientOptions options, final StderrSink stderrSink)
            throws IOException {
        final List<String> command = options.command();
        fixWindowsSandboxHelperLookup(command);
        final ProcessBuilder builder = new ProcessBuilder(command);
        if (options.workingDirectory() != null) {
            builder.directory(options.workingDirectory());
        }
        final Map<String, String> env = options.environment();
        if (!env.isEmpty()) {
            builder.environment().putAll(env);
        }
        options.applyProxy(builder.environment());
        builder.redirectErrorStream(false);
        final Process process = builder.start();
        final JsonRpcPeer peer = new JsonRpcPeer(process.getInputStream(), process.getOutputStream());
        return new CodexHarnessClient(peer, process, stderrSink);
    }

    /**
     * On Windows, the App Server locates its sandbox helpers
     * ({@code codex-windows-sandbox-setup.exe}, {@code codex-command-runner.exe})
     * next to its own executable or in a sibling {@code codex-resources}
     * directory, without resolving filesystem junctions. Standalone installs
     * put a junction on PATH ({@code ...\Programs\OpenAI\Codex\bin} ->
     * {@code ~\.codex\packages\standalone\releases\<version>\bin}), so a server
     * launched through it cannot find the helpers and every workspace-write
     * edit fails with "codex-windows-sandbox-setup.exe: program not found".
     * Rewriting the command to the junction-resolved executable path fixes the
     * lookup.
     */
    private static void fixWindowsSandboxHelperLookup(final List<String> command) {
        if (command.isEmpty()
                || !System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            return;
        }
        final File executable = resolveExecutable(command.get(0));
        if (executable == null) {
            return;
        }
        try {
            command.set(0, executable.toPath().toRealPath().toString());
        } catch (final IOException ex) {
            LOGGER.log(Level.FINE, "Could not resolve real path of " + executable, ex);
        }
    }

    /** Resolves the server executable, searching PATH for bare names. */
    private static File resolveExecutable(final String executable) {
        if (executable.indexOf('/') >= 0 || executable.indexOf('\\') >= 0) {
            final File file = new File(executable);
            return file.isFile() ? file : null;
        }
        final String path = System.getenv("PATH");
        if (path == null) {
            return null;
        }
        final boolean hasExtension = executable.toLowerCase(Locale.ROOT).endsWith(".exe");
        for (final String entry : path.split(File.pathSeparator)) {
            if (entry.isEmpty()) {
                continue;
            }
            final File candidate = new File(entry, hasExtension ? executable : executable + ".exe");
            if (candidate.isFile()) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Starts reading from the transport. Call before {@link #initialize}.
     */
    public void start() {
        peer.start();
        startStderrPump();
    }

    /**
     * Performs the {@code initialize} handshake and emits the {@code initialized}
     * notification. Must be the first call on a fresh connection.
     */
    public InitializeResult initialize(final ClientInfo clientInfo, final Capabilities capabilities) {
        final JSONObject params = new JSONObject();
        if (clientInfo != null) {
            params.put("clientInfo", clientInfo.toJson());
        }
        if (capabilities != null) {
            params.put("capabilities", capabilities.toJson());
        }
        final JSONObject result = peer.call("initialize", params);
        peer.notify("initialized", new JSONObject());
        return InitializeResult.fromJson(result);
    }

    public void addListener(final CodexEventListener listener) {
        dispatcher.addListener(listener);
    }

    public void removeListener(final CodexEventListener listener) {
        dispatcher.removeListener(listener);
    }

    public void setServerRequestHandler(final CodexServerRequestHandler handler) {
        requestRouter.setHandler(handler);
    }

    public ThreadApi threads() {
        return threadApi;
    }

    public TurnApi turns() {
        return turnApi;
    }

    public ReviewApi review() {
        return reviewApi;
    }

    public ModelApi models() {
        return modelApi;
    }

    public AccountApi account() {
        return accountApi;
    }

    public SkillApi skills() {
        return skillApi;
    }

    public PluginApi plugins() {
        return pluginApi;
    }

    public McpApi mcp() {
        return mcpApi;
    }

    public ExecApi exec() {
        return execApi;
    }

    public ConfigApi config() {
        return configApi;
    }

    public FsApi fs() {
        return fsApi;
    }

    public WindowsSandboxApi windowsSandbox() {
        return windowsSandboxApi;
    }

    public HookApi hooks() {
        return hookApi;
    }

    /** EXPERIMENTAL realtime (voice) session methods. */
    public RealtimeApi realtime() {
        return realtimeApi;
    }

    /**
     * Low-level access for methods or fields not covered by the typed sub-APIs.
     */
    public JsonRpcPeer peer() {
        return peer;
    }

    @Override
    public void close() {
        peer.onTransportClosed();
        if (process != null) { process.destroy(); }
        peer.close();
        if (stderrThread != null) {
            stderrThread.interrupt();
        }
        if (process != null) {
            process.destroy();
        }
    }

    private void startStderrPump() {
        if (process == null || stderrThread != null) {
            return;
        }
        final InputStream errorStream = process.getErrorStream();
        stderrThread = new Thread(new StderrPump(errorStream), "codex-stderr-pump");
        stderrThread.setDaemon(true);
        stderrThread.start();
    }

    private final class StderrPump implements Runnable {

        private final InputStream stream;

        StderrPump(final InputStream stream) {
            this.stream = stream;
        }

        @Override
        public void run() {
            final BufferedReader reader =
                    new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            try {
                while (true) {
                    final String line = reader.readLine();
                    if (line == null) {
                        break;
                    }
                    if (stderrSink != null) {
                        stderrSink.onLine(line);
                    } else {
                        LOGGER.log(Level.FINE, "codex stderr: {0}", line);
                    }
                }
            } catch (final IOException ex) {
                LOGGER.log(Level.FINE, "stderr pump ended", ex);
            }
        }
    }
}

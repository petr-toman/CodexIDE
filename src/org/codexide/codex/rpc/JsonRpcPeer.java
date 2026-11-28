package org.codexide.codex.rpc;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.json.JSONObject;

/**
 * Bidirectional JSON-RPC 2.0 peer over a {@link JsonlConnection}.
 *
 * <p>The Codex App Server omits the {@code "jsonrpc":"2.0"} field on the wire,
 * so this peer follows the same convention: requests carry {@code method},
 * {@code id} and {@code params}; responses echo {@code id} with {@code result}
 * or {@code error}; notifications carry only {@code method} and {@code params}.
 *
 * <p>Incoming responses resolve blocking calls, notifications are delivered in
 * order on the reader thread, and server-initiated requests are dispatched to a
 * worker thread so handlers may block.
 */
public final class JsonRpcPeer implements LineHandler, AutoCloseable {

    private static final Logger LOGGER = Logger.getLogger(JsonRpcPeer.class.getName());

    /** Default time a blocking call waits for a response. */
    public static final long DEFAULT_TIMEOUT_MS = 30000L;

    /** Protocol acknowledgements, not the duration of the agent's streamed work. */
    public static long timeoutFor(final String method) {
        if ("turn/interrupt".equals(method)) { return 5000L; }
        if ("initialize".equals(method) || "model/list".equals(method)
                || method.startsWith("account/") || method.startsWith("experimentalFeature/")) { return 15000L; }
        if ("turn/start".equals(method) || "turn/steer".equals(method)) { return 60000L; }
        if ("thread/start".equals(method) || "thread/resume".equals(method)) { return 120000L; }
        return DEFAULT_TIMEOUT_MS;
    }

    private static final int INTERNAL_ERROR_CODE = -32603;

    private final JsonlConnection connection;
    private final AtomicInteger nextId;
    private final Map<Integer, PendingCall> pending;
    private final ExecutorService workerPool;

    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile Consumer<Throwable> disconnectHandler;
    private final Object lifecycleLock = new Object();
    private volatile Throwable transportFailure;

    /** Install before start; notified once on EOF even when no RPC is waiting. */
    public void setDisconnectHandler(final Consumer<Throwable> handler) { disconnectHandler = handler; }
    public boolean isOpen() { return !closed.get() && connection.isRunning(); }

    private volatile NotificationHandler notificationHandler;
    private volatile ServerRequestHandler serverRequestHandler;

    public JsonRpcPeer(final InputStream input, final OutputStream output) {
        this.connection = new JsonlConnection(input, output, this);
        this.nextId = new AtomicInteger(0);
        this.pending = new ConcurrentHashMap<Integer, PendingCall>();
        this.workerPool = Executors.newCachedThreadPool(new WorkerThreadFactory());
    }

    public void setNotificationHandler(final NotificationHandler handler) {
        this.notificationHandler = handler;
    }

    public void setServerRequestHandler(final ServerRequestHandler handler) {
        this.serverRequestHandler = handler;
    }

    public void start() {
        connection.start();
    }

    /**
     * Sends a request and blocks until the response arrives or the default
     * timeout elapses.
     */
    public JSONObject call(final String method, final JSONObject params) {
        return call(method, params, timeoutFor(method));
    }

    /**
     * Sends a request and blocks until the response arrives or the timeout
     * elapses. A timeout of {@code 0} waits indefinitely.
     */
    public JSONObject call(final String method, final JSONObject params, final long timeoutMs) {
        final int id = nextId.incrementAndGet();
        final JSONObject request = new JSONObject();
        request.put("method", method);
        request.put("id", id);
        request.put("params", params == null ? new JSONObject() : params);

        final PendingCall call = new PendingCall();
        synchronized (lifecycleLock) {
            if (closed.get()) { throw new JsonRpcException("Codex connection is closed", false); }
            pending.put(Integer.valueOf(id), call);
        }
        try {
            connection.send(request);
        } catch (final IOException ex) {
            pending.remove(Integer.valueOf(id));
            throw new JsonRpcException("Failed to send request '" + method + "': " + ex.getMessage());
        }

        final boolean completed;
        try {
            completed = call.await(timeoutMs);
        } catch (final InterruptedException ex) {
            pending.remove(Integer.valueOf(id));
            Thread.currentThread().interrupt();
            throw new JsonRpcException("Interrupted while waiting for response to '" + method + "'");
        }
        pending.remove(Integer.valueOf(id));

        if (!completed) {
            throw new JsonRpcException("Timed out waiting for response to '" + method + "'");
        }
        if (call.error() != null) {
            if (closed.get()) { throw new JsonRpcException("Connection closed before response", true); }
            throw new JsonRpcException(call.error());
        }
        final JSONObject result = call.result();
        return result == null ? new JSONObject() : result;
    }

    /**
     * Sends a notification (no id, no response expected).
     */
    public void notify(final String method, final JSONObject params) {
        final JSONObject notification = new JSONObject();
        notification.put("method", method);
        notification.put("params", params == null ? new JSONObject() : params);
        try {
            connection.send(notification);
        } catch (final IOException ex) {
            throw new JsonRpcException("Failed to send notification '" + method + "': " + ex.getMessage());
        }
    }

    @Override
    public void onMessage(final JSONObject message) {
        final boolean hasMethod = message.has("method") && !message.isNull("method");
        final boolean hasId = message.has("id") && !message.isNull("id");

        if (!hasMethod && hasId) {
            handleResponse(message);
            return;
        }
        if (hasMethod && hasId) {
            handleServerRequest(message);
            return;
        }
        if (hasMethod) {
            handleNotification(message);
            return;
        }
        LOGGER.log(Level.FINE, "Ignoring unrecognized JSON-RPC message: {0}", message);
    }

    private void handleResponse(final JSONObject message) {
        final int id = message.optInt("id", -1);
        final PendingCall call = pending.get(Integer.valueOf(id));
        if (call == null) {
            LOGGER.log(Level.FINE, "No pending call for response id {0}", Integer.valueOf(id));
            return;
        }
        if (message.has("error") && !message.isNull("error")) {
            call.fail(JsonRpcError.fromJson(message.optJSONObject("error")));
        } else {
            call.complete(message.optJSONObject("result"));
        }
    }

    private void handleNotification(final JSONObject message) {
        final NotificationHandler handler = notificationHandler;
        if (handler == null) {
            return;
        }
        final String method = message.optString("method", null);
        final JSONObject params = message.optJSONObject("params");
        try {
            handler.onNotification(method, params);
        } catch (final RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Notification handler failed for " + method, ex);
        }
    }

    private void handleServerRequest(final JSONObject message) {
        final Object idValue = message.opt("id");
        final String method = message.optString("method", null);
        final JSONObject params = message.optJSONObject("params");
        if (!closed.get()) {
            try { workerPool.execute(new ServerRequestTask(idValue, method, params)); }
            catch (final java.util.concurrent.RejectedExecutionException ex) { /* closed concurrently */ }
        }
    }

    private void sendResponse(final Object idValue, final JSONObject result, final JsonRpcError error) {
        if (closed.get()) { return; }
        final JSONObject response = new JSONObject();
        response.put("id", idValue);
        if (error != null) {
            response.put("error", error.toJson());
        } else {
            response.put("result", result == null ? new JSONObject() : result);
        }
        try {
            connection.send(response);
        } catch (final IOException ex) {
            LOGGER.log(Level.WARNING, "Failed to send response for server request", ex);
        }
    }

    @Override
    public void onTransportError(final Throwable error) {
        transportFailure = error;
        LOGGER.log(Level.WARNING, "Transport error", error);
    }

    @Override
    public void onTransportClosed() {
        synchronized (lifecycleLock) {
            if (!closed.compareAndSet(false, true)) { return; }
            // Connection loss is ambiguous for mutations, unlike an explicit RPC error.
            for (final PendingCall call : pending.values()) {
                call.fail(new JsonRpcError(INTERNAL_ERROR_CODE, "Connection closed before response", null));
            }
        }
        workerPool.shutdownNow();
        final Consumer<Throwable> handler = disconnectHandler;
        if (handler != null) {
            try { handler.accept(transportFailure); }
            catch (final RuntimeException ex) { LOGGER.log(Level.WARNING, "Disconnect handler failed", ex); }
        }
    }

    @Override
    public void close() {
        // Wake blocked RPC callers before touching OS streams/process teardown.
        onTransportClosed();
        connection.close();
    }

    private final class ServerRequestTask implements Runnable {

        private final Object idValue;
        private final String method;
        private final JSONObject params;

        ServerRequestTask(final Object idValue, final String method, final JSONObject params) {
            this.idValue = idValue;
            this.method = method;
            this.params = params;
        }

        @Override
        public void run() {
            final ServerRequestHandler handler = serverRequestHandler;
            if (handler == null) {
                sendResponse(idValue, null,
                        new JsonRpcError(INTERNAL_ERROR_CODE, "No server request handler for " + method, null));
                return;
            }
            try {
                final JSONObject result = handler.onServerRequest(idValue, method, params);
                sendResponse(idValue, result, null);
            } catch (final Exception ex) {
                final String detail = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                sendResponse(idValue, null, new JsonRpcError(INTERNAL_ERROR_CODE, detail, null));
            }
        }
    }

    private static final class WorkerThreadFactory implements ThreadFactory {

        private final AtomicInteger counter = new AtomicInteger(0);

        @Override
        public Thread newThread(final Runnable runnable) {
            final Thread thread = new Thread(runnable, "codex-rpc-worker-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}

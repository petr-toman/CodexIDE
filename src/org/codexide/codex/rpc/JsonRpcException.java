package org.codexide.codex.rpc;

/**
 * Thrown when a JSON-RPC call fails, times out, or the connection closes before
 * a response is received.
 */
public final class JsonRpcException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient JsonRpcError error;
    private final boolean outcomeUnknown;

    public JsonRpcException(final String message) {
        this(message, true);
    }

    public JsonRpcException(final String message, final boolean outcomeUnknown) {
        super(message);
        this.error = null;
        this.outcomeUnknown = outcomeUnknown;
    }

    public JsonRpcException(final JsonRpcError error) {
        super(error.message() == null ? ("JSON-RPC error " + error.code()) : error.message());
        this.error = error;
        this.outcomeUnknown = false;
    }

    /** True when a mutation might have reached the server; never retry automatically. */
    public boolean outcomeUnknown() { return outcomeUnknown; }

    /** Structured server error, or null for transport failures. */
    public JsonRpcError error() {
        return error;
    }
}

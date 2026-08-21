package org.codexide.codex.rpc;

/**
 * Thrown when a JSON-RPC call fails, times out, or the connection closes before
 * a response is received.
 */
public final class JsonRpcException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient JsonRpcError error;

    public JsonRpcException(final String message) {
        super(message);
        this.error = null;
    }

    public JsonRpcException(final JsonRpcError error) {
        super(error.message() == null ? ("JSON-RPC error " + error.code()) : error.message());
        this.error = error;
    }

    /**
     * Returns the structured RPC error, or {@code null} for transport-level
     * failures such as timeouts.
     */
    public JsonRpcError error() {
        return error;
    }
}

package org.codexide.codex.rpc;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.codexide.json.JSONObject;

/**
 * Tracks a single outstanding outgoing request until its response arrives.
 */
final class PendingCall {

    private final CountDownLatch latch;
    private volatile JSONObject result;
    private volatile JsonRpcError error;

    PendingCall() {
        this.latch = new CountDownLatch(1);
    }

    void complete(final JSONObject value) {
        this.result = value;
        this.latch.countDown();
    }

    void fail(final JsonRpcError value) {
        this.error = value;
        this.latch.countDown();
    }

    boolean await(final long timeoutMs) throws InterruptedException {
        if (timeoutMs <= 0L) {
            latch.await();
            return true;
        }
        return latch.await(timeoutMs, TimeUnit.MILLISECONDS);
    }

    JSONObject result() {
        return result;
    }

    JsonRpcError error() {
        return error;
    }
}

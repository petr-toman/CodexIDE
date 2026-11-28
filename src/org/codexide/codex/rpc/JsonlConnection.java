package org.codexide.codex.rpc;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.json.JSONObject;

/**
 * Newline-delimited JSON (JSONL) transport over a pair of byte streams.
 *
 * <p>
 * The Codex App Server stdio transport sends exactly one JSON-RPC message per line. This class owns
 * a single reader thread that splits the input stream on line boundaries and parses each line into
 * a {@link JSONObject}, and a synchronized writer that appends a trailing newline and flushes after
 * every message.
 */
public final class JsonlConnection implements AutoCloseable {

    private static final Logger LOGGER = Logger.getLogger(JsonlConnection.class.getName());

    private final InputStream input;
    private final OutputStream output;
    private final LineHandler handler;
    private final BufferedWriter writer;
    private final Object writeLock;
    private final AtomicBoolean running;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicBoolean started = new AtomicBoolean();
    private final Thread readerThread;

    public JsonlConnection(final InputStream input, final OutputStream output, final LineHandler handler) {
        if (input == null || output == null || handler == null) {
            throw new IllegalArgumentException("input, output and handler are required");
        }
        this.input = input;
        this.output = output;
        this.handler = handler;
        this.writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        this.writeLock = new Object();
        this.running = new AtomicBoolean(false);
        this.readerThread = new Thread(new ReaderLoop(), "codex-jsonl-reader");
        this.readerThread.setDaemon(true);
    }

    /**
     * Starts the background reader thread. Safe to call once.
     */
    public void start() {
        if (!closed.get() && started.compareAndSet(false, true)) {
            running.set(true);
            readerThread.start();
        }
    }

    /**
     * Serializes the given JSON value, appends a newline, and flushes it to the output stream.
     * Thread-safe.
     */
    public void send(final JSONObject message) throws IOException {
        final String encoded = message.toString();
        synchronized (writeLock) {
            if (closed.get() || !running.get()) {
                throw new IOException("Codex transport is closed");
            }
            writer.write(encoded);
            writer.write('\n');
            writer.flush();
        }
    }

    public boolean isRunning() {
        return running.get();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        running.set(false);
        // Never flush or wait for the writer lock during teardown. A broken child
        // may have stopped reading stdin while a sender holds that lock.
        closeQuietly(input);
        closeQuietly(output);
        readerThread.interrupt();
    }

    private static void closeQuietly(final java.io.Closeable closeable) {
        try {
            closeable.close();
        } catch (final IOException ex) {
            LOGGER.log(Level.FINE, "Error closing stream", ex);
        }
    }

    private final class ReaderLoop implements Runnable {

        @Override
        public void run() {
            final BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8), 512 * 1024);
            try {
                while (running.get()) {
                    final String line = reader.readLine();
                    if (line == null) {
                        break;
                    }
                    dispatchLine(line);
                }
            } catch (final IOException ex) {
                if (running.get()) {
                    handler.onTransportError(ex);
                }
            } finally {
                running.set(false);
                handler.onTransportClosed();
                close();
            }
        }

        private void dispatchLine(final String line) {
            final String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                return;
            }
            try {
                final JSONObject message = new JSONObject(trimmed);
                handler.onMessage(message);
            } catch (final RuntimeException ex) {
                handler.onTransportError(ex);
            }
        }
    }
}

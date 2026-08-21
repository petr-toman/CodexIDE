package org.codexide.codex;

/**
 * Receives lines written to the spawned server's standard error stream.
 */
public interface StderrSink {

    void onLine(String line);
}

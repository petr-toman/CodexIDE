package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * EXPERIMENTAL options for starting a realtime (voice) session on a thread. All fields are
 * optional ({@code RealtimeApi} fills the required {@code outputModality} with {@code "audio"}
 * when unset); the transport itself is chosen by {@code RealtimeApi} (websocket, which carries
 * no client-side fields).
 */
public final class RealtimeStartOptions {

    private String voice;
    private String outputModality;
    private String version;

    /** Requested assistant voice (a {@code RealtimeVoice} name), or null for the default. */
    public RealtimeStartOptions voice(final String voice) {
        this.voice = voice;
        return this;
    }

    /** Requested output modality ({@code "text"} or {@code "audio"}), or null. */
    public RealtimeStartOptions outputModality(final String outputModality) {
        this.outputModality = outputModality;
        return this;
    }

    /** Realtime conversation version ({@code "v1"} or {@code "v2"}), or null for the default. */
    public RealtimeStartOptions version(final String version) {
        this.version = version;
        return this;
    }

    public String voice() {
        return voice;
    }

    public String outputModality() {
        return outputModality;
    }

    public String version() {
        return version;
    }

    /** Adds the non-null options to {@code params}. */
    public void applyTo(final JSONObject params) {
        params.putOpt("voice", voice);
        params.putOpt("outputModality", outputModality);
        params.putOpt("version", version);
    }
}

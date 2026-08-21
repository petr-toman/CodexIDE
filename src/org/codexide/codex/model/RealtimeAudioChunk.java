package org.codexide.codex.model;

import java.util.Base64;

import org.codexide.json.JSONObject;

/**
 * EXPERIMENTAL realtime audio chunk ({@code ThreadRealtimeAudioChunk}): base64-encoded PCM16
 * little-endian samples plus their format. Sent by the client to stream microphone input and
 * received in {@code thread/realtime/outputAudio/delta} notifications.
 */
public final class RealtimeAudioChunk {

    private final String data;
    private final int sampleRate;
    private final int numChannels;
    private final String itemId;
    private final long samplesPerChannel;

    private RealtimeAudioChunk(final String data, final int sampleRate, final int numChannels,
                               final String itemId, final long samplesPerChannel) {
        this.data = data;
        this.sampleRate = sampleRate;
        this.numChannels = numChannels;
        this.itemId = itemId;
        this.samplesPerChannel = samplesPerChannel;
    }

    /** Wraps raw PCM16LE bytes into a chunk (base64-encodes them). */
    public static RealtimeAudioChunk of(final byte[] pcm, final int sampleRate, final int numChannels) {
        final int channels = Math.max(1, numChannels);
        final long samplesPerChannel = pcm == null ? 0L : pcm.length / (2L * channels);
        final String data = pcm == null ? "" : Base64.getEncoder().encodeToString(pcm);
        return new RealtimeAudioChunk(data, sampleRate, channels, null, samplesPerChannel);
    }

    public static RealtimeAudioChunk fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        return new RealtimeAudioChunk(
                object.optString("data", ""),
                object.optInt("sampleRate", 0),
                object.optInt("numChannels", 1),
                JsonSupport.optStringOrNull(object, "itemId"),
                object.optLong("samplesPerChannel", -1L));
    }

    /** Base64-encoded PCM16LE payload. */
    public String data() {
        return data;
    }

    public int sampleRate() {
        return sampleRate;
    }

    public int numChannels() {
        return numChannels;
    }

    /** Realtime item this chunk belongs to, when the server provides one. */
    public String itemId() {
        return itemId;
    }

    /** Samples per channel, or a negative value when not provided. */
    public long samplesPerChannel() {
        return samplesPerChannel;
    }

    /** Decodes the base64 payload back to raw PCM16LE bytes. */
    public byte[] pcmBytes() {
        if (data == null || data.isEmpty()) {
            return new byte[0];
        }
        try {
            return Base64.getDecoder().decode(data);
        } catch (final IllegalArgumentException ex) {
            return new byte[0];
        }
    }

    public JSONObject toJson() {
        final JSONObject object = new JSONObject();
        object.put("data", data);
        object.put("sampleRate", sampleRate);
        object.put("numChannels", numChannels);
        object.putOpt("itemId", itemId);
        if (samplesPerChannel >= 0L) {
            object.put("samplesPerChannel", samplesPerChannel);
        }
        return object;
    }
}

package org.codexide.audio;

/** Immutable audio-transcription preferences used by push-to-talk sessions. */
public final class AudioTranscriptionSettings {

    public enum Provider {
        OPENAI, WHISPER_CPP
    }

    private final boolean enabled;
    private final Provider provider;
    private final String openAiModel;
    private final String openAiApiKey;
    private final String whisperCppUrl;
    private final String audioInputDeviceId;

    public AudioTranscriptionSettings(final boolean enabled, final Provider provider,
                                      final String openAiModel,
                                      final String openAiApiKey, final String whisperCppUrl,
                                      final String audioInputDeviceId) {
        this.enabled = enabled;
        this.provider = provider == null ? Provider.OPENAI : provider;
        this.openAiModel = openAiModel;
        this.openAiApiKey = openAiApiKey;
        this.whisperCppUrl = whisperCppUrl;
        this.audioInputDeviceId = audioInputDeviceId == null ? "" : audioInputDeviceId;
    }

    public boolean enabled() {
        return enabled;
    }

    public Provider provider() {
        return provider;
    }

    public String openAiModel() {
        return openAiModel;
    }

    public String openAiApiKey() {
        return openAiApiKey;
    }

    public String whisperCppUrl() {
        return whisperCppUrl;
    }

    public String audioInputDeviceId() {
        return audioInputDeviceId;
    }

    public boolean isConfigured() {
        if (!enabled) {
            return false;
        }
        if (provider == Provider.OPENAI) {
            return openAiApiKey != null && !openAiApiKey.trim().isEmpty();
        }
        return whisperCppUrl != null && !whisperCppUrl.trim().isEmpty();
    }
}

package org.codexide.audio;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.CodexPlugin;
import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.SecurePreferencesFactory;
import org.eclipse.equinox.security.storage.StorageException;
import org.eclipse.jface.preference.IPreferenceStore;

/** Persistent provider settings and secure OpenAI credential storage. */
public final class AudioTranscriptionPreferences {

    public static final String PROVIDER_OPENAI = "openai";
    public static final String PROVIDER_WHISPER_CPP = "whisperCpp";
    public static final String DEFAULT_OPENAI_MODEL = "gpt-4o-mini-transcribe";
    public static final String DEFAULT_WHISPER_CPP_URL = "http://127.0.0.1:8080/inference";

    public static final String PREF_ENABLED = "audioTranscriptionEnabled";
    public static final String PREF_PROVIDER = "audioTranscriptionProvider";
    public static final String PREF_OPENAI_MODEL = "audioTranscriptionOpenAiModel";
    public static final String PREF_WHISPER_CPP_URL = "audioTranscriptionWhisperCppUrl";
    public static final String PREF_AUDIO_INPUT_DEVICE_ID = "audioTranscriptionInputDeviceId";
    public static final String PREF_AUDIO_INPUT_DEVICE_NAME = "audioTranscriptionInputDeviceName";

    private static final Logger LOGGER = Logger.getLogger(AudioTranscriptionPreferences.class.getName());
    private static final String SECURE_NODE = "/org.codexide/audioTranscription";
    private static final String SECURE_OPENAI_API_KEY = "openAiApiKey";

    private AudioTranscriptionPreferences() {
    }

    public static void initializeDefaults(final IPreferenceStore store) {
        store.setDefault(PREF_ENABLED, false);
        store.setDefault(PREF_PROVIDER, PROVIDER_OPENAI);
        store.setDefault(PREF_OPENAI_MODEL, DEFAULT_OPENAI_MODEL);
        store.setDefault(PREF_WHISPER_CPP_URL, DEFAULT_WHISPER_CPP_URL);
        store.setDefault(PREF_AUDIO_INPUT_DEVICE_ID, AudioInputDevices.SYSTEM_DEFAULT_ID);
        store.setDefault(PREF_AUDIO_INPUT_DEVICE_NAME, AudioInputDevices.SYSTEM_DEFAULT_NAME);
    }

    public static AudioTranscriptionSettings load() {
        final CodexPlugin plugin = CodexPlugin.getDefault();
        if (plugin == null) {
            return new AudioTranscriptionSettings(false, AudioTranscriptionSettings.Provider.OPENAI,
                    DEFAULT_OPENAI_MODEL, environmentApiKey(), DEFAULT_WHISPER_CPP_URL,
                    AudioInputDevices.SYSTEM_DEFAULT_ID);
        }
        final IPreferenceStore store = plugin.getPreferenceStore();
        final String providerValue = store.getString(PREF_PROVIDER);
        final AudioTranscriptionSettings.Provider provider = PROVIDER_WHISPER_CPP.equals(providerValue)
                ? AudioTranscriptionSettings.Provider.WHISPER_CPP
                : AudioTranscriptionSettings.Provider.OPENAI;
        return new AudioTranscriptionSettings(store.getBoolean(PREF_ENABLED), provider,
                nonEmpty(store.getString(PREF_OPENAI_MODEL), DEFAULT_OPENAI_MODEL),
                resolvedOpenAiApiKey(),
                nonEmpty(store.getString(PREF_WHISPER_CPP_URL), DEFAULT_WHISPER_CPP_URL),
                store.getString(PREF_AUDIO_INPUT_DEVICE_ID));
    }

    public static boolean isEnabled() {
        final CodexPlugin plugin = CodexPlugin.getDefault();
        return plugin != null && plugin.getPreferenceStore().getBoolean(PREF_ENABLED);
    }

    public static String storedOpenAiApiKey() {
        try {
            return secureNode().get(SECURE_OPENAI_API_KEY, "");
        } catch (final StorageException ex) {
            LOGGER.log(Level.WARNING, "Unable to read the OpenAI API key from secure storage", ex);
            return "";
        }
    }

    public static String resolvedOpenAiApiKey() {
        final String stored = storedOpenAiApiKey();
        return stored == null || stored.trim().isEmpty() ? environmentApiKey() : stored.trim();
    }

    public static void storeOpenAiApiKey(final String apiKey) throws StorageException, IOException {
        final ISecurePreferences node = secureNode();
        final String value = apiKey == null ? "" : apiKey.trim();
        if (value.isEmpty()) {
            node.remove(SECURE_OPENAI_API_KEY);
        } else {
            node.put(SECURE_OPENAI_API_KEY, value, true);
        }
        node.flush();
    }

    public static boolean hasEnvironmentApiKey() {
        return !environmentApiKey().isEmpty();
    }

    private static ISecurePreferences secureNode() {
        return SecurePreferencesFactory.getDefault().node(SECURE_NODE);
    }

    private static String environmentApiKey() {
        final String value = System.getenv("OPENAI_API_KEY");
        return value == null ? "" : value.trim();
    }

    private static String nonEmpty(final String value, final String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }
}

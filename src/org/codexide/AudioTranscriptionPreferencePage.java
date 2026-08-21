package org.codexide;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.codexide.audio.AudioInputDevice;
import org.codexide.audio.AudioInputDevices;
import org.codexide.audio.AudioTranscriptionPreferences;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

/** Configures the provider used to turn push-to-talk recordings into composer text. */
public final class AudioTranscriptionPreferencePage extends PreferencePage
        implements IWorkbenchPreferencePage {

    private static final String[] OPENAI_MODELS = {
        "gpt-4o-mini-transcribe", "gpt-4o-transcribe", "whisper-1"
    };

    private Button enableTranscriptionButton;
    private Combo audioInputCombo;
    private Button refreshAudioInputsButton;
    private List<AudioInputDevice> audioInputDevices = new ArrayList<AudioInputDevice>();
    private Button openAiRadio;
    private Combo openAiModelCombo;
    private Text openAiApiKeyText;
    private Button showApiKeyButton;
    private Label environmentKeyLabel;
    private Button whisperCppRadio;
    private Text whisperCppUrlText;

    public AudioTranscriptionPreferencePage() {
        setDescription("Choose how push-to-talk recordings are transcribed before they are inserted "
                + "into the Codex message composer.");
    }

    @Override
    public void init(final IWorkbench workbench) {
        // Preferences are loaded when the controls are created.
    }

    @Override
    protected Control createContents(final Composite parent) {
        final Composite area = new Composite(parent, SWT.NONE);
        area.setLayout(new GridLayout(1, false));
        area.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        enableTranscriptionButton = new Button(area, SWT.CHECK);
        enableTranscriptionButton.setText("Enable audio transcription");
        enableTranscriptionButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        enableTranscriptionButton.setToolTipText(
                "Show push-to-talk in conversation windows and allow microphone transcription");
        enableTranscriptionButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                updateEnablement();
                setErrorMessage(null);
            }
        });

        createAudioInputGroup(area);
        createOpenAiGroup(area);
        createWhisperCppGroup(area);
        loadValues();
        updateEnablement();
        return area;
    }

    private void createAudioInputGroup(final Composite parent) {
        final Group group = new Group(parent, SWT.NONE);
        group.setText("Audio input");
        group.setLayout(new GridLayout(3, false));
        group.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        final Label deviceLabel = rightLabel(group, "Input device");
        deviceLabel.setToolTipText("Microphone or capture device used by push-to-talk");
        audioInputCombo = new Combo(group, SWT.DROP_DOWN | SWT.READ_ONLY);
        audioInputCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        audioInputCombo.setToolTipText("System default follows the operating system's current input device");

        refreshAudioInputsButton = new Button(group, SWT.PUSH);
        refreshAudioInputsButton.setText("Refresh");
        refreshAudioInputsButton.setToolTipText("Re-scan audio input devices");
        refreshAudioInputsButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                final AudioInputDevice selected = selectedAudioInputDevice();
                refreshAudioInputDevices(selected == null ? "" : selected.id(),
                        selected == null ? "" : selected.savedName());
            }
        });
    }

    private void createOpenAiGroup(final Composite parent) {
        final Composite group = new Composite(parent, SWT.NONE);
        final GridLayout layout = new GridLayout(2, false);
        layout.marginWidth = 0;
        group.setLayout(layout);
        group.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        boldTitleLabel(group, "OpenAI transcription API");

        openAiRadio = new Button(group, SWT.RADIO);
        openAiRadio.setText("Use OpenAI");
        openAiRadio.setLayoutData(spanTwoColumns());
        openAiRadio.addSelectionListener(providerSelectionListener(true));

        final Label modelLabel = rightLabel(group, "Model");
        modelLabel.setToolTipText("Speech-to-text model used for each completed recording");
        openAiModelCombo = new Combo(group, SWT.DROP_DOWN);
        openAiModelCombo.setItems(OPENAI_MODELS);
        openAiModelCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        final Label keyLabel = rightLabel(group, "API key");
        keyLabel.setToolTipText("Stored in Eclipse secure storage, never in the normal preference file");
        openAiApiKeyText = new Text(group, SWT.BORDER | SWT.PASSWORD);
        openAiApiKeyText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        openAiApiKeyText.setToolTipText("OpenAI Platform API key (leave empty to use OPENAI_API_KEY)");

        final Label emptyLabel = new Label(group, SWT.NONE);
        emptyLabel.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        showApiKeyButton = new Button(group, SWT.CHECK);
        showApiKeyButton.setText("Show API key");
        showApiKeyButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                openAiApiKeyText.setEchoChar(showApiKeyButton.getSelection() ? '\0' : '\u2022');
            }
        });

        final Label environmentEmptyLabel = new Label(group, SWT.NONE);
        environmentEmptyLabel.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        environmentKeyLabel = new Label(group, SWT.WRAP);
        environmentKeyLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
    }

    private void createWhisperCppGroup(final Composite parent) {
        final Composite group = new Composite(parent, SWT.NONE);
        final GridLayout layout = new GridLayout(2, false);
        layout.marginWidth = 0;
        group.setLayout(layout);
        group.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        boldTitleLabel(group, "Whisper.cpp server");

        whisperCppRadio = new Button(group, SWT.RADIO);
        whisperCppRadio.setText("Use Whisper.cpp");
        whisperCppRadio.setLayoutData(spanTwoColumns());
        whisperCppRadio.addSelectionListener(providerSelectionListener(false));

        final Label urlLabel = rightLabel(group, "Server URL");
        urlLabel.setToolTipText("A complete /inference endpoint or an HTTP(S) base URL");
        whisperCppUrlText = new Text(group, SWT.BORDER);
        whisperCppUrlText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        whisperCppUrlText.setToolTipText("Example: http://127.0.0.1:8080/inference");

        final Label emptyLabel = new Label(group, SWT.NONE);
        emptyLabel.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        final Label help = new Label(group, SWT.WRAP);
        help.setText("If only a base URL is entered, /inference is appended automatically. "
                + "OpenAI-compatible /v1/audio/transcriptions URLs are also accepted.");
        help.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
    }

    /**
     * The provider radios live in separate visual groups, so SWT does not make them mutually
     * exclusive automatically. Keep their selection and dependent-field enablement in sync here.
     */
    private SelectionAdapter providerSelectionListener(final boolean selectOpenAi) {
        return new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                final Button selected = (Button) event.widget;
                if (!selected.getSelection()) {
                    return;
                }
                openAiRadio.setSelection(selectOpenAi);
                whisperCppRadio.setSelection(!selectOpenAi);
                updateEnablement();
                setErrorMessage(null);
            }
        };
    }

    private void loadValues() {
        final IPreferenceStore store = getPreferenceStore();
        enableTranscriptionButton.setSelection(
                store.getBoolean(AudioTranscriptionPreferences.PREF_ENABLED));
        refreshAudioInputDevices(
                store.getString(AudioTranscriptionPreferences.PREF_AUDIO_INPUT_DEVICE_ID),
                store.getString(AudioTranscriptionPreferences.PREF_AUDIO_INPUT_DEVICE_NAME));
        final boolean whisper = AudioTranscriptionPreferences.PROVIDER_WHISPER_CPP.equals(
                store.getString(AudioTranscriptionPreferences.PREF_PROVIDER));
        openAiRadio.setSelection(!whisper);
        whisperCppRadio.setSelection(whisper);
        openAiModelCombo.setText(nonEmpty(
                store.getString(AudioTranscriptionPreferences.PREF_OPENAI_MODEL),
                AudioTranscriptionPreferences.DEFAULT_OPENAI_MODEL));
        openAiApiKeyText.setText(AudioTranscriptionPreferences.storedOpenAiApiKey());
        whisperCppUrlText.setText(nonEmpty(
                store.getString(AudioTranscriptionPreferences.PREF_WHISPER_CPP_URL),
                AudioTranscriptionPreferences.DEFAULT_WHISPER_CPP_URL));
        environmentKeyLabel.setText(AudioTranscriptionPreferences.hasEnvironmentApiKey()
                ? "OPENAI_API_KEY is available and will be used when this field is empty."
                : "The key is encrypted by Eclipse secure storage. OPENAI_API_KEY is also supported.");
    }

    @Override
    public boolean performOk() {
        setErrorMessage(null);
        final String model = openAiModelCombo.getText().trim();
        final String apiKey = openAiApiKeyText.getText().trim();
        final String whisperUrl = whisperCppUrlText.getText().trim();
        final AudioInputDevice audioInput = selectedAudioInputDevice();
        final boolean enabled = enableTranscriptionButton.getSelection();
        if (enabled && openAiRadio.getSelection()) {
            if (model.isEmpty()) {
                setErrorMessage("Select an OpenAI transcription model.");
                return false;
            }
            if (apiKey.isEmpty() && !AudioTranscriptionPreferences.hasEnvironmentApiKey()) {
                setErrorMessage("Enter an OpenAI API key or define OPENAI_API_KEY.");
                return false;
            }
        } else if (enabled && !isHttpUrl(whisperUrl)) {
            setErrorMessage("Enter a valid HTTP or HTTPS Whisper.cpp server URL.");
            return false;
        }

        try {
            AudioTranscriptionPreferences.storeOpenAiApiKey(apiKey);
        } catch (final Exception ex) {
            setErrorMessage("Unable to save the API key in Eclipse secure storage: " + ex.getMessage());
            return false;
        }
        final IPreferenceStore store = getPreferenceStore();
        store.setValue(AudioTranscriptionPreferences.PREF_ENABLED, enabled);
        store.setValue(AudioTranscriptionPreferences.PREF_PROVIDER,
                openAiRadio.getSelection() ? AudioTranscriptionPreferences.PROVIDER_OPENAI
                        : AudioTranscriptionPreferences.PROVIDER_WHISPER_CPP);
        store.setValue(AudioTranscriptionPreferences.PREF_OPENAI_MODEL, model);
        store.setValue(AudioTranscriptionPreferences.PREF_WHISPER_CPP_URL, whisperUrl);
        store.setValue(AudioTranscriptionPreferences.PREF_AUDIO_INPUT_DEVICE_ID,
                audioInput == null ? AudioInputDevices.SYSTEM_DEFAULT_ID : audioInput.id());
        store.setValue(AudioTranscriptionPreferences.PREF_AUDIO_INPUT_DEVICE_NAME,
                audioInput == null ? AudioInputDevices.SYSTEM_DEFAULT_NAME : audioInput.savedName());
        return super.performOk();
    }

    @Override
    protected void performDefaults() {
        enableTranscriptionButton.setSelection(false);
        openAiRadio.setSelection(true);
        whisperCppRadio.setSelection(false);
        openAiModelCombo.setText(AudioTranscriptionPreferences.DEFAULT_OPENAI_MODEL);
        openAiApiKeyText.setText("");
        whisperCppUrlText.setText(AudioTranscriptionPreferences.DEFAULT_WHISPER_CPP_URL);
        refreshAudioInputDevices(AudioInputDevices.SYSTEM_DEFAULT_ID,
                AudioInputDevices.SYSTEM_DEFAULT_NAME);
        showApiKeyButton.setSelection(false);
        openAiApiKeyText.setEchoChar('\u2022');
        setErrorMessage(null);
        updateEnablement();
        super.performDefaults();
    }

    @Override
    protected IPreferenceStore doGetPreferenceStore() {
        return CodexPlugin.getDefault().getPreferenceStore();
    }

    private void updateEnablement() {
        final boolean enabled = enableTranscriptionButton.getSelection();
        final boolean openAi = openAiRadio.getSelection();
        audioInputCombo.setEnabled(enabled);
        refreshAudioInputsButton.setEnabled(enabled);
        openAiRadio.setEnabled(enabled);
        whisperCppRadio.setEnabled(enabled);
        openAiModelCombo.setEnabled(enabled && openAi);
        openAiApiKeyText.setEnabled(enabled && openAi);
        showApiKeyButton.setEnabled(enabled && openAi);
        environmentKeyLabel.setEnabled(enabled && openAi);
        whisperCppUrlText.setEnabled(enabled && !openAi);
    }

    /** Rebuilds the device combo and preserves a saved device even when it is currently absent. */
    private void refreshAudioInputDevices(final String selectedId, final String selectedName) {
        List<AudioInputDevice> found;
        try {
            found = AudioInputDevices.list();
        } catch (final RuntimeException ex) {
            found = new ArrayList<AudioInputDevice>();
            found.add(AudioInputDevices.systemDefault());
        }
        final String wantedId = selectedId == null ? "" : selectedId;
        int selectedIndex = -1;
        final int count = found.size();
        for (int i = 0; i < count; i++) {
            if (wantedId.equals(found.get(i).id())) {
                selectedIndex = i;
                break;
            }
        }
        if (selectedIndex < 0 && !wantedId.isEmpty()) {
            found.add(AudioInputDevices.unavailable(wantedId, selectedName));
            selectedIndex = found.size() - 1;
        }
        if (selectedIndex < 0) {
            selectedIndex = 0;
        }
        audioInputDevices = found;
        final String[] labels = new String[found.size()];
        final int labelCount = found.size();
        for (int i = 0; i < labelCount; i++) {
            labels[i] = found.get(i).displayName();
        }
        audioInputCombo.setItems(labels);
        if (labels.length > 0) {
            audioInputCombo.select(selectedIndex);
        }
    }

    private AudioInputDevice selectedAudioInputDevice() {
        final int index = audioInputCombo.getSelectionIndex();
        return index < 0 || index >= audioInputDevices.size() ? null : audioInputDevices.get(index);
    }

    private static boolean isHttpUrl(final String value) {
        try {
            final URI uri = URI.create(value);
            return uri.getHost() != null
                    && ("http".equalsIgnoreCase(uri.getScheme())
                            || "https".equalsIgnoreCase(uri.getScheme()));
        } catch (final IllegalArgumentException ex) {
            return false;
        }
    }

    private static Label boldTitleLabel(final Composite parent, final String text) {
        final Label label = new Label(parent, SWT.NONE);
        label.setText(text);
        label.setFont(JFaceResources.getFontRegistry().getBold(JFaceResources.DEFAULT_FONT));
        label.setLayoutData(spanTwoColumns());
        return label;
    }

    private static Label rightLabel(final Composite parent, final String text) {
        final Label label = new Label(parent, SWT.RIGHT);
        label.setText(text);
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        return label;
    }

    private static GridData spanTwoColumns() {
        final GridData data = new GridData(SWT.LEFT, SWT.CENTER, true, false);
        data.horizontalSpan = 2;
        return data;
    }

    private static String nonEmpty(final String value, final String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }
}

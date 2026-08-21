package org.codexide;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.DisposeEvent;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

/**
 * Inline panel shown within the chat history when the agent requests user input
 * ({@code item/tool/requestUserInput}). Renders each question with its options as radio buttons
 * (with the option description underneath), an "Other" free text entry when the question allows it,
 * or a plain text field when there are no options. Blocks the calling worker thread via a
 * {@link CountDownLatch} until the user submits or cancels.
 */
final class UserInputPanel extends Composite {

    private final CountDownLatch latch = new CountDownLatch(1);
    private final List<QuestionField> fields = new ArrayList<QuestionField>();
    private final Font questionLabelFont;
    private JSONObject result;

    UserInputPanel(final Composite parent, final JSONArray questions) {
        super(parent, SWT.BORDER);
        setLayout(new GridLayout(1, false));
        setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        setBackground(parent.getDisplay().getSystemColor(SWT.COLOR_WIDGET_BACKGROUND));

        final FontData[] baseFontData = getFont().getFontData();
        final FontData[] boldFontData = new FontData[baseFontData.length];
        for (int i = 0; i < baseFontData.length; i++) {
            boldFontData[i] = new FontData(baseFontData[i].getName(), baseFontData[i].getHeight(), SWT.BOLD);
        }
        questionLabelFont = new Font(getDisplay(), boldFontData);
        addDisposeListener(new DisposeListener() {
            @Override
            public void widgetDisposed(final DisposeEvent event) {
                questionLabelFont.dispose();
            }
        });

        final Label header = new Label(this, SWT.WRAP);
        header.setText("The agent has questions for you");
        header.setForeground(parent.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
        header.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        final int count = questions == null ? 0 : questions.size();
        for (int i = 0; i < count; i++) {
            final JSONObject question = questions.optJSONObject(i);
            if (question == null) {
                continue;
            }
            addQuestion(question);
        }

        final Composite buttonRow = new Composite(this, SWT.NONE);
        buttonRow.setLayout(new GridLayout(2, true));
        buttonRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        final Button submitButton = new Button(buttonRow, SWT.PUSH);
        submitButton.setText("Submit");
        submitButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        submitButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                submit();
            }
        });

        final Button cancelButton = new Button(buttonRow, SWT.PUSH);
        cancelButton.setText("Cancel");
        cancelButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        cancelButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                cancel();
            }
        });
    }

    private void addQuestion(final JSONObject question) {
        final String id = question.optString("id", null);
        final String header = question.optString("header", null);
        final String prompt = question.optString("question", null);
        final boolean isSecret = question.optBoolean("isSecret", false);
        final boolean isOther = question.optBoolean("isOther", false);
        final JSONArray options = question.optJSONArray("options");

        // Own composite per question: SWT groups radio buttons by parent composite.
        final Composite box = new Composite(this, SWT.NONE);
        final GridLayout boxLayout = new GridLayout(1, false);
        boxLayout.marginWidth = 0;
        boxLayout.verticalSpacing = 2;
        box.setLayout(boxLayout);
        box.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        box.setBackground(getBackground());

        if (prompt != null || header != null) {
            final Label questionLabel = new Label(box, SWT.WRAP);
            questionLabel.setText(prompt != null ? prompt : header);
            questionLabel.setFont(questionLabelFont);
            questionLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            questionLabel.setBackground(getBackground());
        }

        final QuestionField field = new QuestionField(id);
        final int optionCount = options == null ? 0 : options.size();
        for (int i = 0; i < optionCount; i++) {
            final JSONObject option = options.optJSONObject(i);
            if (option == null) {
                continue;
            }
            final String label = option.optString("label", "");
            final String description = option.optString("description", null);
            final Button radio = new Button(box, SWT.RADIO | SWT.WRAP);
            radio.setText(label);
            radio.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            radio.setBackground(getBackground());
            field.optionButtons.add(radio);
            if (description != null && !description.isEmpty() && !description.equals(label)) {
                final Label descriptionLabel = new Label(box, SWT.WRAP);
                descriptionLabel.setText(description);
                descriptionLabel.setForeground(getDisplay().getSystemColor(SWT.COLOR_BLACK));
                descriptionLabel.setBackground(getBackground());
                final GridData descriptionData = new GridData(SWT.FILL, SWT.CENTER, true, false);
                descriptionData.horizontalIndent = 20;
                descriptionLabel.setLayoutData(descriptionData);
            }
        }

        if (optionCount == 0) {
            // Free-form question: a single text field.
            final int style = SWT.BORDER | (isSecret ? SWT.PASSWORD : SWT.NONE);
            final Text text = new Text(box, style);
            text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            field.otherText = text;
        } else if (isOther) {
            // "Other" choice: a radio that enables its own text field.
            final Composite otherRow = new Composite(box, SWT.NONE);
            final GridLayout otherLayout = new GridLayout(2, false);
            otherLayout.marginWidth = 0;
            otherLayout.marginHeight = 0;
            otherRow.setLayout(otherLayout);
            otherRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            otherRow.setBackground(getBackground());
            final Button otherRadio = new Button(otherRow, SWT.RADIO);
            otherRadio.setText("Other:");
            otherRadio.setBackground(getBackground());
            final int style = SWT.BORDER | (isSecret ? SWT.PASSWORD : SWT.NONE);
            final Text otherText = new Text(otherRow, style);
            otherText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            otherText.setEnabled(false);
            field.otherRadio = otherRadio;
            field.otherText = otherText;
            // The "Other" radio lives in a nested composite, so it is not grouped with the
            // option radios: deselect them manually (and vice versa) and toggle the text field.
            otherRadio.addSelectionListener(new SelectionAdapter() {
                @Override
                public void widgetSelected(final SelectionEvent event) {
                    for (final Button optionButton : field.optionButtons) {
                        optionButton.setSelection(false);
                    }
                    otherText.setEnabled(true);
                    otherText.setFocus();
                }
            });
            for (final Button optionButton : field.optionButtons) {
                optionButton.addSelectionListener(new SelectionAdapter() {
                    @Override
                    public void widgetSelected(final SelectionEvent event) {
                        otherRadio.setSelection(false);
                        otherText.setEnabled(false);
                    }
                });
            }
        }
        fields.add(field);
    }

    /** UI thread only: collects answers and signals the waiting worker thread. */
    private void submit() {
        final JSONObject answers = new JSONObject();
        for (final QuestionField field : fields) {
            final JSONObject answer = new JSONObject();
            final JSONArray answerArray = new JSONArray();
            answerArray.add(field.getValue());
            answer.put("answers", answerArray);
            answers.put(field.id, answer);
        }
        final JSONObject response = new JSONObject();
        response.put("answers", answers);
        result = response;
        latch.countDown();
    }

    /** UI thread only: signals the waiting worker thread with an empty answer set. */
    private void cancel() {
        result = emptyResponse();
        latch.countDown();
    }

    /** Valid wire form for "no answers": the response object requires {@code answers}. */
    private static JSONObject emptyResponse() {
        final JSONObject response = new JSONObject();
        response.put("answers", new JSONObject());
        return response;
    }

    /**
     * Blocks the calling thread until the user submits or cancels. Returns the response object, or
     * an empty answer set if interrupted.
     */
    JSONObject waitForAnswer() {
        try {
            latch.await();
        } catch (final InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        return result != null ? result : emptyResponse();
    }

    private static final class QuestionField {
        final String id;
        final List<Button> optionButtons = new ArrayList<Button>();
        Button otherRadio;
        Text otherText;

        QuestionField(final String id) {
            this.id = id;
        }

        String getValue() {
            for (final Button optionButton : optionButtons) {
                if (optionButton.getSelection()) {
                    return optionButton.getText();
                }
            }
            if (otherText != null && (otherRadio == null || otherRadio.getSelection())) {
                return otherText.getText();
            }
            return "";
        }
    }
}

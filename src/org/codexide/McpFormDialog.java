package org.codexide;

import org.codexide.codex.event.ElicitationRequest;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/** Explicit data entry for MCP forms. The request schema is shown alongside the editable JSON. */
final class McpFormDialog extends TitleAreaDialog {
    private final ElicitationRequest request;
    private Text input;
    private JSONObject result;

    McpFormDialog(final Shell parent, final ElicitationRequest request) {
        super(parent);
        this.request = request;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    @Override
    protected Point getInitialSize() { return new Point(680, 575); }

    @Override
    protected Control createDialogArea(final Composite parent) {
        final Composite top = (Composite) super.createDialogArea(parent);
        setTitle("Input requested by " + request.serverName());
        setMessage((request.message() == null ? "" : request.message() + "\n") + "Enter the requested values as a JSON object.");
        final Composite area = new Composite(top, SWT.NONE);
        area.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        area.setLayout(new GridLayout(1, false));
        final Text schema = new Text(area, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL | SWT.READ_ONLY);
        schema.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        schema.setText(request.requestedSchema() instanceof JSONObject object ? object.toString(2) : "{}");
        input = new Text(area, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL);
        input.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        input.setText("{\n  \n}");
        input.setSelection(4);
        return top;
    }

    @Override
    protected void okPressed() {
        try {
            final JSONObject value = new JSONObject(input.getText());
            if (request.requestedSchema() instanceof JSONObject schema) {
                final String error = validate(value, schema, "Form");
                if (error != null) {
                    setErrorMessage(error);
                    return;
                }
            }
            result = value;
            super.okPressed();
        } catch (final RuntimeException ex) {
            setErrorMessage("Enter a valid JSON object.");
        }
    }

    JSONObject result() { return result; }

    static String validate(final Object value, final JSONObject schema, final String field) {
        final String type = schema.optString("type", "");
        final boolean valid = switch (type) {
            case "object" -> value instanceof JSONObject;
            case "array" -> value instanceof JSONArray;
            case "string" -> value instanceof String;
            case "boolean" -> value instanceof Boolean;
            case "number" -> value instanceof Number;
            case "integer" -> value instanceof Number number && Math.rint(number.doubleValue()) == number.doubleValue();
            case "null" -> value == null || value == JSONObject.NULL;
            default -> true;
        };
        if (!valid) { return field + " must be of type " + type + "."; }
        final JSONArray choices = schema.optJSONArray("enum");
        if (choices != null) {
            boolean included = false;
            for (int i = 0; i < choices.size(); i++) { included |= java.util.Objects.equals(value, choices.opt(i)); }
            if (!included) { return field + " must match one of the listed values."; }
        }
        if (value instanceof JSONObject object) {
            final JSONArray required = schema.optJSONArray("required");
            if (required != null) {
                for (int i = 0; i < required.size(); i++) {
                    final String key = required.optString(i, "");
                    if (!object.has(key)) { return "Missing required field " + key + "."; }
                }
            }
            final JSONObject properties = schema.optJSONObject("properties");
            for (final String key : object.keySet()) {
                final JSONObject nested = properties == null ? null : properties.optJSONObject(key);
                if (nested == null && !schema.optBoolean("additionalProperties", true)) { return "Unexpected field " + key + "."; }
                if (nested != null) {
                    final String error = validate(object.opt(key), nested, field + "." + key);
                    if (error != null) { return error; }
                }
            }
        }
        if (value instanceof JSONArray array && schema.optJSONObject("items") != null) {
            for (int i = 0; i < array.size(); i++) {
                final String error = validate(array.opt(i), schema.optJSONObject("items"), field + "[" + i + "]");
                if (error != null) { return error; }
            }
        }
        return null;
    }
}

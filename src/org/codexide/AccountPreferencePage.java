package org.codexide;

import org.codexide.codex.model.Account;
import org.codexide.codex.model.RateLimits;
import org.codexide.codex.model.TokenUsage;
import org.codexide.json.JSONObject;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Link;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

/**
 * "Codex" preference page: shows who is logged in and the remaining rate limits
 * ({@code account/read}, {@code account/rateLimits/read}) and offers ChatGPT / API-key login and
 * logout ({@code account/login/start}, {@code account/logout}). Long-running calls run on the
 * shared session executor; the labels refresh on the UI thread. The page acts directly on the
 * app-server account, so there is nothing to apply or restore.
 */
public final class AccountPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {

    private Label statusLabel;
    private Label rateLabel;
    private Label usageLabel;

    private boolean connected;

    public AccountPreferencePage() {
        noDefaultAndApplyButton();
    }

    @Override
    public void init(final IWorkbench workbench) {
        // Nothing to prepare: the page talks directly to the app-server.
    }

    @Override
    protected Control createContents(final Composite parent) {
        final Composite area = new Composite(parent, SWT.NONE);
        area.setLayout(new GridLayout(1, false));
        area.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        statusLabel = new Label(area, SWT.WRAP);
        statusLabel.setLayoutData(gridWide());
        statusLabel.setText("Connecting to codex app-server");

        rateLabel = new Label(area, SWT.WRAP);
        rateLabel.setLayoutData(gridWide());
        rateLabel.setText("");

        usageLabel = new Label(area, SWT.WRAP);
        usageLabel.setLayoutData(gridWide());
        usageLabel.setText("");

        final Group prerequisites = new Group(area, SWT.NONE);
        prerequisites.setText("Prerequisites");
        prerequisites.setLayout(new GridLayout(1, false));
        prerequisites.setLayoutData(gridWide());

        final Label requirements = new Label(prerequisites, SWT.WRAP);
        requirements.setLayoutData(gridWide());
        requirements.setText("Install Codex CLI for macOS/Linux (Terminal) or Windows (PowerShell), "
                + "then run 'codex' and sign in.");

        final Link installation = new Link(prerequisites, SWT.WRAP);
        installation.setLayoutData(gridWide());
        final String installationUrl = "https://developers.openai.com/codex/cli/";
        installation.setText("Install Codex CLI: <a href=\"" + installationUrl + "\">" + installationUrl + "</a>");
        installation.addListener(SWT.Selection, event -> Program.launch(installationUrl));

        final Group capabilities = new Group(area, SWT.NONE);
        capabilities.setText("What CodexIDE can do");
        capabilities.setLayout(new GridLayout(1, false));
        capabilities.setLayoutData(gridWide());

        final Label description = new Label(capabilities, SWT.WRAP);
        description.setLayoutData(gridWide());
        description.setText("Bring the Codex CLI agent into Eclipse to explain and edit code, open files "
                + "and run local commands. Connect configured MCP tools, including SAP ADT MCP, "
                + "to work with ABAP repositories. AI-directed actions follow your configured permissions.");

        connect();
        return area;
    }

    private static GridData gridWide() {
        final GridData data = new GridData(SWT.FILL, SWT.CENTER, true, false);
        data.widthHint = 460;
        return data;
    }

    // ------------------------------------------------------------------
    // Data loading
    // ------------------------------------------------------------------

    /** Establishes (or re-tries) the connection, then loads the account. */
    private void connect() {
        CodexPlugin.getDefault().whenConnected(error -> {
            if (statusLabel == null || statusLabel.isDisposed()) {
                return;
            }
            if (error != null) {
                connected = false;
                setStatus("Connection error: " + error.getMessage());
                return;
            }
            connected = true;
            reload();
        });
    }

    private void reload() {
        if (!connected) {
            connect();
            return;
        }
        setStatus("Loading account information");
        setRate("");
        setUsage("");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                Account account = null;
                String accountError = null;
                RateLimits limits = null;
                TokenUsage usage = null;
                try {
                    account = session.client().account().read(false);
                } catch (final Exception ex) {
                    accountError = ex.getMessage();
                }
                try {
                    limits = session.client().account().rateLimitsRead();
                } catch (final Exception ex) {
                    // Rate limits are unavailable when not logged in; ignore.
                }
                try {
                    final JSONObject usageResult = session.client().account().usageRead();
                    usage = TokenUsage.fromJson(usageResult.optJSONObject("summary"));
                } catch (final Exception ex) {
                    // Token usage may not be available; ignore.
                }
                final Account finalAccount = account;
                final String finalError = accountError;
                final RateLimits finalLimits = limits;
                final TokenUsage finalUsage = usage;
                asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        setStatus(describeAccount(finalAccount, finalError));
                        setRate(describeRateLimits(finalLimits));
                        setUsage(describeTokenUsage(finalUsage));

                    }
                });
            }
        });
    }

    private static String describeAccount(final Account account, final String error) {
        if (account == null) {
            return "Unable to read the account" + (error == null ? "." : ": " + error);
        }
        if (!account.isLoggedIn()) {
            return "Not logged in. Log in with ChatGPT or an API key to use Codex.";
        }
        final StringBuilder out = new StringBuilder("Logged in");
        if (account.type() != null) {
            out.append(" (").append(account.type()).append(" account)");
        }
        if (account.email() != null) {
            out.append("\nEmail: ").append(account.email());
        }
        if (account.planType() != null) {
            out.append("\nPlan: ").append(account.planType());
        }
        return out.toString();
    }

    private static String describeRateLimits(final RateLimits limits) {
        if (limits == null) {
            return "";
        }
        final StringBuilder out = new StringBuilder();
        if (limits.limitName() != null) {
            out.append("Limit: ").append(limits.limitName()).append('\n');
        }
        appendWindow(out, "Primary", limits.primary());
        appendWindow(out, "Secondary", limits.secondary());
        if (limits.rateLimitReachedType() != null) {
            out.append("Rate limit reached: ").append(limits.rateLimitReachedType());
        }
        return out.toString().trim();
    }

    private static void appendWindow(final StringBuilder out, final String label, final JSONObject window) {
        if (window == null) {
            return;
        }
        final double usedPercent = window.optDouble("usedPercent", -1);
        out.append(label).append(": ");
        if (usedPercent >= 0) {
            out.append(String.format("%.0f%% used", usedPercent));
        } else {
            out.append("n/a");
        }
        final long resetsInSeconds = window.optLong("resetsInSeconds", -1);
        if (resetsInSeconds >= 0) {
            out.append(", resets in ").append(formatDuration(resetsInSeconds));
        }
        final long windowMinutes = window.optLong("windowMinutes", -1);
        if (windowMinutes >= 0) {
            out.append(" (").append(windowMinutes).append(" min window)");
        }
        out.append('\n');
    }

    private static String formatDuration(final long seconds) {
        if (seconds < 60) {
            return seconds + "s";
        }
        final long minutes = seconds / 60;
        if (minutes < 60) {
            return minutes + " min";
        }
        final long hours = minutes / 60;
        return hours + "h " + (minutes % 60) + "min";
    }

    // ------------------------------------------------------------------
    // UI helpers
    // ------------------------------------------------------------------

    private void setStatus(final String text) {
        asyncExec(new Runnable() {
            @Override
            public void run() {
                statusLabel.setText(text);
                statusLabel.getParent().layout(true, true);
            }
        });
    }

    private void setRate(final String text) {
        asyncExec(new Runnable() {
            @Override
            public void run() {
                rateLabel.setText(text);
                rateLabel.getParent().layout(true, true);
            }
        });
    }

    private void setUsage(final String text) {
        asyncExec(new Runnable() {
            @Override
            public void run() {
                usageLabel.setText(text);
                usageLabel.getParent().layout(true, true);
            }
        });
    }

    private static String describeTokenUsage(final TokenUsage usage) {
        if (usage == null) {
            return "";
        }
        final StringBuilder out = new StringBuilder();
        if (usage.lifetimeTokens() != null) {
            out.append("Lifetime tokens: ").append(usage.lifetimeTokens()).append('\n');
        }
        if (usage.peakDailyTokens() != null) {
            out.append("Peak daily tokens: ").append(usage.peakDailyTokens()).append('\n');
        }
        if (usage.currentStreakDays() != null) {
            out.append("Current streak: ").append(usage.currentStreakDays()).append(" day(s)\n");
        }
        if (usage.longestStreakDays() != null) {
            out.append("Longest streak: ").append(usage.longestStreakDays()).append(" day(s)\n");
        }
        if (usage.longestRunningTurnSec() != null) {
            out.append("Longest turn: ").append(usage.longestRunningTurnSec()).append("s");
        }
        return out.toString().trim();
    }

    private void asyncExec(final Runnable runnable) {
        final Label target = statusLabel;
        if (target == null || target.isDisposed()) {
            return;
        }
        target.getDisplay().asyncExec(new Runnable() {
            @Override
            public void run() {
                if (!target.isDisposed()) {
                    runnable.run();
                }
            }
        });
    }
}

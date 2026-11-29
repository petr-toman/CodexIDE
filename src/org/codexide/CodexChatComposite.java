package org.codexide;

import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.audio.AudioTranscriptionPreferences;
import org.codexide.codex.event.ApprovalDecision;
import org.codexide.codex.model.ApprovalPolicy;
import org.codexide.codex.model.CodexThread;
import org.codexide.codex.model.CollaborationMode;
import org.codexide.codex.model.InputItem;
import org.codexide.codex.model.Model;
import org.codexide.codex.model.RateLimits;
import org.codexide.codex.model.ReasoningEffort;
import org.codexide.codex.model.SandboxPolicy;
import org.codexide.codex.model.Skill;
import org.codexide.codex.model.ThreadGoal;
import org.codexide.codex.model.ThreadItem;
import org.codexide.codex.model.ThreadStartParams;
import org.codexide.codex.model.ThreadStatus;
import org.codexide.codex.model.Turn;
import org.codexide.codex.model.TurnStartParams;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.jface.util.PropertyChangeEvent;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.ImageTransfer;
import org.eclipse.swt.events.DisposeEvent;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.events.KeyAdapter;
import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.events.MenuAdapter;
import org.eclipse.swt.events.MenuEvent;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.PaintListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.eclipse.swt.widgets.ToolTip;

/**
 * Embeddable SWT chat surface for one Codex conversation: the upper part shows the conversation
 * history as one {@link ChatBubble} per {@link ThreadItem} (user/agent messages as bubbles, tool
 * activity as discreet gray lines); the lower part is a multi-line input with a send button. Enter
 * sends, Shift+Enter inserts a newline.
 *
 * <p>
 * A message can also be queued instead of sent, with Ctrl+Enter or Ctrl+click on the send button.
 * Sending during a running turn <em>steers</em> that turn; queueing does the opposite: the message
 * waits in {@link MessageQueuePanel} (shown above the composer, reorderable and editable) and starts
 * a turn of its own once the previous one is over. Queued messages leave one at a time, and the
 * queue pauses itself whenever a turn fails or is interrupted, so nothing else is sent until the
 * user resumes it.
 *
 * <p>
 * The bar under the input field exposes, from left to right: a mode selector ("Ask" = read-only
 * sandbox, "Code" = workspace write, "Agent (Full Access)" = no sandbox, "Plan" = plan mode), an
 * approval-policy selector, a combined model + reasoning-effort selector (each model is a submenu
 * listing the efforts), the account quota percentage with a context-window fill ring whose tooltip
 * carries the conversation's token usage (both hidden until known), a paperclip attachment button
 * and the send button. The selectors are flat toolbar drop-downs (no border, panel background)
 * popping menus. The chosen sandbox and approval policy are applied to every turn the surface
 * starts. While plan mode is on, every turn the surface starts is forced into a read-only sandbox
 * with approvals disabled and the message is prefixed with an instruction asking for an
 * implementation plan instead of changes; when such a turn completes, an "Execute plan" bar offers
 * to leave plan mode and implement the plan. The upper area is a three-tab folder: the
 * conversation, a "Changes" tab showing the cumulative unified diff of the running turn, and a
 * "Plan" tab showing the agent's current plan as a table with per-step durations. There is no
 * built-in interrupt button: hosts surface {@link #interruptTurn()} themselves (the Eclipse view
 * puts it in its toolbar) and track the turn state through {@link TurnStateListener}.
 *
 * <p>
 * The composite is host-agnostic: {@link CodexChatWindow} embeds it in a standalone shell, the
 * Eclipse plugin embeds it in a view. Hosts that are not plain shells should install a
 * {@link #setFocusHandler focus handler} so {@link #focus()} can bring the surface to front, and
 * may install a {@link #setDiffViewer diff viewer} to render the running diff in a richer viewer
 * (e.g. an embedded Eclipse compare viewer) instead of the default plain-text view.
 *
 * <p>
 * A composite binds to a conversation either by resuming an existing thread ({@link #bindThread})
 * or by creating a fresh one ({@link #startNewThread()}), optionally sending a first message right
 * away.
 *
 * <p>
 * Several chat surfaces share one {@link CodexUiSession}; incoming notifications are filtered on
 * the {@code threadId} carried by their params. Threading: blocking client calls run on the session
 * executor; App Server notifications arrive on the transport reader thread and are marshalled to
 * the UI with {@link Display#asyncExec}. Agent message deltas are buffered and flushed in batches
 * so fast streams do not flood the event loop.
 */
public final class CodexChatComposite extends Composite implements ChatPeer {

    /**
     * Optional host-supplied provider of an "IDE context" text block (workspace, active file,
     * cursor, open tabs). When installed, its output is appended to every message typed in the
     * input field before it is sent to Codex. Called on the UI thread.
     */
    public interface ContextProvider {
        /** Context block to append to the outgoing message, or null for none. */
        String ideContext();
    }

    /**
     * Optional host-supplied viewer rendering the running turn's cumulative unified diff inside the
     * Changes tab (e.g. an embedded Eclipse compare viewer), replacing the default plain-text view.
     * Both methods are called on the UI thread.
     */
    public interface DiffViewer {
        /** Creates the viewer control inside {@code parent}; called once, at install time. */
        Control createControl(Composite parent);

        /** Shows {@code unifiedDiff}; null or empty means "no changes yet". */
        void setDiff(String unifiedDiff);
        default void showLargeDiff() { setDiff(null); }
    }

    /**
     * Optional host-supplied observer of the turn lifecycle, e.g. to animate the enclosing tab's
     * icon while the agent works and flag the tab once it is done. Called on the UI thread.
     * {@link #turnStarted()} may fire more than once for the same turn (local send then server
     * confirmation); hosts should treat it as idempotent.
     */
    public interface TurnStateListener {
        /** A turn is running: the agent is working. */
        void turnStarted();

        /** The running turn ended. @param error true when it ended in error (or failed to start) */
        void turnFinished(boolean error);
    }

    private static final Logger LOGGER = Logger.getLogger(CodexChatComposite.class.getName());

    /** Mode selector entries; indexes match the {@code MODE_*} constants. */
    private static final String[] MODE_LABELS = ChatModeHelp.LABELS;
    private static final int MODE_CHAT = 0;
    private static final int MODE_CODE = 1;
    private static final int MODE_FULL_ACCESS = 2;
    private static final int MODE_PLAN = ChatModeHelp.PLAN;

    /** Approval selector entries; same choices as the new-conversation dialog. */
    private static final ApprovalPolicy[] APPROVAL_VALUES = { ApprovalPolicy.ON_REQUEST, ApprovalPolicy.NEVER, };
    /** Full labels shown in the approval popup menu. */
    private static final String[] APPROVAL_LABELS = { "Ask for approval", "Auto-approve everything", };
    /**
     * Compact labels shown on the bottom-bar approval selector (the popup keeps the full labels).
     */
    private static final String[] APPROVAL_SHORT_LABELS = { "Ask", "Auto", };

    /** Quota reset instants in the tooltip, e.g. "January 1, 2026 at 5:05 AM". */
    private static final DateTimeFormatter RESET_FORMAT = DateTimeFormatter
            .ofPattern("MMMM d, uuuu 'at' h:mm a", Locale.ENGLISH);

    private static final String DEFAULT_MODEL_LABEL = "Use CLI configuration";
    private static final String DEFAULT_EFFORT_LABEL = "Use CLI effort";

    /** Pixels the input field and the bar under it need to stay usable once the queue shows up. */
    private static final int MIN_COMPOSER_HEIGHT = 120;

    /** Pixels of conversation kept visible when the composer pane is grown for the queue. */
    private static final int MIN_HISTORY_HEIGHT = 120;

    final CodexUiSession session;
    final ChatHistoryPanel history;
    private final Text input;
    private final Button sendButton;
    private Label connectionLabel;
    private Button reconnectButton;
    private final CodexConnectionAction connectionAction;
    private boolean reconnectRequested;
    private CodexUiSession.ConnectionListener connectionListener;
    private boolean threadReady = true;
    private boolean stopWhenTurnStarts;
    private int waitingRequests;
    private ThreadStatus latestThreadStatus;
    private String restoredIdeContext;
    private String nextEditorContext;
    private final List<SubmissionCard> submissions = new ArrayList<>();
    private final class SubmissionCard {
        final OutgoingSubmission submission;
        String itemId;
        boolean historyAttempted;
        final ChatBubble bubble;
        final SubmissionStatusPanel panel;
        private OutgoingSubmission.State displayedState;
        private boolean displayedReady;
        SubmissionCard(final OutgoingSubmission value, final ChatBubble bubble) {
            this.submission = value; this.bubble = bubble;
            panel = new SubmissionStatusPanel(history.getContent(), () -> checkSubmission(this), () -> restoreSubmission(this));
            panel.setQuietStyle(history.getInfoForeground(), history.getErrorForeground(), history.getSmallFont());
            history.addComposite(panel, false);
            refresh();
        }
        void refresh() {
            if (panel.isDisposed()) { return; }
            final OutgoingSubmission.State state = submission.state();
            final boolean ready = state == OutgoingSubmission.State.UNKNOWN && session.isConnected() && threadReady;
            if (state == displayedState && ready == displayedReady) { return; }
            displayedState = state;
            displayedReady = ready;
            panel.refresh(state, ready);
            history.reflowSoon(panel, false);
            notifyStateChanged();
        }
    }
    /** Paperclip icon next to the send button; attaches a local file to the next message. */
    private final ToolItem attachButton;
    /** Toolbar containing composer attachment and optional audio actions. */
    private final ToolBar attachBar;
    /** EXPERIMENTAL voice-mode toggle; enabled only when the server supports realtime. */
    private ToolItem micButton;
    /** Hold-to-record button; the completed transcript is inserted into {@link #input}. */
    private ToolItem pushToTalkButton;
    /** Keeps open conversations synchronized with the audio-transcription preference. */
    private IPropertyChangeListener audioTranscriptionPreferenceListener;
    /** Display filter installed while recording so releasing outside the toolbar still stops it. */
    private Listener pushToTalkMouseUpFilter;
    /** Voice-mode session driver (audio pipeline + thread/realtime/* calls). */
    final RealtimeSessionController realtimeController;
    /** Local capture + configured OpenAI/Whisper.cpp transcription pipeline. */
    final PushToTalkController pushToTalkController;
    /** UI-thread only: streaming voice transcript bubbles, one per speaker role. */
    private final Map<String, ChatBubble> realtimeTranscriptBubbles = new HashMap<String, ChatBubble>();
    private final Composite executePlanBar;
    private final Button executePlanButton;
    private final Label executePlanCountLabel;
    /** Messages queued with Ctrl+Enter, sent one at a time; hidden while the queue is empty. */
    private final MessageQueuePanel queuePanel;
    /** History on top, composer below; the queue panel shares the lower pane with the composer. */
    private final SashForm sash;
    /** "N%" quota usage of the Codex account; hidden while no rate limit is known. */
    private final Label quotaLabel;
    /** Balloon shown on a left click on {@link #quotaLabel}; created on first use. */
    private ToolTip quotaPopup;
    /** Body of the quota balloon, kept in sync with the label tooltip. */
    private String quotaDetails;
    /** Amber foreground used by {@link #quotaLabel} while the quota sits in [90%, 100%[. */
    private final Color quotaWarnColor;
    /** Gray ring with a blue arc showing how full the model context window is. */
    private final Canvas contextIndicator;
    private final Color contextArcColor;
    private final Color contextRingColor;
    /** Flat drop-down selectors (mode, approvals, model + effort, goal); each pops a menu. */
    private final ToolItem modeItem;
    private final ToolItem approvalItem;
    private final ToolItem modelItem;
    private final ToolItem goalItem;
    private ToolItem outputItem;
    private Runnable stateChangeListener;
    private final IPropertyChangeListener outputPreferenceListener = this::outputPreferencesChanged;

    private void outputPreferencesChanged(final PropertyChangeEvent event) {
        if (ConversationPreferences.SHOW_OUTPUT.equals(event.getProperty())) {
            asyncExec(() -> {
                history.setCommandOutputVisible(CodexPlugin.getDefault().getPreferenceStore()
                        .getBoolean(ConversationPreferences.SHOW_OUTPUT));
                if (outputItem != null && !outputItem.isDisposed()) {
                    outputItem.setSelection(history.isCommandOutputVisible());
                }
            });
        }
    }

    private final Label goalBanner;
    private final Label attachmentsLabel;
    final PlanPanel planPanel;
    private final CTabItem planTab;
    private final CTabFolder topTabs;
    private final CTabItem changesTab;
    /** Plain-text fallback of the Changes tab; disposed once a {@link DiffViewer} is installed. */
    private final StyledText diffText;
    private final Font diffFont;

    private UiListener uiListener;
    private org.codexide.codex.CodexHarnessClient listenerClient;
    /** Session-wide rate-limit broadcasts keep the quota label of every open surface in sync. */
    private final CodexUiSession.RateLimitsListener rateLimitsListener = new CodexUiSession.RateLimitsListener() {
        @Override
        public void rateLimitsUpdated(final RateLimits rateLimits) {
            asyncExec(new Runnable() {
                @Override
                public void run() {
                    updateQuota(rateLimits);
                }
            });
        }
    };
    /** Session-wide skills-change broadcasts refresh the skill selector of every open surface. */
    private final CodexUiSession.SkillsListener skillsListener = new CodexUiSession.SkillsListener() {
        @Override
        public void skillsChanged() {
            asyncExec(new Runnable() {
                @Override
                public void run() {
                    reloadSkills();
                }
            });
        }
    };
    private boolean listenerAttached;
    private Runnable focusHandler;
    private ContextProvider contextProvider;
    private DiffViewer diffViewer;
    TurnStateListener turnStateListener;

    /** UI-thread only: snapshot of the session {@link ModelCatalog}, shown in the model menu. */
    private final List<Model> models = new ArrayList<Model>();
    /** Repopulates the model menu whenever the session model catalog publishes a snapshot. */
    private final ModelCatalog.Listener modelCatalogListener = new ModelCatalog.Listener() {
        @Override
        public void modelsLoaded(final List<Model> loaded) {
            asyncExec(new Runnable() {
                @Override
                public void run() {
                    populateModels(loaded);
                }
            });
        }
    };
    /** UI-thread only: explicit choices; null means resolve from effective CLI configuration. */
    private String selectedModelId;
    private ReasoningEffort selectedEffort;
    /** Latest resolved settings for display; never persisted as an explicit choice. */
    private CliModelSettings resolvedModelSettings;
    private int modelSettingsGeneration;
    private boolean modelSettingsFailed;
    private Label modeHint;
    private boolean skillsLoaded;
    private boolean appsLoaded;

    /** UI-thread only: cached skills as {name, path} pairs from skills/list. */
    private final List<String[]> cachedSkills = new ArrayList<String[]>();
    /** UI-thread only: cached apps as {id, name} pairs from app/list. */
    private final List<String[]> cachedApps = new ArrayList<String[]>();
    /** Root directory of the @-mention fuzzy file search (the thread's cwd), or null. */
    private volatile String fileSearchRoot;
    /** UI-thread only: index of the '@' of the mention token being completed, or -1. */
    private int mentionTokenStart = -1;
    /** UI-thread only: bumps on every input change; stale search results are dropped. */
    private int mentionSearchGeneration;
    private final FileMentionPopup mentionPopup;
    /** UI-thread only: index of the entry selected in the mode selector. */
    private int modeIndex = MODE_CODE;
    /** UI-thread only: index of the last non-plan entry chosen in the mode selector. */
    private int lastNonPlanMode = MODE_CODE;
    /** Approval policy selected in the bottom bar (read from the approval-handler thread). */
    private volatile ApprovalPolicy selectedApproval = ApprovalPolicy.ON_REQUEST;
    /** UI-thread only: local attachment paths. The existing wire/persistence names stay unchanged. */
    private final List<String> attachedImages = new ArrayList<String>();
    /** UI-thread only: one user submission waiting for {@code thread/start}. */
    private volatile boolean currentTurnAutoApprove;
    private String startupPendingMessage;
    private QueuedMessage.Permissions startupPendingPermissions;
    private String startupPendingIdeContext;
    private final List<String> startupPendingImages = new ArrayList<String>();
    /** UI-thread only: the new-thread RPC is pending or can be retried after a failure. */
    private boolean threadStarting;
    private boolean threadStartFailed;
    private boolean retryShouldSendDraft;
    private ThreadStartParams retryStartParams;
    private String retryInitialMessage;
    private boolean retryPlanMode;
    private Consumer<String> retryOnThreadStarted;
    /**
     * UI-thread only: JSON schema constraining the next started turn's final reply, then cleared.
     */
    private JSONObject nextTurnOutputSchema;
    /** True while an automated analysis turn streams a JSON verdict meant for machine use. */
    private volatile boolean currentTurnHasStructuredVerdict;
    /** UI-thread only: latest cumulative unified diff of the running turn. */
    private String currentDiff;
    /**
     * UI-thread only: whether the server sent {@code turn/diff/updated} for the running turn. The
     * server aggregate is authoritative; without it the Changes tab falls back to concatenating the
     * per-file diffs of completed {@code fileChange} items ({@link #recordFileChangeDiff}) : codex
     * does not emit the turn diff when the model applies patches through the scripted
     * {@code tools.apply_patch} path.
     */
    private boolean serverTurnDiffReceived;
    /** UI-thread only: fileChange item id -> its unified diff, in completion order (fallback). */
    private final Map<String, String> fileChangeDiffsByItemId = new LinkedHashMap<String, String>();
    /**
     * Cumulative diff updates stream repeatedly; the Changes tab renders at most every this many
     * ms.
     */
    private static final int DIFF_RENDER_THROTTLE_MS = 300;
    private static final int MAX_DIFF_PREVIEW_CHARS = 256 * 1024;
    private boolean diffTruncated;
    private boolean fallbackDiffTruncated;
    /** UI-thread only: a coalesced Changes-tab render is scheduled and not yet executed. */
    private boolean diffRenderScheduled;
    /** UI-thread only: tokens sitting in the context window / window size (-1 = unknown). */
    private long contextUsed = -1;
    private long contextLimit = -1;

    /** UI-thread only: ThreadItem id -> bubble. */
    private final LinkedHashMap<String, ThreadItem> receivedUserItems = new LinkedHashMap<>();
    private String previousUserItem;
    private static final int TRANSCRIPT_WINDOW = 160;
    private static final int INITIAL_TRANSCRIPT_WINDOW = 48;
    private final Map<String, ChatBubble> bubblesById = new LinkedHashMap<>();
    private final Set<String> completedItems = new HashSet<>();
    private final Set<String> archivedItemIds = new HashSet<>();
    private final List<String> olderTranscript = new ArrayList<>();
    private final java.util.Deque<ChatBubble> runtimeInfoBubbles = new java.util.ArrayDeque<>();
    private String olderHistoryCursor;
    private boolean loadingEarlier;
    private int olderHistoryRequest;
    private String olderHistoryStatus;
    /** UI-thread only: local user bubble awaiting its server-side item id. */
    private ChatBubble pendingUserBubble;
    /** UI-thread only: temporary first-message preview shown while thread/start is pending. */
    private ChatBubble startupPreviewBubble;
    /** UI-thread only: item ids known to be reasoning items (route deltas to INFO bubble). */
    private final Set<String> reasoningItemIds = new HashSet<String>();
    /**
     * UI-thread only: item ids known to be commandExecution items (route output deltas to INFO
     * bubble).
     */
    private final Set<String> commandOutputItemIds = new HashSet<String>();
    /** UI-thread only: item ids known to be plan items (route plan deltas to INFO bubble). */
    private final Set<String> planItemIds = new HashSet<String>();
    /** UI-thread only: hook run id -> bubble, for updating status on hook/completed. */
    final Map<String, ChatBubble> hookBubblesById = new HashMap<String, ChatBubble>();

    volatile String threadId;
    volatile String currentTurnId;
    /**
     * Written on the UI thread; volatile so {@link #isTurnInProgress()} can be polled off-thread.
     */
    private volatile boolean turnInProgress;
    /** UI-thread only: next turns run read-only and ask for a plan instead of changes. */
    private boolean planMode;
    /** Whether the last started turn was a plan-mode turn (read on the reader thread). */
    volatile boolean currentTurnIsPlan;

    /** Guards {@link #pendingDeltas} and {@link #flushScheduled}. */
    private final Object deltaLock = new Object();
    private final Map<String, StringBuilder> pendingDeltas = new LinkedHashMap<String, StringBuilder>();
    private boolean flushScheduled;
    private int pendingDeltaChars;

    public CodexChatComposite(final Composite parent, final CodexUiSession session) {
        this(parent, session, false);
    }

    /** Eclipse hosts connection controls in its view toolbar; standalone shells retain the fallback. */
    CodexChatComposite(final Composite parent, final CodexUiSession session, final boolean externalConnectionToolbar) {
        super(parent, SWT.NONE);
        this.session = session;
        connectionAction = new CodexConnectionAction(this::reconnectConnection);
        this.realtimeController = new RealtimeSessionController(session, this);
        this.pushToTalkController = new PushToTalkController(this);
        setLayout(new GridLayout(1, false));

        sash = new SashForm(this, SWT.VERTICAL);
        sash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        topTabs = new CTabFolder(sash, SWT.NONE);
        topTabs.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);

        // Goal banner (hidden until a goal is set).
        goalBanner = new Label(this, SWT.WRAP);
        final GridData goalBannerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        goalBannerData.exclude = true;
        goalBanner.setLayoutData(goalBannerData);
        goalBanner.setVisible(false);
        goalBanner.setForeground(getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));

        final CTabItem conversationTab = new CTabItem(topTabs, SWT.NONE);
        conversationTab.setText("Conversation");

        // Map the six bubble colors onto SWT system colors so they follow the active Eclipse theme
        // (light or dark). In a light theme: list colors give white background / black text, and
        // the widget background gives the light-gray user bubble.
        final Display display = getDisplay();
        history = new ChatHistoryPanel(topTabs, display.getSystemColor(SWT.COLOR_LIST_BACKGROUND), display.getSystemColor(SWT.COLOR_LIST_FOREGROUND),
                display.getSystemColor(SWT.COLOR_WIDGET_BACKGROUND), display.getSystemColor(SWT.COLOR_WIDGET_FOREGROUND), display.getSystemColor(SWT.COLOR_LIST_BACKGROUND),
                display.getSystemColor(SWT.COLOR_LIST_FOREGROUND));
        conversationTab.setControl(history);

        changesTab = new CTabItem(topTabs, SWT.NONE);
        changesTab.setText("Changes");
        diffText = new StyledText(topTabs, SWT.MULTI | SWT.READ_ONLY | SWT.H_SCROLL | SWT.V_SCROLL | SWT.BORDER);
        diffText.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        diffFont = monospaceFont(display, getFont());
        diffText.setFont(diffFont);
        changesTab.setControl(diffText);

        planTab = new CTabItem(topTabs, SWT.NONE);
        planTab.setText("Plan");
        planPanel = new PlanPanel(topTabs);
        planTab.setControl(planPanel);

        topTabs.setSelection(conversationTab);
        topTabs.addListener(SWT.Selection, event -> {
            if (topTabs.getSelection() == changesTab) { renderDiff(); }
        });

        final Composite inputArea = new Composite(sash, SWT.NONE);
        inputArea.setLayout(new GridLayout(1, false));

        if (!externalConnectionToolbar) {
            final Composite connectionBar = new Composite(inputArea, SWT.NONE);
            connectionBar.setLayout(new GridLayout(2, false));
            connectionBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            connectionLabel = new Label(connectionBar, SWT.NONE);
            connectionLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            reconnectButton = new Button(connectionBar, SWT.PUSH);
            reconnectButton.setText("Reconnect");
            reconnectButton.addListener(SWT.Selection, event -> reconnectConnection());
        }
        attachmentsLabel = new Label(inputArea, SWT.NONE);
        final GridData attachData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        attachData.exclude = true;
        attachmentsLabel.setLayoutData(attachData);
        attachmentsLabel.setVisible(false);

        // "Execute plan" bar, hidden until a plan-mode turn completes: the run button on the left,
        // the plan step counter next to it.
        executePlanBar = new Composite(inputArea, SWT.NONE);
        final GridLayout executePlanLayout = new GridLayout(2, false);
        executePlanLayout.marginWidth = 0;
        executePlanLayout.marginHeight = 0;
        executePlanBar.setLayout(executePlanLayout);
        final GridData executePlanData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        executePlanData.exclude = true;
        executePlanBar.setLayoutData(executePlanData);
        executePlanBar.setVisible(false);

        executePlanButton = new Button(executePlanBar, SWT.PUSH);
        executePlanButton.setText("Execute plan");
        executePlanButton.setToolTipText("Leaves plan mode and asks the agent to implement the plan above");
        // Shared cached icon, owned by the plugin: not disposed with this composite.
        executePlanButton.setImage(PlanStepIcons.run(getDisplay()));
        executePlanButton.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        executePlanButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                executePlan();
            }
        });

        executePlanCountLabel = new Label(executePlanBar, SWT.NONE);
        executePlanCountLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, true, false));

        // Queued messages (Ctrl+Enter), listed right above the composer; the panel hides itself
        // while the queue is empty.
        queuePanel = new MessageQueuePanel(inputArea, new MessageQueuePanel.Listener() {
            @Override
            public void queueChanged() {
                sendQueuedIfReady();
                ensureComposerRoom();
            }
        });

        modeHint = new Label(inputArea, SWT.WRAP);
        modeHint.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        modeHint.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        modeHint.setForeground(history.getInfoForeground());

        input = new Text(inputArea, SWT.MULTI | SWT.WRAP | SWT.V_SCROLL | SWT.BORDER);
        input.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        input.setEnabled(false);
        input.setMessage("Ask Codex…  Enter to send · Shift+Enter for a new line");
        mentionPopup = new FileMentionPopup(input, new FileMentionPopup.Listener() {
            @Override
            public void fileChosen(final org.codexide.codex.model.FileMatch match) {
                acceptFileMention(match);
            }
        });
        input.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(final KeyEvent event) {
                if (mentionPopup.isVisible()) {
                    if (event.keyCode == SWT.ARROW_DOWN) {
                        mentionPopup.moveSelection(1);
                        event.doit = false;
                        return;
                    }
                    if (event.keyCode == SWT.ARROW_UP) {
                        mentionPopup.moveSelection(-1);
                        event.doit = false;
                        return;
                    }
                    if (event.keyCode == SWT.CR || event.keyCode == SWT.KEYPAD_CR || event.keyCode == SWT.TAB) {
                        acceptFileMention(mentionPopup.selectedMatch());
                        event.doit = false;
                        return;
                    }
                    if (event.keyCode == SWT.ESC) {
                        cancelFileMention();
                        event.doit = false;
                        return;
                    }
                }
                if ((event.keyCode == SWT.CR || event.keyCode == SWT.KEYPAD_CR) && (event.stateMask & SWT.MOD1) != 0) {
                    // Ctrl+Enter queues instead of sending: the message waits for the running turn
                    // (and everything already queued) to finish, then starts a turn of its own.
                    event.doit = false;
                    queueFromInput();
                } else if ((event.keyCode == SWT.CR || event.keyCode == SWT.KEYPAD_CR) && (event.stateMask & SWT.SHIFT) == 0) {
                    event.doit = false;
                    sendFromInput();
                } else if (event.keyCode == 'v' && (event.stateMask & SWT.MOD1) != 0) {
                    if (pasteImageFromClipboard()) {
                        event.doit = false;
                    }
                }
            }
        });
        input.addModifyListener(new org.eclipse.swt.events.ModifyListener() {
            @Override
            public void modifyText(final org.eclipse.swt.events.ModifyEvent event) {
                updateFileMentionPopup();
                notifyStateChanged();
            }
        });
        input.addFocusListener(new org.eclipse.swt.events.FocusAdapter() {
            @Override
            public void focusLost(final org.eclipse.swt.events.FocusEvent event) {
                // Deferred: a click on the popup moves the focus there first.
                getDisplay().asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        if (!isDisposed()) {
                            mentionPopup.hideUnlessFocused();
                        }
                    }
                });
            }
        });
        installInputContextMenu();

        // Bottom bar: mode | approvals | model + effort | goal | quota | context ring | attach |
        // send. The selectors are flat drop-down toolbar items (no border, panel background)
        // popping
        // menus, rather than native combos. The selector toolbar grabs the horizontal slack so the
        // quota, context ring and buttons stay pinned to the right edge.
        final Composite bottomBar = new Composite(inputArea, SWT.NONE);
        bottomBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        final GridLayout bottomLayout = new GridLayout(5, false);
        bottomLayout.marginWidth = 0;
        bottomLayout.marginHeight = 0;
        bottomBar.setLayout(bottomLayout);

        final ToolBar selectorBar = new ToolBar(bottomBar, SWT.FLAT);
        selectorBar.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, true, false));

        modeItem = new ToolItem(selectorBar, SWT.DROP_DOWN);
        modeItem.setToolTipText(ChatModeHelp.DESCRIPTIONS[MODE_CODE]);
        modeItem.setText(MODE_LABELS[MODE_CODE]);
        modeItem.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                showModeMenu();
            }
        });

        approvalItem = new ToolItem(selectorBar, SWT.DROP_DOWN);
        approvalItem.setToolTipText("When Codex asks for approval before commands and file changes");
        approvalItem.setText(APPROVAL_SHORT_LABELS[0]);
        approvalItem.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                showApprovalMenu();
            }
        });

        modelItem = new ToolItem(selectorBar, SWT.DROP_DOWN);
        modelItem.setToolTipText("Model and reasoning effort used for new messages");
        modelItem.setText(DEFAULT_MODEL_LABEL);
        modelItem.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                showModelMenu();
            }
        });

        goalItem = new ToolItem(selectorBar, SWT.DROP_DOWN);
        goalItem.setToolTipText("Set a thread goal and token budget");
        goalItem.setText("Goal");
        goalItem.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                showGoalMenu();
            }
        });

        contextArcColor = new Color(getDisplay(), 74, 126, 187);
        contextRingColor = new Color(getDisplay(), 160, 160, 160);

        quotaWarnColor = new Color(getDisplay(), 224, 128, 0);

        quotaLabel = new Label(bottomBar, SWT.NONE);
        final GridData quotaData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        quotaData.exclude = true;
        quotaLabel.setLayoutData(quotaData);
        quotaLabel.setVisible(false);
        quotaLabel.setCursor(getDisplay().getSystemCursor(SWT.CURSOR_HAND));
        quotaLabel.addMouseListener(new org.eclipse.swt.events.MouseAdapter() {
            @Override
            public void mouseDown(final org.eclipse.swt.events.MouseEvent event) {
                if (event.button == 1) {
                    showQuotaPopup();
                }
            }
        });

        contextIndicator = new Canvas(bottomBar, SWT.DOUBLE_BUFFERED);
        final GridData contextData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        contextData.widthHint = 16;
        contextData.heightHint = 16;
        contextData.exclude = true;
        contextIndicator.setLayoutData(contextData);
        contextIndicator.setVisible(false);
        contextIndicator.addPaintListener(new PaintListener() {
            @Override
            public void paintControl(final PaintEvent event) {
                paintContextIndicator(event);
            }
        });

        attachBar = new ToolBar(bottomBar, SWT.FLAT);
        attachButton = new ToolItem(attachBar, SWT.PUSH);
        final Image attachmentIcon = ConversationTabIcons.paperclipDescriptor().createImage(getDisplay());
        attachButton.setImage(attachmentIcon);
        attachBar.addDisposeListener(event -> attachmentIcon.dispose());
        attachButton.setToolTipText("Attach local files (or paste an image with Ctrl+V)");
        attachButton.setEnabled(false);
        attachButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                chooseImage();
            }
        });

        attachBar.addListener(SWT.MouseDown, new Listener() {
            @Override
            public void handleEvent(final Event event) {
                if (event.button == 1 && pushToTalkButton != null && !pushToTalkButton.isDisposed() && attachBar.getItem(new Point(event.x, event.y)) == pushToTalkButton) {
                    beginPushToTalk();
                }
            }
        });

        sendButton = new Button(bottomBar, SWT.PUSH);
        sendButton.setText("Send");
        sendButton.setToolTipText("Enter : send now\nCtrl+Enter / Ctrl+click : add to queue");
        sendButton.setEnabled(false);
        sendButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                if ((event.stateMask & SWT.MOD1) != 0) {
                    queueFromInput();
                } else {
                    sendFromInput();
                }
            }
        });

        outputItem = new ToolItem(selectorBar, SWT.CHECK);
        outputItem.setText("Logs");
        outputItem.setToolTipText("Show or hide command output (saved for this workspace)");
        outputItem.setSelection(CodexPlugin.getDefault().getPreferenceStore().getBoolean(ConversationPreferences.SHOW_OUTPUT));
        history.setCommandOutputVisible(outputItem.getSelection());
        outputItem.addListener(SWT.Selection, event -> {
            CodexPlugin.getDefault().getPreferenceStore().setValue(ConversationPreferences.SHOW_OUTPUT, outputItem.getSelection());
            CodexPlugin.flushPreferences();
        });
        CodexPlugin.getDefault().getPreferenceStore().addPropertyChangeListener(outputPreferenceListener);
        restoreLastChoices();

        installAudioTranscriptionPreferenceListener();
        refreshPushToTalkAvailability();

        sash.setWeights(new int[] { 70, 30 });

        connectionListener = state -> asyncExec(() -> {
            if (state != CodexUiSession.ConnectionState.CONNECTED && loadingEarlier) {
                olderHistoryRequest++;
                loadingEarlier = false;
                olderHistoryStatus = "Connection interrupted. Reconnect and try again.";
                updateOlderTranscriptLink();
            }
            updateConnectionUi();
        });
        session.addConnectionListener(connectionListener);

        addDisposeListener(new DisposeListener() {
            @Override
            public void widgetDisposed(final DisposeEvent event) {
                CodexPlugin.getDefault().getPreferenceStore().removePropertyChangeListener(outputPreferenceListener);
                removeAudioTranscriptionPreferenceListener();
                removePushToTalkMouseUpFilter();
                pushToTalkController.disposeQuietly();
                realtimeController.disposeQuietly();
                session.removeConnectionListener(connectionListener);
                detach();
                mentionPopup.dispose();
                if (diffFont != null && !diffFont.isDisposed()) {
                    diffFont.dispose();
                }
                if (contextArcColor != null && !contextArcColor.isDisposed()) {
                    contextArcColor.dispose();
                }
                if (contextRingColor != null && !contextRingColor.isDisposed()) {
                    contextRingColor.dispose();
                }
                if (quotaWarnColor != null && !quotaWarnColor.isDisposed()) {
                    quotaWarnColor.dispose();
                }
                if (quotaPopup != null && !quotaPopup.isDisposed()) {
                    quotaPopup.dispose();
                }
            }
        });

        attachmentsLabel.addMouseListener(new org.eclipse.swt.events.MouseAdapter() {
            @Override
            public void mouseDoubleClick(final org.eclipse.swt.events.MouseEvent event) {
                attachedImages.clear();
                refreshAttachments();
            }
        });
    }

    /** A monospace font derived from {@code base}; the caller disposes it. */
    private static Font monospaceFont(final Display display, final Font base) {
        final FontData[] baseData = base.getFontData();
        final FontData[] data = new FontData[baseData.length];
        for (int i = 0; i < baseData.length; i++) {
            data[i] = new FontData("cocoa".equals(SWT.getPlatform()) ? "Menlo" : "win32".equals(SWT.getPlatform()) ? "Consolas" : "Monospace", baseData[i].getHeight(), SWT.NORMAL);
        }
        return new Font(display, data);
    }

    // ------------------------------------------------------------------
    // Binding to a conversation
    // ------------------------------------------------------------------

    void prepareStoredThread(final CodexThread thread) {
        threadId = thread.id();
        fileSearchRoot = thread.cwd();
        threadReady = false;
        setComposerAvailableOnUi(false);
        history.showLoadingStatus("Loading conversation…");
    }

    void showStoredHistory(final List<ThreadItem> items, final String cursor) {
        history.showLoadingStatus("Conversation history is available. Connecting to Codex…");
        renderHistory(items);
        setOlderHistoryCursor(cursor);
    }

    /**
     * Binds this surface to an already-resumed thread and renders its past items. UI thread only;
     * call once the session is connected.
     */
    public void bindThread(final CodexThread thread, final List<ThreadItem> historyItems) {
        bindThread(thread, historyItems, true);
    }

    void bindThread(final CodexThread thread, final List<ThreadItem> historyItems, final boolean focusComposer) {
        if (thread == null || thread.id() == null) {
            return;
        }
        threadId = thread.id();
        threadReady = true;
        latestThreadStatus = thread.status();
        fileSearchRoot = thread.cwd();
        renderHistory(historyItems);
        attach();
        session.registerChat(threadId, this);
        if (focusComposer) { setReadyOnUi(); }
        else { setComposerAvailableOnUi(true); updatePushToTalkButton(pushToTalkController.state()); }
        loadModels();
        loadSkills();
        loadApps();

        loadGoal();
        updateConnectionUi();
        notifyStateChanged();
    }

    /** Starts a fresh thread with default parameters. UI thread only, session connected. */
    public void startNewThread() {
        startNewThread(null, null, null);
    }

    /** Makes the composer usable while the shared App Server connection is still being prepared. */
    public void prepareNewThread() {
        threadStarting = true;
        threadStartFailed = false;
        setComposerAvailableOnUi(true);
        input.setFocus();
        ConversationViews.logStage("prepareNewThread: input enabled");
    }

    /** Places editable text in the composer without sending it. UI thread only. */
    void setDraft(final String draft) {
        if (draft == null || input.isDisposed()) {
            return;
        }
        input.setText(draft);
        input.setSelection(draft.length());
        input.setFocus();
    }

    /** Shows the action immediately while its new thread is still being created. UI thread only. */
    void showStartupPreview(final String message) {
        if (message == null || message.trim().isEmpty() || history.isDisposed()) {
            return;
        }
        startupPreviewBubble = history.addBubble(ChatBubble.Kind.USER, message, true);
    }

    /** Removes the temporary action bubble immediately before the real user bubble is added. */
    private void removeStartupPreview() {
        if (startupPreviewBubble == null) {
            return;
        }
        if (!startupPreviewBubble.isDisposed()) {
            startupPreviewBubble.dispose();
        }
        startupPreviewBubble = null;
    }

    /**
     * Starts a fresh thread and enables input. UI thread only; call once the session is connected.
     *
     * @param params optional thread parameters (cwd, sandbox, model...)
     * @param initialMessage optional first message sent as soon as the thread exists
     * @param onThreadStarted optional callback invoked on the session executor with the new thread
     *        id, before the initial message is sent (e.g. to attach a listener)
     */
    public void startNewThread(final ThreadStartParams params, final String initialMessage, final Consumer<String> onThreadStarted) {
        startNewThread(params, initialMessage, false, onThreadStarted);
    }

    /**
     * Like {@link #startNewThread(ThreadStartParams, String, Consumer)} but starts the surface in
     * plan mode when {@code planMode} is set, so the initial message runs as a read-only plan-mode
     * turn (the agent proposes a plan instead of acting).
     */
    public void startNewThread(final ThreadStartParams params, final String initialMessage, final boolean planMode, final Consumer<String> onThreadStarted) {
        attach();
        threadStarting = true;
        threadStartFailed = false;
        retryStartParams = params;
        retryInitialMessage = initialMessage;
        retryPlanMode = planMode;
        retryOnThreadStarted = onThreadStarted;
        setComposerAvailableOnUi(true);
        if (startupPendingMessage != null) {
            sendButton.setEnabled(false);
        }
        if (params != null) {
            syncSelectorsWithThread(params);
            fileSearchRoot = params.cwd();
        }
        if (planMode) {
            setMode(MODE_PLAN);
        }
        final String startCwd = params == null ? null : params.cwd();
        final String startSandbox = params == null ? null : params.sandbox();
        final boolean desktopBrowserTools = CodexPlugin.getDefault().getPreferenceStore().getBoolean(CodexPlugin.PREF_ENABLE_DESKTOP_BROWSER_TOOLS);
        ConversationViews.logStage("startNewThread queued on session executor" + " cwd=" + safeDiagnosticValue(startCwd) + " sandbox=" + safeDiagnosticValue(startSandbox));
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    ConversationViews.logStage("executor task started (queue wait over)");
                    final long rpcStartNanos = System.nanoTime();
                    final CodexThread thread = session.client().threads().start(params == null ? new ThreadStartParams() : params);
                    final long rpcMillis = (System.nanoTime() - rpcStartNanos) / 1000000L;
                    ConversationViews.logStage("thread/start returned rpc=" + rpcMillis + " ms");
                    ConversationViews.recordThreadStartSample(startCwd, startSandbox, desktopBrowserTools, rpcMillis);
                    threadId = thread.id();
                    if (thread.cwd() != null) {
                        fileSearchRoot = thread.cwd();
                    }
                    session.registerChat(threadId, CodexChatComposite.this);
                    if (onThreadStarted != null) {
                        onThreadStarted.accept(threadId);
                    }
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            threadStarting = false;
                            threadStartFailed = false;
                            notifyStateChanged();
                            setReadyOnUi();
                            loadModels();
                            loadSkills();
                            loadApps();

                            if (initialMessage != null && !initialMessage.trim().isEmpty()) {
                                sendText(initialMessage.trim(), null, new ArrayList<String>());
                            } else {
                                sendStartupPendingIfReady();
                            }
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.SEVERE, "Unable to create the conversation", ex);
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            handleThreadStartFailure(ex);
                        }
                    });
                }
            }
        });
    }

    private static String safeDiagnosticValue(final String value) {
        return value == null || value.isEmpty() ? "<default>" : value;
    }

    /** Id of the bound thread, or null while none is bound yet. */
    public String threadId() {
        return threadId;
    }

    /**
     * UI thread only: reflects the sandbox and approval policy of a freshly started thread in the
     * bottom-bar selectors, so the turns this surface starts keep the policies chosen at creation.
     */
    private void syncSelectorsWithThread(final ThreadStartParams params) {
        final SandboxPolicy sandbox = params.sandboxPolicy() != null ? params.sandboxPolicy() : presetSandboxPolicy(params.sandbox());
        if (sandbox != null) {
            final int mode;
            if (SandboxPolicy.READ_ONLY.equals(sandbox.type())) {
                mode = MODE_CHAT;
            } else if (SandboxPolicy.DANGER_FULL_ACCESS.equals(sandbox.type())) {
                mode = MODE_FULL_ACCESS;
            } else {
                mode = MODE_CODE;
            }
            setMode(mode);
        }
        final ApprovalPolicy approval = params.approvalPolicy();
        if (approval != null) {
            for (int i = 0; i < APPROVAL_VALUES.length; i++) {
                if (APPROVAL_VALUES[i] == approval) {
                    setApproval(i);
                    break;
                }
            }
        }
        // A model (and optional effort) chosen at creation time (e.g. a custom prompt override)
        // stays an explicit choice rather than being replaced by the catalog recommendation.
        // The effort seed rides every turn/start of this surface.
        final String model = params.model();
        final ReasoningEffort effort = params.reasoningEffort();
        if (model != null) {
            selectedModelId = model;
            applyModelSelection(model, selectorModelLabel(), effort);
        } else if (effort != null) {
            applyModelSelection(selectedModelId, selectorModelLabel(), effort);
        }
    }

    /** Sandbox policy object matching a {@code ThreadStartParams.SANDBOX_*} preset, or null. */
    private static SandboxPolicy presetSandboxPolicy(final String preset) {
        if (ThreadStartParams.SANDBOX_WORKSPACE_WRITE.equals(preset)) {
            return SandboxPolicy.workspaceWrite();
        }
        if (ThreadStartParams.SANDBOX_DANGER_FULL_ACCESS.equals(preset)) {
            return SandboxPolicy.dangerFullAccess();
        }
        if (ThreadStartParams.SANDBOX_READ_ONLY.equals(preset)) {
            return SandboxPolicy.readOnly();
        }
        return null;
    }

    /** UI thread only: sandbox policy matching the selected mode ("Plan" maps to read-only). */
    private static SandboxPolicy sandboxForMode(final int mode) {
        switch (mode) {
        case MODE_CHAT:
        case MODE_PLAN:
            return SandboxPolicy.readOnly();
        case MODE_FULL_ACCESS:
            return SandboxPolicy.dangerFullAccess();
        default:
            return SandboxPolicy.workspaceWrite();
        }
    }

    /**
     * Installs the host-specific "bring to front" behaviour used by {@link #focus()} (e.g. activate
     * the enclosing Eclipse view). Runs on the UI thread. Without a handler the enclosing shell is
     * forced active.
     */
    public void setFocusHandler(final Runnable handler) {
        this.focusHandler = handler;
    }

    /**
     * Installs the provider of the IDE context block appended to messages typed in the input field.
     * Null (the default) disables the enrichment.
     */
    public void setContextProvider(final ContextProvider provider) {
        this.contextProvider = provider;
    }

    /**
     * Installs a host-supplied viewer that takes over the Changes tab (e.g. an embedded Eclipse
     * compare viewer), replacing the default plain-text diff view. The viewer receives every
     * subsequent diff update; the current diff, if any, is pushed right away. UI thread only, at
     * most once.
     */
    public void setDiffViewer(final DiffViewer viewer) {
        if (viewer == null || diffViewer != null) {
            return;
        }
        diffViewer = viewer;
        changesTab.setControl(viewer.createControl(topTabs));
        diffText.dispose();
        if (topTabs.getSelection() == changesTab) { renderDiff(); }
    }

    /**
     * Installs the observer of the turn lifecycle (agent working / done). Null (the default)
     * disables the notifications.
     */
    public void setTurnStateListener(final TurnStateListener listener) {
        this.turnStateListener = listener;
    }

    /**
     * Constrains the final reply of the <em>next</em> turn this surface starts to the given JSON
     * schema ({@code TurnStartParams.outputSchema}), then reverts to free-form replies. Used by
     * automated flows (e.g. the code-analysis markers) that parse the reply. UI thread only.
     */
    public void setNextTurnOutputSchema(final JSONObject schema) {
        this.nextTurnOutputSchema = schema;
    }

    /** Reader-thread safe: structured verdict deltas must not expose raw JSON in the chat. */
    boolean hidesAgentMessageDeltas() {
        return currentTurnHasStructuredVerdict;
    }

    // ------------------------------------------------------------------
    // ChatPeer
    // ------------------------------------------------------------------

    /** True when the approval selector is on "Auto-approve everything". */
    @Override
    public boolean isAutoApprove() {
        return turnInProgress && currentTurnAutoApprove;
    }

    @Override
    public boolean isAutoApprove(final String turnId) {
        return turnId != null && turnId.equals(currentTurnId) && isAutoApprove();
    }

    private QueuedMessage.Permissions selectedPermissions() {
        return new QueuedMessage.Permissions(modeIndex, selectedApproval);
    }

    /** Whether a turn is currently running. Callable from any thread. */
    @Override
    public boolean isTurnInProgress() {
        return turnInProgress;
    }

    /**
     * Re-binds to the freshly spawned app-server after a session restart: re-attaches the event
     * listener to the new client and resumes the thread so future turns stream again. A turn that
     * was running on the old process may be incomplete. UI-marshalled.
     */
    @Override
    public void onSessionDisconnected() {
        asyncExec(() -> {
            threadReady = false;
            modelSettingsGeneration++; resolvedModelSettings = null; updateModelLabel();
            waitingRequests = 0;
            latestThreadStatus = null;
            stopWhenTurnStarts = false;
            pauseQueue("connection interrupted");
            for (final SubmissionCard card : submissions) { card.submission.disconnected(); card.refresh(); }
            if (turnInProgress) {
                setTurnInProgressOnUi(false);
                if (turnStateListener != null) { turnStateListener.turnFinished(true); }
                postInfo("Connection interrupted. The task may be incomplete. Reconnect to inspect history; it will not be sent again automatically.");
            }
            updateConnectionUi();
        });
    }

    @Override
    public void onSessionRestarted() {
        asyncExec(() -> {
            threadReady = false;
            pauseQueue("codex reconnected");
            final org.codexide.codex.CodexHarnessClient current = session.client();
            if (listenerAttached) {
                if (listenerClient != null) { listenerClient.removeListener(uiListener); }
                listenerClient = current;
                uiListener = new UiListener(this, current);
                current.addListener(uiListener);
            }
            final String tid = threadId;
            if (tid == null) { return; }
            updateConnectionUi();
            session.execute(() -> {
                try {
                    final ConversationViews.History restored = ConversationViews.resumeRecent(current, tid);
                    asyncExec(() -> {
                        if (current != session.client() || !session.isConnected()) { return; }
                        reconcileItems(restored.items());
                        if (olderHistoryCursor == null && olderTranscript.isEmpty()) { setOlderHistoryCursor(restored.olderCursor()); }
                        threadReady = true;
                        refreshCliModelSettings();
                        latestThreadStatus = restored.thread().status();
                        updateConnectionUi();
                        postInfo("Connection restored. Conversation reloaded; queued messages remain paused.");
                    });
                } catch (final Exception ex) {
                    postInfo("Could not reload this conversation. Reconnect to retry; your draft and saved messages are kept.");
                    asyncExec(() -> { threadReady = false; updateConnectionUi(); });
                }
            });
        });
    }

    @Override
    public void onWaitingForUser(final boolean waiting) {
        asyncExec(() -> { waitingRequests = Math.max(0, waitingRequests + (waiting ? 1 : -1)); updateConnectionUi(); });
    }

    @Override
    public void onCapabilitiesLoaded() {
        asyncExec(() -> {
            appsLoaded = false; loadApps();
            if (realtimeController.state() == RealtimeSessionController.State.IDLE) {
                updateMicButton(RealtimeSessionController.State.IDLE, false);
            }
        });
    }

    CodexConnectionAction connectionAction() { return connectionAction; }

    /** Same shared-session restart as the original Reconnect button; never resends a user turn. */
    private void reconnectConnection() {
        if (reconnectRequested || session.connectionState() == CodexUiSession.ConnectionState.CONNECTING) { return; }
        reconnectRequested = true;
        updateConnectionUi();
        try {
            CodexPlugin.getDefault().restartSession(error -> {
                if (isDisposed()) { return; }
                reconnectRequested = false;
                if (error != null) { postInfo("✖ Reconnect failed. Check Preferences > Codex > Connection and retry."); }
                updateConnectionUi();
            });
        } catch (final RuntimeException ex) {
            reconnectRequested = false;
            LOGGER.log(Level.WARNING, "Unable to request Codex reconnect", ex);
            postInfo("✖ Reconnect failed. Check Preferences > Codex > Connection and retry.");
            updateConnectionUi();
        }
    }

    private void updateConnectionUi() {
        if (isDisposed()) { return; }
        final CodexUiSession.ConnectionState state = session.connectionState();
        final boolean connecting = reconnectRequested || state == CodexUiSession.ConnectionState.CONNECTING;
        final boolean connected = session.isConnected();
        final boolean threadError = latestThreadStatus != null && "systemError".equals(latestThreadStatus.type());
        final boolean error = !connected || !threadReady || threadError;
        final boolean working = turnInProgress || latestThreadStatus != null && "active".equals(latestThreadStatus.type());
        final String text = connecting ? "Connecting…"
                : !connected ? "Connection interrupted"
                : !threadReady ? "Connected · conversation needs recovery"
                : waitingRequests > 0 ? "Connected · waiting for your decision"
                : threadError ? "Connected · conversation error"
                : working ? "Connected · working" : "Connected · ready";
        final CodexConnectionAction.Indicator indicator = connecting ? CodexConnectionAction.Indicator.CONNECTING
                : error ? CodexConnectionAction.Indicator.ERROR
                : waitingRequests > 0 ? CodexConnectionAction.Indicator.WAITING
                : working ? CodexConnectionAction.Indicator.WORKING : CodexConnectionAction.Indicator.READY;
        connectionAction.update(new CodexConnectionAction.Status(indicator, text, !connecting));
        if (connectionLabel != null && !connectionLabel.isDisposed()) {
            connectionLabel.setText(text);
            connectionLabel.setForeground(!connecting && error ? history.getErrorForeground() : getForeground());
            reconnectButton.setEnabled(!connecting);
            connectionLabel.getParent().layout();
        }
        // Keep the draft editable while disconnected, independent of how the host presents status.
        if (threadId != null) { sendButton.setEnabled(connected && threadReady && !hasUncertainSubmission()); }
        for (final SubmissionCard card : submissions) { card.refresh(); }
    }

    /** UI thread only: runtime status belongs in the persistent indicator, not the transcript. */
    void updateThreadStatusOnUi(final ThreadStatus status) {
        latestThreadStatus = status;
        updateConnectionUi();
    }

    private boolean hasUncertainSubmission() {
        for (final SubmissionCard card : submissions) {
            if (card.submission.state() == OutgoingSubmission.State.UNKNOWN || card.submission.state() == OutgoingSubmission.State.SENDING) { return true; }
        }
        return false;
    }

    private void reconcileHistory(final CodexThread stored) {
        if (stored == null) { return; }
        final List<ThreadItem> items = new ArrayList<>();
        for (final Turn turn : stored.turns()) {
            if (turn != null) { items.addAll(turn.items()); }
        }
        reconcileItems(items);
    }

    private void reconcileItems(final List<ThreadItem> items) {
        final var matches = findDeliveries(items);
        int start = Math.max(0, items.size() - TRANSCRIPT_WINDOW);
        for (int index = items.size() - 1; index >= start; index--) {
            final ThreadItem item = items.get(index);
            if (item != null && (completedItems.contains(item.id()) || archivedItemIds.contains(item.id()))) {
                start = index + 1;
                break;
            }
        }
        for (final var entry : matches.entrySet()) {
            finishMatchedDelivery(entry.getValue(), entry.getKey());
        }
        for (int index = start; index < items.size(); index++) {
            final ThreadItem item = items.get(index);
            if (item == null || item.id() == null || archivedItemIds.contains(item.id()) || completedItems.contains(item.id())) { continue; }
            if (!bubblesById.containsKey(item.id())) {
                if (item.isType("userMessage")) { rememberUserItem(item); }
                bubblesById.put(item.id(), createBubbleFor(item, false));
            }
            handleItemCompleted(item);
        }
    }

    private Map<String, SubmissionCard> findDeliveries(final List<ThreadItem> items) {
        final Map<String, SubmissionCard> matches = new LinkedHashMap<>();
        for (final SubmissionCard card : submissions) {
            if (card.itemId != null) { continue; }
            final ThreadItem item = card.submission.findInHistory(items);
            if (item != null && !bubblesById.containsKey(item.id()) && !archivedItemIds.contains(item.id())) {
                matches.putIfAbsent(item.id(), card);
            }
        }
        return matches;
    }

    private void finishMatchedDelivery(final SubmissionCard card, final String id) {
        card.itemId = id;
        card.submission.accepted();
        card.refresh();
        bubblesById.put(id, card.bubble);
        forgetDelivered(card);
    }

    private void rememberUserItem(final ThreadItem item) {
        receivedUserItems.put(item.id(), item);
        if (receivedUserItems.size() > TRANSCRIPT_WINDOW) { receivedUserItems.pollFirstEntry(); }
        previousUserItem = item.id();
    }

    private void forgetDelivered(final SubmissionCard card) {
        submissions.remove(card);
        card.submission.releaseEarlierItems();
        if (card.panel.isDisposed() || card.bubble.isDisposed()) { return; }
        final Label status = new Label(history.getContent(), SWT.RIGHT);
        status.setText("Accepted by Codex");
        status.setFont(history.getSmallFont());
        status.setForeground(history.getInfoForeground());
        status.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        status.moveAbove(card.panel);
        card.panel.dispose();
        card.bubble.setData("deliveryFooter", status);
        history.reflowSoon(null, false);
    }

    private void checkSubmission(final SubmissionCard card) {
        if (!session.isConnected() || !threadReady) { return; }
        card.historyAttempted = true;
        card.panel.check.setEnabled(false);
        final org.codexide.codex.CodexHarnessClient current = session.client();
        final String tid = threadId;
        session.execute(() -> {
            try {
                final CodexThread stored = current.threads().read(tid, true);
                asyncExec(() -> {
                    reconcileHistory(stored);
                    if (stored != null && stored.status() != null && "active".equals(stored.status().type())) {
                        for (final Turn turn : stored.turns()) {
                            if (turn != null && turn.status() == org.codexide.codex.model.TurnStatus.IN_PROGRESS) {
                                currentTurnId = turn.id(); setTurnInProgressOnUi(true);
                            }
                        }
                    }
                    card.refresh(); updateConnectionUi();
                    if (card.submission.state() == OutgoingSubmission.State.UNKNOWN) {
                        postInfo("No matching submission found in the returned history. This does not prove non-delivery. Inspect the conversation before restoring a draft.");
                    }
                });
            } catch (final Exception ex) {
                postInfo("History could not be verified. Keep the saved message and retry after reconnecting.");
                asyncExec(() -> card.refresh());
            }
        });
    }

    private void restoreSubmission(final SubmissionCard card) {
        if (card.submission.state() == OutgoingSubmission.State.UNKNOWN && !card.historyAttempted && session.isConnected() && threadReady) {
            checkSubmission(card);
            postInfo("Checking history first. If delivery remains unknown, use Edit as draft again after the check.");
            return;
        }
        if (!input.getText().isBlank() || !attachedImages.isEmpty()) {
            postInfo("Save or clear the current draft first; it has not been overwritten."); return;
        }
        if (card.submission.state() == OutgoingSubmission.State.UNKNOWN
                && !org.eclipse.jface.dialogs.MessageDialog.openConfirm(getShell(), "Delivery is unknown",
                    "The server may already have accepted this task. Check history first. Restore a draft anyway? Nothing is sent until you press Send.")) { return; }
        input.setText(card.submission.message.text());
        attachedImages.addAll(card.submission.message.images());
        restoredIdeContext = card.submission.message.ideContext();
        final QueuedMessage.Permissions permissions = card.submission.message.permissions();
        if (permissions != null) {
            setMode(permissions.mode());
            setApproval(permissions.approval() == ApprovalPolicy.NEVER ? 1 : 0);
        }
        refreshAttachments();
        submissions.remove(card); card.panel.dispose();
        // The old bubble is superseded by its restored draft, not another submitted message.
        if (!card.bubble.isDisposed()) { card.bubble.dispose(); }
        updateConnectionUi(); notifyStateChanged(); input.setFocus();
    }

    /** Adds a discreet info line to the history. Callable from any thread. */
    @Override
    public void postInfo(final String message) {
        asyncExec(new Runnable() {
            @Override
            public void run() {
                runtimeInfoBubbles.addLast(history.addBubble(ChatBubble.Kind.INFO, message, false));
                if (runtimeInfoBubbles.size() > 48) {
                    final ChatBubble oldest = runtimeInfoBubbles.removeFirst();
                    olderTranscript.add(ChatBubble.archivePreview(oldest.transcriptText()));
                    oldest.dispose();
                    updateOlderTranscriptLink();
                }
                history.reflowSoon(null, true);
            }
        });
    }

    /** Brings this conversation to the front. Callable from any thread. */
    @Override
    public void focus() {
        asyncExec(new Runnable() {
            @Override
            public void run() {
                if (focusHandler != null) {
                    focusHandler.run();
                } else {
                    final Shell shell = getShell();
                    shell.setMinimized(false);
                    shell.forceActive();
                }
                input.setFocus();
            }
        });
    }

    @Override
    public Shell approvalShell() {
        return isDisposed() ? null : getShell();
    }

    @Override
    public ChatPeer.ApprovalPrompt promptApproval(final String title, final String message) {
        final ApprovalPanel[] panelHolder = new ApprovalPanel[1];
        getDisplay().syncExec(new Runnable() {
            @Override
            public void run() {
                if (isDisposed()) {
                    return;
                }
                final ApprovalPanel panel = new ApprovalPanel(history.getContent(), title, message);
                history.addComposite(panel, true);
                panelHolder[0] = panel;
            }
        });
        final ApprovalPanel panel = panelHolder[0];
        if (panel == null) {
            return null;
        }
        return new ChatPeer.ApprovalPrompt() {
            @Override
            public ApprovalDecision await() {
                final ApprovalDecision decision = panel.waitForDecision();
                asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        if (!panel.isDisposed()) {
                            panel.dispose();
                        }
                        history.reflow(true);
                    }
                });
                return decision;
            }

            @Override
            public void resolveElsewhere() {
                panel.resolveElsewhere();
            }

            @Override
            public boolean isResolvedElsewhere() {
                return panel.isResolvedElsewhere();
            }
        };
    }

    @Override
    public JSONObject promptUserInput(final JSONObject params) {
        final JSONArray questions = params.optJSONArray("questions");
        if (questions == null || questions.size() == 0) {
            return emptyUserInputResponse();
        }
        final UserInputPanel[] panelHolder = new UserInputPanel[1];
        getDisplay().syncExec(new Runnable() {
            @Override
            public void run() {
                if (isDisposed()) {
                    return;
                }
                final UserInputPanel panel = new UserInputPanel(history.getContent(), questions);
                history.addComposite(panel, true);
                panelHolder[0] = panel;
            }
        });
        final UserInputPanel panel = panelHolder[0];
        if (panel == null) {
            return emptyUserInputResponse();
        }
        final JSONObject result = panel.waitForAnswer();
        getDisplay().asyncExec(new Runnable() {
            @Override
            public void run() {
                if (!panel.isDisposed()) {
                    panel.dispose();
                }
                history.reflow(true);
            }
        });
        return result;
    }

    /** Valid wire form for "no answers": ToolRequestUserInputResponse requires {@code answers}. */
    private static JSONObject emptyUserInputResponse() {
        final JSONObject response = new JSONObject();
        response.put("answers", new JSONObject());
        return response;
    }

    // ------------------------------------------------------------------
    // Model list
    // ------------------------------------------------------------------

    /**
     * UI thread only: the model menu is fed by the session {@link ModelCatalog}, cached at plugin
     * startup and replayed through {@link #modelCatalogListener} when this surface attaches. This
     * only asks for a refresh when that startup load has not landed (connect raced, or it failed).
     */
    private void loadModels() {
        refreshCliModelSettings();
        if (!session.modelCatalog().isLoaded()) {
            session.refreshModelCatalog();
        }
    }

    /** UI thread only. */
    private void populateModels(final List<Model> loaded) {
        if (modelItem.isDisposed() || loaded == null) {
            return;
        }
        models.clear();
        for (final Model model : loaded) {
            if (model != null) { models.add(model); }
        }
        // A catalog recommendation is not the user's effective CLI configuration.
        updateModelLabel();
    }

    private static String modelId(final Model model) {
        return model.model() != null ? model.model() : model.id();
    }

    /** UI thread only: the model matching {@code id} in the loaded list, or null. */
    private Model findModel(final String id) {
        if (id == null) {
            return null;
        }
        for (final Model model : models) {
            if (id.equals(modelId(model))) {
                return model;
            }
        }
        return null;
    }

    /** UI thread only: label of the currently selected model, or the default-model label. */
    private String selectorModelLabel() {
        final Model model = findModel(selectedModelId);
        if (model != null) {
            return modelLabel(model);
        }
        // A model id outside the cached list (custom prompt override, hidden model) still shows
        // as itself rather than pretending the server default is in use.
        return selectedModelId != null ? selectedModelId : DEFAULT_MODEL_LABEL;
    }

    private static String modelLabel(final Model model) {
        String label = model.displayName();
        if (label == null || label.isEmpty()) {
            label = modelId(model);
        }
        return label == null ? "(model)" : label;
    }

    /** UI thread only: records the model/effort choice and refreshes the selector item. */
    private void applyModelSelection(final String modelId, final String label, final ReasoningEffort effort) {
        selectedModelId = modelId;
        selectedEffort = effort;
        resolvedModelSettings = null;
        modelSettingsFailed = false;
        modelSettingsGeneration++;
        updateModelLabel();
        refreshCliModelSettings();
    }

    private void updateModelLabel() {
        final CliModelSettings effective = resolvedModelSettings;
        final String model = effective == null ? selectedModelId : effective.model();
        final Model catalogModel = findModel(model);
        String label = model == null ? DEFAULT_MODEL_LABEL : catalogModel == null ? model : modelLabel(catalogModel);
        if (selectedModelId == null && model != null) { label = "CLI: " + label; }
        if (modelSettingsFailed) { label += " (unavailable)"; }
        final ReasoningEffort effort = effective == null ? selectedEffort : effective.effort();
        modelItem.setText(effort == null ? label : label + " " + effort.wire());
        modelItem.setToolTipText((selectedModelId == null ? "Model source: effective CLI configuration (including project settings)."
                : "Model source: explicit conversation selection; overrides CLI configuration.")
                + "\n" + (model == null ? "Resolving model…" : "Model for the next task: " + model)
                + "\n" + (selectedEffort == null ? "Effort: CLI configuration, then the model default." : "Effort: explicit conversation selection.")
                + "\nChanges apply to the next task; the running task keeps its model."
                + (modelSettingsFailed ? "\nCould not read CLI settings. Check CLI Configuration and reconnect, or choose an explicit model and effort." : ""));
        relayoutBottomBar(modelItem);
    }

    private void refreshCliModelSettings() {
        if (!session.isConnected() || threadId == null || threadStarting) { return; }
        final int generation = ++modelSettingsGeneration;
        final String chosenModel = selectedModelId;
        final ReasoningEffort chosenEffort = selectedEffort;
        final String cwd = fileSearchRoot;
        final List<Model> catalog = new ArrayList<>(models);
        final org.codexide.codex.CodexHarnessClient client = session.client();
        session.executeMetadata(() -> {
            try {
                final CliModelSettings settings = CliModelSettings.resolve(client, cwd, chosenModel, chosenEffort, catalog);
                asyncExec(() -> {
                    if (generation == modelSettingsGeneration && session.client() == client && session.isConnected()) {
                        resolvedModelSettings = settings; modelSettingsFailed = false; updateModelLabel();
                    }
                });
            } catch (final RuntimeException ex) {
                asyncExec(() -> {
                    if (generation == modelSettingsGeneration && session.client() == client) {
                        resolvedModelSettings = null; modelSettingsFailed = true; updateModelLabel();
                    }
                });
            }
        });
    }

    /** UI thread only: pops the combined model + effort menu under the selector item. */
    private void showModelMenu() {
        final Menu menu = new Menu(modelItem.getParent());
        addModelItem(menu, null);
        for (final Model model : models) {
            addModelItem(menu, model);
        }
        showDropDown(menu, modelItem);
    }

    /** UI thread only: pops the goal menu with Set/Clear options. */
    private void showGoalMenu() {
        final Menu menu = new Menu(goalItem.getParent());
        final MenuItem setItem = new MenuItem(menu, SWT.PUSH);
        setItem.setText("Define goal");
        setItem.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                openGoalDialog();
            }
        });
        final MenuItem clearItem = new MenuItem(menu, SWT.PUSH);
        clearItem.setText("Clear goal");
        clearItem.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                clearGoal();
            }
        });
        showDropDown(menu, goalItem);
    }

    /** UI thread only: opens a dialog to set the thread goal and token budget. */
    private void openGoalDialog() {
        if (threadId == null) {
            return;
        }
        final GoalDialog dialog = new GoalDialog(getShell());
        final int result = dialog.open();
        if (result != SWT.OK) {
            return;
        }
        final String objective = dialog.objective();
        final Long tokenBudget = dialog.tokenBudget();
        final String tid = threadId;
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final ThreadGoal goal = session.client().threads().goalSet(tid, objective, null, tokenBudget);
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            updateGoalBanner(goal);
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.SEVERE, "Unable to set the thread goal", ex);
                    postInfo("✖ Unable to set the goal: " + ex);
                }
            }
        });
    }

    /** UI thread only: clears the thread goal. */
    private void clearGoal() {
        if (threadId == null) {
            return;
        }
        final String tid = threadId;
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    session.client().threads().goalClear(tid);
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            updateGoalBanner(null);
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.SEVERE, "Unable to clear the thread goal", ex);
                    postInfo("✖ Unable to clear the goal: " + ex);
                }
            }
        });
    }

    /** UI thread only: updates or hides the goal banner. */
    void updateGoalBanner(final ThreadGoal goal) {
        if (goal == null || goal.objective() == null || goal.objective().isEmpty()) {
            final GridData data = (GridData) goalBanner.getLayoutData();
            data.exclude = true;
            goalBanner.setVisible(false);
            layout(true, true);
            return;
        }
        final StringBuilder text = new StringBuilder("🎯 ");
        text.append(goal.objective());
        if (goal.tokenBudget() != null && goal.tokenBudget() > 0) {
            final long used = goal.tokensUsed() != null ? goal.tokensUsed() : 0;
            text.append("  :  Tokens: ").append(used).append(" / ").append(goal.tokenBudget());
        }
        if (goal.status() != null && !goal.status().isEmpty()) {
            text.append("  :  ").append(goal.status());
        }
        final GridData data = (GridData) goalBanner.getLayoutData();
        data.exclude = false;
        goalBanner.setVisible(true);
        goalBanner.setText(text.toString());
        layout(true, true);
    }

    // ------------------------------------------------------------------
    // Skills and Apps menus
    // ------------------------------------------------------------------

    /** UI thread only: loads the thread goal (if any) and updates the banner. */
    private void loadGoal() {
        if (threadId == null || session.client() == null) {
            return;
        }
        final String tid = threadId;
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final ThreadGoal goal = session.client().threads().goalGet(tid);
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            updateGoalBanner(goal);
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.WARNING, "Unable to load the thread goal", ex);
                }
            }
        });
    }

    /** UI thread only: loads the available skills once and caches them for the skills menu. */
    private void loadSkills() {
        if (skillsLoaded || session.client() == null) {
            return;
        }
        skillsLoaded = true;
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<Skill> skills = session.client().skills().list(new ArrayList<String>(), false);
                    final List<String[]> loaded = new ArrayList<String[]>();
                    for (final Skill skill : skills) {
                        if (skill.name() != null && skill.path() != null) {
                            loaded.add(new String[] { skill.name(), skill.path() });
                        }
                    }
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            cachedSkills.clear();
                            cachedSkills.addAll(loaded);
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.WARNING, "Unable to load the skills list", ex);
                    skillsLoaded = false;
                }
            }
        });
    }

    /** UI thread only: loads the available apps once and caches them for @-mentions. */
    private void loadApps() {
        if (appsLoaded || session.client() == null) {
            return;
        }
        if (!session.appsSupported()) {
            // Connectors "apps" are a ChatGPT-web feature; apiKey/amazonBedrock auth cannot reach
            // the
            // directory endpoint (upstream 403). Skip the call rather than logging a warning per
            // open
            // conversation. Mark loaded so we do not retry for this session.
            appsLoaded = true;
            LOGGER.log(Level.FINE, "Skipping app/list: connectors are not available for this auth mode");
            return;
        }
        appsLoaded = true;
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<JSONObject> apps = session.client().plugins().appList().data();
                    final List<String[]> loaded = new ArrayList<String[]>();
                    for (final JSONObject app : apps) {
                        final String id = app.optString("id", null);
                        final String name = app.optString("name", null);
                        if (id != null && name != null) {
                            loaded.add(new String[] { id, name });
                        }
                    }
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            cachedApps.clear();
                            cachedApps.addAll(loaded);
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.WARNING, "Unable to load the apps list", ex);
                    appsLoaded = false;
                }
            }
        });
    }

    /** UI thread only: reflects the voice-mode state on the mic button. */
    void updateMicButton(final RealtimeSessionController.State state, final boolean speaking) {
        if (micButton == null || micButton.isDisposed()) {
            return;
        }
        final boolean supported = session.realtimeSupported();
        switch (state) {
        case ACTIVE:
            micButton.setText(speaking ? "🔊" : "⏹");
            micButton.setToolTipText(speaking ? "Assistant speaking : click to stop voice mode" : "Listening : click to stop voice mode");
            micButton.setEnabled(true);
            break;
        case STARTING:
        case CLOSING:
            micButton.setText("🎤");
            micButton.setToolTipText(state == RealtimeSessionController.State.STARTING ? "Starting voice mode" : "Stopping voice mode");
            micButton.setEnabled(false);
            break;
        case IDLE:
        default:
            micButton.setText("🎤");
            micButton.setToolTipText(supported ? "Start voice mode (experimental; use a headset)" : "Voice mode (not available with this codex version)");
            micButton.setEnabled(supported && threadId != null);
            break;
        }
    }

    /** UI thread only: adds or removes push-to-talk according to the global preference. */
    private void refreshPushToTalkAvailability() {
        if (isDisposed() || attachBar.isDisposed()) {
            return;
        }
        if (AudioTranscriptionPreferences.isEnabled()) {
            if (pushToTalkButton == null || pushToTalkButton.isDisposed()) {
                pushToTalkButton = new ToolItem(attachBar, SWT.PUSH);
            }
            updatePushToTalkButton(pushToTalkController.state());
        } else if (pushToTalkButton != null && !pushToTalkButton.isDisposed()) {
            removePushToTalkMouseUpFilter();
            pushToTalkController.cancelCurrent();
            pushToTalkButton.dispose();
            pushToTalkButton = null;
        }
        attachBar.pack(true);
        attachBar.getParent().layout(true, true);
    }

    private void installAudioTranscriptionPreferenceListener() {
        final CodexPlugin plugin = CodexPlugin.getDefault();
        if (plugin == null) {
            return;
        }
        audioTranscriptionPreferenceListener = new IPropertyChangeListener() {
            @Override
            public void propertyChange(final PropertyChangeEvent event) {
                if (!AudioTranscriptionPreferences.PREF_ENABLED.equals(event.getProperty())) {
                    return;
                }
                asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        refreshPushToTalkAvailability();
                    }
                });
            }
        };
        plugin.getPreferenceStore().addPropertyChangeListener(audioTranscriptionPreferenceListener);
    }

    private void removeAudioTranscriptionPreferenceListener() {
        final CodexPlugin plugin = CodexPlugin.getDefault();
        if (plugin != null && audioTranscriptionPreferenceListener != null) {
            plugin.getPreferenceStore().removePropertyChangeListener(audioTranscriptionPreferenceListener);
        }
        audioTranscriptionPreferenceListener = null;
    }

    /**
     * UI thread only: starts capture and catches mouse-up globally until the button is released.
     */
    private void beginPushToTalk() {
        if (pushToTalkController.state() != PushToTalkController.State.IDLE) {
            return;
        }
        pushToTalkController.startRecording();
        if (pushToTalkController.state() != PushToTalkController.State.RECORDING) {
            return;
        }
        removePushToTalkMouseUpFilter();
        pushToTalkMouseUpFilter = new Listener() {
            @Override
            public void handleEvent(final Event event) {
                if (event.button == 1) {
                    removePushToTalkMouseUpFilter();
                    pushToTalkController.stopAndTranscribe();
                }
            }
        };
        getDisplay().addFilter(SWT.MouseUp, pushToTalkMouseUpFilter);
    }

    /** UI thread only: removes the release filter installed for the current recording. */
    private void removePushToTalkMouseUpFilter() {
        if (pushToTalkMouseUpFilter != null && !getDisplay().isDisposed()) {
            getDisplay().removeFilter(SWT.MouseUp, pushToTalkMouseUpFilter);
        }
        pushToTalkMouseUpFilter = null;
    }

    /** UI thread only: reflects recording/transcription state on the push-to-talk button. */
    void updatePushToTalkButton(final PushToTalkController.State state) {
        if (pushToTalkButton == null || pushToTalkButton.isDisposed()) {
            return;
        }
        switch (state) {
        case RECORDING:
            pushToTalkButton.setText("🔴");
            pushToTalkButton.setToolTipText("Recording; release the mouse button to transcribe");
            pushToTalkButton.setEnabled(true);
            break;
        case TRANSCRIBING:
            removePushToTalkMouseUpFilter();
            pushToTalkButton.setText("…");
            pushToTalkButton.setToolTipText("Transcribing audio");
            pushToTalkButton.setEnabled(false);
            break;
        case IDLE:
        default:
            removePushToTalkMouseUpFilter();
            pushToTalkButton.setText("🎤");
            pushToTalkButton.setToolTipText("Hold to dictate; release to transcribe into the message");
            pushToTalkButton.setEnabled(input.getEnabled());
            break;
        }
    }

    /** UI thread only: inserts a transcript at the current selection without sending it. */
    void insertTranscription(final String transcript) {
        if (transcript == null || transcript.trim().isEmpty() || input.isDisposed()) {
            return;
        }
        final Point selection = input.getSelection();
        final String current = input.getText();
        final String before = current.substring(0, selection.x);
        final String after = current.substring(selection.y);
        final boolean needsLeadingSpace = !before.isEmpty() && !Character.isWhitespace(before.charAt(before.length() - 1));
        final boolean needsTrailingSpace = !after.isEmpty() && !Character.isWhitespace(after.charAt(0));
        final String inserted = (needsLeadingSpace ? " " : "") + transcript.trim() + (needsTrailingSpace ? " " : "");
        input.setText(before + inserted + after);
        input.setSelection(before.length() + inserted.length());
        input.setFocus();
    }

    /**
     * UI thread only: appends a live voice transcript delta to the speaker's streaming bubble
     * (created on first delta; user deltas go to a USER bubble, assistant ones to an AGENT bubble).
     */
    void realtimeTranscriptDelta(final String role, final String delta) {
        if (delta == null || delta.isEmpty()) {
            return;
        }
        final String key = role == null ? "assistant" : role;
        ChatBubble bubble = realtimeTranscriptBubbles.get(key);
        if (bubble == null) {
            final ChatBubble.Kind kind = "user".equals(key) ? ChatBubble.Kind.USER : ChatBubble.Kind.AGENT;
            bubble = history.addBubble(kind, "🎤 ", true);
            realtimeTranscriptBubbles.put(key, bubble);
        }
        bubble.appendText(delta);
    }

    /** UI thread only: freezes a speaker's transcript bubble on its final text. */
    void realtimeTranscriptDone(final String role, final String text) {
        final String key = role == null ? "assistant" : role;
        final ChatBubble bubble = realtimeTranscriptBubbles.remove(key);
        if (text == null || text.isEmpty()) {
            return;
        }
        if (bubble != null) {
            bubble.setFinalText("🎤 " + text);
            history.reflow(true);
        } else {
            final ChatBubble.Kind kind = "user".equals(key) ? ChatBubble.Kind.USER : ChatBubble.Kind.AGENT;
            history.addBubble(kind, "🎤 " + text, true);
        }
    }

    /**
     * UI thread only: shows a progress message as the status suffix of an item's INFO bubble (e.g.
     * an MCP tool call reporting "downloading…").
     */
    void updateItemProgress(final String itemId, final String message) {
        if (itemId == null || message == null || message.isEmpty()) {
            return;
        }
        final ChatBubble bubble = bubblesById.get(itemId);
        if (bubble == null || bubble.kind() != ChatBubble.Kind.INFO) {
            return;
        }
        bubble.setInfoStatus(message);
        history.reflowSoon(bubble, true);
    }

    /**
     * UI thread only: replaces the cached apps with the full list carried by an
     * {@code app/list/updated} notification.
     */
    void updateApps(final JSONArray data) {
        if (data == null) {
            return;
        }
        cachedApps.clear();
        for (int i = 0; i < data.size(); i++) {
            final JSONObject app = data.optJSONObject(i);
            if (app == null) {
                continue;
            }
            final String id = app.optString("id", null);
            final String name = app.optString("name", null);
            if (id != null && name != null) {
                cachedApps.add(new String[] { id, name });
            }
        }
        appsLoaded = true;
    }

    /**
     * UI thread only: forces a fresh {@code skills/list} so the skill selector picks up skills
     * added, edited or removed elsewhere (e.g. the Skills preference page).
     */
    public void reloadSkills() {
        if (isDisposed()) {
            return;
        }
        skillsLoaded = false;
        loadSkills();
    }

    /**
     * UI thread only: installs the right-click context menu on the input field. Alongside the
     * standard Cut/Copy/Paste/Select All editing actions it carries a "Skills" submenu whose
     * entries insert a skill reference into the message (formerly a bottom-bar dropdown). The menu
     * is rebuilt on every show so the skill list and the enabled state of the editing actions stay
     * current.
     */
    private void installInputContextMenu() {
        final Menu menu = new Menu(input);
        menu.addMenuListener(new MenuAdapter() {
            @Override
            public void menuShown(final MenuEvent event) {
                for (final MenuItem item : menu.getItems()) {
                    item.dispose();
                }
                populateInputContextMenu(menu);
            }
        });
        input.setMenu(menu);
    }

    /** UI thread only: (re)builds the input context menu: edit actions then the Skills submenu. */
    private void populateInputContextMenu(final Menu menu) {
        final boolean hasSelection = input.getSelectionCount() > 0;

        final MenuItem cut = new MenuItem(menu, SWT.PUSH);
        cut.setText("Cut");
        cut.setEnabled(hasSelection);
        cut.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                input.cut();
            }
        });
        final MenuItem copy = new MenuItem(menu, SWT.PUSH);
        copy.setText("Copy");
        copy.setEnabled(hasSelection);
        copy.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                input.copy();
            }
        });
        final MenuItem paste = new MenuItem(menu, SWT.PUSH);
        paste.setText("Paste");
        paste.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                input.paste();
            }
        });
        final MenuItem selectAll = new MenuItem(menu, SWT.PUSH);
        selectAll.setText("Select All");
        selectAll.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                input.selectAll();
            }
        });

        new MenuItem(menu, SWT.SEPARATOR);

        final MenuItem context = new MenuItem(menu, SWT.PUSH);
        context.setText("Preview editor context…");
        context.setEnabled(contextProvider != null);
        context.addListener(SWT.Selection, event -> {
            final String snapshot = EclipseIDEContext.describe(true);
            if (ContextPreviewDialog.confirm(getShell(), snapshot, "Use in next message")) {
                nextEditorContext = snapshot;
                updateModeHint();
            }
        });
        final MenuItem mcp = new MenuItem(menu, SWT.PUSH);
        mcp.setText("MCP diagnostics…");
        mcp.addListener(SWT.Selection, event -> new McpDiagnosticsDialog(getShell(), session, threadId).open());
        new MenuItem(menu, SWT.SEPARATOR);

        final MenuItem skills = new MenuItem(menu, SWT.CASCADE);
        skills.setText("Skills");
        final Menu skillsMenu = new Menu(skills);
        skills.setMenu(skillsMenu);
        if (cachedSkills.isEmpty()) {
            final MenuItem empty = new MenuItem(skillsMenu, SWT.PUSH);
            empty.setText("(no skills available)");
            empty.setEnabled(false);
        } else {
            for (final String[] skill : cachedSkills) {
                final MenuItem item = new MenuItem(skillsMenu, SWT.PUSH);
                item.setText(skill[0]);
                item.addSelectionListener(new SelectionAdapter() {
                    @Override
                    public void widgetSelected(final SelectionEvent event) {
                        insertSkillIntoInput(skill[0], skill[1]);
                    }
                });
            }
        }
    }

    // ------------------------------------------------------------------
    // @file mention completion (fuzzyFileSearch popup)
    // ------------------------------------------------------------------

    /**
     * UI thread only: called on every input change. When the caret sits in an active {@code @token}
     * (an {@code @} at a word boundary with no whitespace up to the caret), a debounced
     * {@code fuzzyFileSearch} refreshes the completion popup; otherwise it hides.
     */
    private void updateFileMentionPopup() {
        mentionSearchGeneration++;
        final String root = fileSearchRoot;
        if (root == null || session.client() == null) {
            mentionTokenStart = -1;
            mentionPopup.hide();
            return;
        }
        final String text = input.getText();
        final int caret = input.getCaretPosition();
        int at = -1;
        for (int i = Math.min(caret, text.length()) - 1; i >= 0; i--) {
            final char c = text.charAt(i);
            if (c == '@') {
                if (i == 0 || Character.isWhitespace(text.charAt(i - 1))) {
                    at = i;
                }
                break;
            }
            if (Character.isWhitespace(c)) {
                break;
            }
        }
        if (at < 0 || caret <= at + 1) {
            mentionTokenStart = -1;
            mentionPopup.hide();
            return;
        }
        mentionTokenStart = at;
        final String query = text.substring(at + 1, caret);
        final int generation = mentionSearchGeneration;
        getDisplay().timerExec(150, new Runnable() {
            @Override
            public void run() {
                if (!isDisposed() && generation == mentionSearchGeneration) {
                    runFileMentionSearch(query, root, generation);
                }
            }
        });
    }

    /** UI thread only: runs the server search off the UI thread and shows the results. */
    private void runFileMentionSearch(final String query, final String root, final int generation) {
        session.execute(new Runnable() {
            @Override
            public void run() {
                List<org.codexide.codex.model.FileMatch> matches;
                try {
                    final List<String> roots = new ArrayList<String>();
                    roots.add(root);
                    matches = session.client().fs().fuzzyFileSearch(query, roots);
                } catch (final Exception ex) {
                    LOGGER.log(Level.FINE, "fuzzyFileSearch failed", ex);
                    matches = new ArrayList<org.codexide.codex.model.FileMatch>();
                }
                final List<org.codexide.codex.model.FileMatch> result = matches;
                asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        // Only the latest query for a still-active token may touch the popup.
                        if (generation == mentionSearchGeneration && mentionTokenStart >= 0) {
                            mentionPopup.show(result);
                        }
                    }
                });
            }
        });
    }

    /**
     * UI thread only: replaces the active {@code @token} with {@code @<file name>}, remembers the
     * file so {@link #buildInput} turns the reference into a {@code mention} input item, and hides
     * the popup.
     */
    private void acceptFileMention(final org.codexide.codex.model.FileMatch match) {
        if (match == null || match.fileName() == null || mentionTokenStart < 0) {
            mentionPopup.hide();
            return;
        }
        final String text = input.getText();
        final int caret = Math.min(input.getCaretPosition(), text.length());
        final int start = mentionTokenStart;
        if (start >= text.length() || text.charAt(start) != '@' || caret < start) {
            cancelFileMention();
            return;
        }
        final File file = new File(absoluteMentionPath(match));
        final String replacement = "@{" + file.toURI().toASCIIString() + "} ";
        final String updated = text.substring(0, start) + replacement + text.substring(caret);
        mentionTokenStart = -1;
        mentionPopup.hide();
        input.setText(updated);
        input.setSelection(start + replacement.length());
        input.setFocus();
    }

    /** UI thread only: closes the popup and forgets the active token. */
    private void cancelFileMention() {
        mentionTokenStart = -1;
        mentionPopup.hide();
    }

    /** Absolute path of a match ({@code root} + relative {@code path}). */
    private static String absoluteMentionPath(final org.codexide.codex.model.FileMatch match) {
        final String path = match.path() == null ? match.fileName() : match.path();
        if (match.root() == null || new File(path).isAbsolute()) {
            return path;
        }
        return new File(match.root(), path).getPath();
    }

    /** UI thread only: inserts a skill reference into the input text. */
    private void insertSkillIntoInput(final String name, final String path) {
        final String current = input.getText();
        final String insertion = "$" + name + " ";
        input.setText(current + insertion);
        input.setSelection(input.getText().length());
        input.setFocus();
    }

    /** UI thread only: one model entry whose submenu picks the reasoning effort. */
    private void addModelItem(final Menu parent, final Model model) {
        final String modelId = model == null ? null : modelId(model);
        final String label = model == null ? DEFAULT_MODEL_LABEL : modelLabel(model);
        final MenuItem item = new MenuItem(parent, SWT.CASCADE);
        item.setText(label);
        final Menu efforts = new Menu(item);
        item.setMenu(efforts);
        addEffortItem(efforts, modelId, label, null);
        // Only the efforts this model supports (per the cached model/list); every known effort
        // for the default-model entry or when the server did not declare a supported list.
        for (final ReasoningEffort effort : ModelCatalog.effortsFor(model)) {
            addEffortItem(efforts, modelId, label, effort);
        }
    }

    /** UI thread only: one effort entry of a model submenu (null effort = server default). */
    private void addEffortItem(final Menu menu, final String modelId, final String label, final ReasoningEffort effort) {
        final MenuItem item = new MenuItem(menu, SWT.RADIO);
        item.setText(effort == null ? DEFAULT_EFFORT_LABEL : effort.wire());
        final boolean sameModel = modelId == null ? selectedModelId == null : modelId.equals(selectedModelId);
        item.setSelection(sameModel && effort == selectedEffort);
        item.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                if (!item.getSelection()) {
                    return;
                }
                applyModelSelection(modelId, label, effort);
                rememberChoices();
            }
        });
    }

    // ------------------------------------------------------------------
    // Local file attachments (existing localImage wire representation)
    // ------------------------------------------------------------------

    /** UI thread only: prompts for a local file and attaches it to the next message. */
    private void chooseImage() {
        final FileDialog dialog = new FileDialog(getShell(), SWT.OPEN);
        dialog.setText("Attach a local file");
        dialog.setFilterExtensions(new String[] { "*", "*.png;*.jpg;*.jpeg;*.gif;*.bmp;*.webp" });
        dialog.setFilterNames(new String[] { "All files", "Images" });
        final String path = dialog.open();
        if (path != null) {
            attachedImages.add(path);
            refreshAttachments();
        }
    }

    /**
     * UI thread only: if the clipboard holds an image, saves it to a temporary PNG and attaches it.
     * Returns true when an image was consumed (so the default text paste is suppressed).
     */
    private boolean pasteImageFromClipboard() {
        final Clipboard clipboard = new Clipboard(getDisplay());
        try {
            final Object contents = clipboard.getContents(ImageTransfer.getInstance());
            if (!(contents instanceof ImageData)) {
                return false;
            }
            final ImageData imageData = (ImageData) contents;
            final File file = File.createTempFile("codex-paste-", ".png");
            file.deleteOnExit();
            final ImageLoader loader = new ImageLoader();
            loader.data = new ImageData[] { imageData };
            loader.save(file.getAbsolutePath(), SWT.IMAGE_PNG);
            attachedImages.add(file.getAbsolutePath());
            refreshAttachments();
            return true;
        } catch (final Exception ex) {
            LOGGER.log(Level.WARNING, "Unable to paste the image from the clipboard", ex);
            return false;
        } finally {
            clipboard.dispose();
        }
    }

    /** UI thread only: shows/hides the attachments band. */
    private void refreshAttachments() {
        final boolean any = !attachedImages.isEmpty();
        attachmentsLabel.setText(any ? "📎 " + attachedImages.size() + " file(s) attached · local files for the next message (double-click to clear)" : "");
        attachmentsLabel.setToolTipText(any ? String.join("\n", attachedImages) : null);
        final GridData data = (GridData) attachmentsLabel.getLayoutData();
        data.exclude = !any;
        attachmentsLabel.setVisible(any);
        attachmentsLabel.getParent().layout(true, true);
    }

    // ------------------------------------------------------------------
    // Listener lifecycle
    // ------------------------------------------------------------------

    private void attach() {
        if (!listenerAttached && session.client() != null) {
            listenerClient = session.client();
            uiListener = new UiListener(this, listenerClient);
            listenerClient.addListener(uiListener);
            session.addRateLimitsListener(rateLimitsListener);
            session.addSkillsListener(skillsListener);
            // Replays the cached snapshot immediately, so the model menu is filled on open.
            session.modelCatalog().addListener(modelCatalogListener);
            listenerAttached = true;
        }
    }

    private void detach() {
        if (listenerAttached && listenerClient != null) {
            listenerClient.removeListener(uiListener);
            listenerAttached = false;
        }
        session.removeRateLimitsListener(rateLimitsListener);
        session.removeSkillsListener(skillsListener);
        session.modelCatalog().removeListener(modelCatalogListener);
        if (session.chatFor(threadId) == this) { session.unregisterChat(threadId); }
    }

    /** UI thread only: renders the past items of a resumed conversation. */
    private void renderHistory(final List<ThreadItem> items) {
        if (items == null) {
            return;
        }
        int visibleStart = items.size();
        int remaining = 96 * 1024;
        while (visibleStart > 0 && items.size() - visibleStart < INITIAL_TRANSCRIPT_WINDOW && remaining > 0) {
            final ThreadItem item = items.get(--visibleStart);
            if (item == null) { continue; }
            final String text = item.text();
            remaining -= text == null ? 256 : Math.min(ChatBubble.MAX_PREVIEW_CHARS, text.length());
        }
        final var matches = findDeliveries(items);
        for (int index = 0; index < items.size(); index++) {
            final ThreadItem item = items.get(index);
            if (item == null || item.id() == null) {
                continue;
            }
            if (item.isType("userMessage")) { rememberUserItem(item); }
            if (index < visibleStart) {
                archivedItemIds.add(item.id());
                olderTranscript.add(archivedItemText(item));
                continue;
            }
            completedItems.add(item.id());
            final SubmissionCard savedCard = matches.get(item.id());
            if (savedCard != null) {
                finishMatchedDelivery(savedCard, item.id());
                continue;
            }
            final ChatBubble bubble = createBubbleFor(item, false);
            if (bubble.kind() == ChatBubble.Kind.INFO) {
                bubble.setInfoStatus(humanStatus(item.status()));
            }
            bubblesById.put(item.id(), bubble);
        }
        updateOlderTranscriptLink();
        history.reflowSoon(null, true);
    }

    private static String archivedItemText(final ThreadItem item) {
        if (item.isType("agentMessage") || item.isType("userMessage")) {
            return (item.isType("userMessage") ? "You" : "Codex") + "\n" + ChatBubble.archivePreview(messageText(item));
        }
        final String details = item.isType("commandExecution") ? item.raw().optString("aggregatedOutput", "") : "";
        return describeItem(item) + (details.isEmpty() ? "" : "\n" + ChatBubble.archivePreview(details));
    }

    void setOlderHistoryCursor(final String cursor) {
        olderHistoryCursor = cursor == null || cursor.isBlank() ? null : cursor;
        updateOlderTranscriptLink();
    }

    private void updateOlderTranscriptLink() {
        history.showOlderTranscript(olderTranscript, olderHistoryCursor == null ? null : this::loadOlderHistory,
                loadingEarlier, olderHistoryStatus);
    }

    private void loadOlderHistory() {
        final String cursor = olderHistoryCursor;
        if (cursor == null || loadingEarlier) { return; }
        final var client = session.client();
        if (!session.isConnected() || client == null) {
            olderHistoryStatus = "Connect to Codex to load older turns.";
            updateOlderTranscriptLink();
            return;
        }
        final String id = threadId;
        final int request = ++olderHistoryRequest;
        loadingEarlier = true;
        olderHistoryStatus = null;
        updateOlderTranscriptLink();
        session.executeHistory(() -> {
            try {
                final var page = client.threads().turnsList(id, 12, "desc", "full", cursor, 10000L);
                if (page.raw() == null || page.raw().optJSONArray("data") == null) {
                    throw new IllegalStateException("Missing page of older turns.");
                }
                final List<ThreadItem> items = ConversationViews.chronologicalItems(page.data());
                asyncExec(() -> {
                    if (request != olderHistoryRequest || client != session.client()) { return; }
                    loadingEarlier = false;
                    final List<String> loaded = new ArrayList<>();
                    for (final ThreadItem item : items) {
                        if (item != null && item.id() != null && !bubblesById.containsKey(item.id()) && archivedItemIds.add(item.id())) {
                            loaded.add(archivedItemText(item));
                        }
                    }
                    olderTranscript.addAll(0, loaded);
                    final String next = page.nextCursor();
                    final boolean more = next != null && !next.isBlank() && !cursor.equals(next);
                    olderHistoryStatus = more
                            ? loaded.isEmpty() ? "This page contained no new messages." : null
                            : loaded.isEmpty() && olderTranscript.isEmpty() ? "No earlier messages." : "All earlier turns are loaded.";
                    setOlderHistoryCursor(more ? next : null);
                    history.showLoadedOlderMessages(loaded.size());
                });
            } catch (final RuntimeException ex) {
                asyncExec(() -> {
                    if (request != olderHistoryRequest) { return; }
                    loadingEarlier = false;
                    olderHistoryStatus = "Could not load earlier messages. Try again.";
                    updateOlderTranscriptLink();
                });
            }
        });
    }

    private void archiveCompletedBubbles() {
        boolean changed = false;
        final var iterator = bubblesById.entrySet().iterator();
        while (bubblesById.size() > TRANSCRIPT_WINDOW && iterator.hasNext()) {
            final var entry = iterator.next();
            final String id = entry.getKey();
            final ChatBubble bubble = entry.getValue();
            if (!completedItems.contains(id) || submissions.stream().anyMatch(card -> card.bubble == bubble)) { continue; }
            olderTranscript.add(ChatBubble.archivePreview(bubble.transcriptText()));
            archivedItemIds.add(id);
            completedItems.remove(id);
            reasoningItemIds.remove(id);
            commandOutputItemIds.remove(id);
            planItemIds.remove(id);
            final Object footer = bubble.getData("deliveryFooter");
            if (footer instanceof Control control && !control.isDisposed()) { control.dispose(); }
            bubble.dispose();
            iterator.remove();
            changed = true;
        }
        if (changed) {
            updateOlderTranscriptLink();
            history.reflowSoon(null, false);
        }
    }

    /** UI thread only. */
    private void setReadyOnUi() {
        ConversationViews.logStage("setReadyOnUi: input enabled");
        setComposerAvailableOnUi(true);
        updatePushToTalkButton(pushToTalkController.state());
        input.setFocus();
    }

    /** UI thread only: enables or disables the complete composer without changing its draft. */
    private void setComposerAvailableOnUi(final boolean enabled) {
        if (!input.isDisposed()) {
            input.setEnabled(enabled);
        }
        if (!sendButton.isDisposed()) {
            sendButton.setText("Send");
            sendButton.setEnabled(enabled);
        }
        if (!attachButton.isDisposed()) {
            attachButton.setEnabled(enabled);
        }
        if (pushToTalkButton != null && !pushToTalkButton.isDisposed() && pushToTalkController.state() == PushToTalkController.State.IDLE) {
            pushToTalkButton.setEnabled(enabled);
        }
    }

    // ------------------------------------------------------------------
    // Plan mode (UI thread)
    // ------------------------------------------------------------------

    void setStateChangeListener(final Runnable listener) { stateChangeListener = listener; }

    private void notifyStateChanged() {
        if (stateChangeListener != null) { stateChangeListener.run(); }
    }

    private void restoreLastChoices() {
        final org.eclipse.jface.preference.IPreferenceStore store = CodexPlugin.getDefault().getPreferenceStore();
        setMode(Math.max(0, Math.min(MODE_PLAN, store.getInt(ConversationPreferences.MODE))));
        for (int i = 0; i < APPROVAL_VALUES.length; i++) {
            if (APPROVAL_VALUES[i].wire().equals(store.getString(ConversationPreferences.APPROVAL))) { setApproval(i); }
        }
        final String model = store.getString(ConversationPreferences.MODEL);
        applyModelSelection(model.isEmpty() ? null : model, model.isEmpty() ? DEFAULT_MODEL_LABEL : model,
                ReasoningEffort.fromWire(store.getString(ConversationPreferences.EFFORT)));
    }

    private void rememberChoices() {
        final org.eclipse.jface.preference.IPreferenceStore store = CodexPlugin.getDefault().getPreferenceStore();
        store.setValue(ConversationPreferences.MODE, modeIndex);
        store.setValue(ConversationPreferences.APPROVAL, selectedApproval.wire());
        store.setValue(ConversationPreferences.MODEL, selectedModelId == null ? "" : selectedModelId);
        store.setValue(ConversationPreferences.EFFORT, selectedEffort == null ? "" : selectedEffort.wire());
        CodexPlugin.flushPreferences();
        notifyStateChanged();
    }

    JSONObject snapshotState() {
        final JSONObject state = new JSONObject();
        state.put("mode", modeIndex); state.put("approval", selectedApproval.wire());
        state.put("model", selectedModelId == null ? "" : selectedModelId);
        state.put("effort", selectedEffort == null ? "" : selectedEffort.wire());
        state.put("draft", input.getText());
        state.putOpt("draftContext", restoredIdeContext);
        final JSONArray draftImages = new JSONArray(); for (final String image : attachedImages) { draftImages.add(image); }
        state.put("draftImages", draftImages);
        final JSONArray recovery = new JSONArray();
        for (final SubmissionCard card : submissions) {
            if (card.submission.state() != OutgoingSubmission.State.ACCEPTED) { recovery.add(card.submission.toJson()); }
        }
        state.put("submissions", recovery);
        return state;
    }

    void restoreChoices(final JSONObject state) {
        if (state == null) { return; }
        setMode(Math.max(0, Math.min(MODE_PLAN, state.optInt("mode", modeIndex))));
        for (int i = 0; i < APPROVAL_VALUES.length; i++) {
            if (APPROVAL_VALUES[i].wire().equals(state.optString("approval", ""))) { setApproval(i); }
        }
        final String model = state.optString("model", "");
        applyModelSelection(model.isEmpty() ? null : model, model.isEmpty() ? DEFAULT_MODEL_LABEL : model,
                ReasoningEffort.fromWire(state.optString("effort", "")));
        setDraft(state.optString("draft", ""));
        restoredIdeContext = state.optString("draftContext", null);
        attachedImages.clear();
        final JSONArray images = state.optJSONArray("draftImages");
        if (images != null) { for (int i = 0; i < images.size(); i++) { attachedImages.add(images.optString(i, "")); } }
        refreshAttachments();
        if (submissions.isEmpty()) {
            final JSONArray recovery = state.optJSONArray("submissions");
            if (recovery != null) { for (int i = 0; i < recovery.size(); i++) {
                final JSONObject value = recovery.optJSONObject(i); if (value == null) { continue; }
                final OutgoingSubmission saved = OutgoingSubmission.fromJson(value);
                final ThreadItem confirmed = saved.findInHistory(receivedUserItems.values());
                final ChatBubble bubble = confirmed == null ? history.addBubble(ChatBubble.Kind.USER, saved.message.text(), false) : bubblesById.get(confirmed.id());
                if (confirmed != null) {
                    if (bubble == null) { continue; }
                    saved.accepted();
                }
                final SubmissionCard restored = new SubmissionCard(saved, bubble);
                if (confirmed != null) {
                    restored.itemId = confirmed.id();
                    forgetDelivered(restored);
                } else {
                    submissions.add(restored);
                }
            } }
        }
        updateConnectionUi();
    }

    /** UI thread only: menu of the mode selector. */
    private void showModeMenu() {
        final Menu menu = new Menu(modeItem.getParent());
        for (int i = 0; i < MODE_LABELS.length; i++) {
            final int index = i;
            final MenuItem item = new MenuItem(menu, SWT.RADIO);
            item.setText(MODE_LABELS[i]);
            item.setSelection(i == modeIndex);
            item.addSelectionListener(new SelectionAdapter() {
                @Override
                public void widgetSelected(final SelectionEvent event) {
                    if (item.getSelection()) {
                        setMode(index);
                        rememberChoices();
                    }
                }
            });
        }
        showDropDown(menu, modeItem);
    }

    /** UI thread only: menu of the approval selector. */
    private void showApprovalMenu() {
        final Menu menu = new Menu(approvalItem.getParent());
        for (int i = 0; i < APPROVAL_LABELS.length; i++) {
            final int index = i;
            final MenuItem item = new MenuItem(menu, SWT.RADIO);
            item.setText(APPROVAL_LABELS[i]);
            item.setSelection(APPROVAL_VALUES[i] == selectedApproval);
            item.addSelectionListener(new SelectionAdapter() {
                @Override
                public void widgetSelected(final SelectionEvent event) {
                    if (item.getSelection()) {
                        setApproval(index);
                        rememberChoices();
                    }
                }
            });
        }
        showDropDown(menu, approvalItem);
    }

    /** UI thread only: applies a mode selection ("Plan" switches plan mode on). */
    private void setMode(final int index) {
        modeIndex = index;
        modeItem.setText(MODE_LABELS[index]);
        relayoutBottomBar(modeItem);
        modeItem.setToolTipText(ChatModeHelp.DESCRIPTIONS[index] + "\n" + ChatModeHelp.BOUNDARY);
        input.setMessage(ChatModeHelp.shortHint(index) + " · Enter to send");
        updateModeHint();
        modeHint.setToolTipText(ChatModeHelp.DESCRIPTIONS[index] + "\n" + ChatModeHelp.BOUNDARY);
        history.setModeHelp("Codex · " + MODE_LABELS[index], ChatModeHelp.DESCRIPTIONS[index]);
        if (index == MODE_PLAN) {
            setPlanMode(true);
        } else {
            lastNonPlanMode = index;
            setPlanMode(false);
        }
    }

    private void updateModeHint() {
        modeHint.setText(ChatModeHelp.shortHint(modeIndex) + (turnInProgress ? " · applies to the next task" : "")
                + (nextEditorContext == null ? "" : " · editor context selected"));
        modeHint.getParent().layout(true, true);
    }

    /** UI thread only: applies an approval-policy selection. */
    private void setApproval(final int index) {
        selectedApproval = APPROVAL_VALUES[index];
        approvalItem.setText(APPROVAL_SHORT_LABELS[index]);
        relayoutBottomBar(approvalItem);
    }

    /** UI thread only: re-layouts the bottom bar after a selector item's text changed. */
    private static void relayoutBottomBar(final ToolItem item) {
        item.getParent().getParent().layout(true, true);
    }

    /** UI thread only: pops {@code menu} below {@code item} and disposes it once hidden. */
    private void showDropDown(final Menu menu, final ToolItem item) {
        menu.addMenuListener(new MenuAdapter() {
            @Override
            public void menuHidden(final MenuEvent event) {
                // Dispose after the selection event of the clicked item has been delivered.
                getDisplay().asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        if (!menu.isDisposed()) {
                            menu.dispose();
                        }
                    }
                });
            }
        });
        final Rectangle bounds = item.getBounds();
        final Point location = item.getParent().toDisplay(bounds.x, bounds.y + bounds.height);
        menu.setLocation(location);
        menu.setVisible(true);
    }

    /**
     * UI thread only: switches plan mode on or off. While on, every turn this surface starts runs
     * in a read-only sandbox with approvals disabled ({@code never}) and the outgoing message is
     * prefixed with the plan-mode instruction; the approval selector is meaningless meanwhile and
     * is greyed out. The input field is tinted as a reminder.
     */
    private void setPlanMode(final boolean enabled) {
        if (planMode == enabled) {
            return;
        }
        planMode = enabled;
        approvalItem.setEnabled(!enabled);
        input.setBackground(enabled ? getDisplay().getSystemColor(SWT.COLOR_INFO_BACKGROUND) : null);
    }

    /** UI thread only: leaves plan mode and asks the agent to implement the plan it proposed. */
    private void executePlan() {
        final int executeMode = lastNonPlanMode;
        if ((executeMode == MODE_FULL_ACCESS || selectedApproval == ApprovalPolicy.NEVER)
                && !org.eclipse.jface.dialogs.MessageDialog.openQuestion(getShell(), "Execute plan",
                        "Start implementation with " + new QueuedMessage.Permissions(executeMode, selectedApproval).label() + "?")) { return; }
        showExecutePlanBar(false);
        setMode(executeMode);
        sendText("Exit plan mode and implement the plan above. Follow the steps in order and keep the plan updated with the plan tool (update_plan).");
    }

    /** UI thread only: shows or hides the "Execute plan" bar above the input field. */
    void showExecutePlanBar(final boolean show) {
        if (executePlanBar.isDisposed()) {
            return;
        }
        if (show) {
            final int steps = planPanel.stepsToCarryOut();
            executePlanCountLabel.setText(steps > 0 ? (steps == 1 ? "1 step to carry out" : steps + " steps to carry out") : "");
        }
        final GridData data = (GridData) executePlanBar.getLayoutData();
        if (data.exclude != show) {
            return;
        }
        data.exclude = !show;
        executePlanBar.setVisible(show);
        executePlanBar.getParent().layout(true, true);
    }

    // ------------------------------------------------------------------
    // Sending / steering / interrupting (UI thread -> session executor)
    // ------------------------------------------------------------------

    private String contextFor(final String message) {
        if (nextEditorContext != null) {
            final String snapshot = nextEditorContext;
            nextEditorContext = null;
            updateModeHint();
            return snapshot;
        }
        if (restoredIdeContext != null) { return restoredIdeContext; }
        if (contextProvider == null || message.contains("\n\nIDE context (Eclipse):\n")) { return null; }
        return contextProvider.ideContext();
    }

    private void sendFromInput() {
        if (threadStartFailed) {
            retryThreadStart();
            return;
        }
        if (threadId != null && (!session.isConnected() || !threadReady || hasUncertainSubmission())) { return; }
        final String message = input.getText().trim();
        if (message.isEmpty() && attachedImages.isEmpty()) {
            return;
        }
        if (threadId == null) {
            queueStartupSubmission(message);
            return;
        }
        input.setText("");
        final String context = contextFor(message);
        restoredIdeContext = null;
        sendText(message, context);
    }

    /**
     * UI thread only: appends the composer content to the message queue instead of sending it now
     * (Ctrl+Enter, or Ctrl+click on Send). The queue drains one message at a time, so this one waits
     * for the running turn and for everything already queued. When nothing is running it leaves
     * immediately.
     */
    private void queueFromInput() {
        if (threadStartFailed) {
            retryThreadStart();
            return;
        }
        final String message = input.getText().trim();
        if (message.isEmpty() && attachedImages.isEmpty()) {
            return;
        }
        if (threadId == null) {
            // No thread yet: the single-slot startup queue already covers this case.
            queueStartupSubmission(message);
            return;
        }
        final String context = contextFor(message);
        final QueuedMessage queued = new QueuedMessage(message, context, attachedImages, selectedPermissions());
        restoredIdeContext = null;
        attachedImages.clear();
        input.setText("");
        refreshAttachments();
        queuePanel.add(queued);
        // The panel notifies us back, which drains the queue when nothing is running.
    }

    /**
     * UI thread only: starts the next queued message once no turn is running and the queue is not
     * paused. Called after every turn end and whenever the queue changes.
     *
     * <p>
     * Because {@code turnInProgress} is false here, {@link #sendText} starts a real turn instead of
     * steering the running one. Permissions are fixed when the draft enters the queue.
     */
    private void sendQueuedIfReady() {
        if (!session.isConnected() || !threadReady || hasUncertainSubmission() || threadId == null || turnInProgress || queuePanel.isPaused() || startupPendingMessage != null || queuePanel.isEmpty()) {
            return;
        }
        final QueuedMessage next = queuePanel.poll();
        if (next == null) {
            return;
        }
        sendText(next.text(), next.ideContext(), next.images(), next.permissions());
    }

    /**
     * UI thread only: gives the lower sash pane enough room for the queue panel plus a usable
     * composer. The sash splits by weights, so a pane that was sized for the composer alone would
     * otherwise squeeze the input field (and the button bar under it) out of sight as soon as the
     * queue appears. Only ever grows the pane, and never past half the surface.
     */
    private void ensureComposerRoom() {
        if (sash.isDisposed() || queuePanel == null || queuePanel.isDisposed() || queuePanel.isEmpty()) {
            return;
        }
        final int total = sash.getClientArea().height;
        final int[] weights = sash.getWeights();
        if (total <= 0 || weights.length != 2 || weights[0] + weights[1] <= 0) {
            return;
        }
        final int lower = (int) ((long) total * weights[1] / (weights[0] + weights[1]));
        final int needed = queuePanel.computeSize(SWT.DEFAULT, SWT.DEFAULT).y + MIN_COMPOSER_HEIGHT;
        if (lower >= needed) {
            return;
        }
        // Take at most half the surface, or as much as leaves MIN_HISTORY_HEIGHT of conversation
        // visible, whichever is larger: in a short view half of it is not enough for the queue.
        final int cap = Math.max(total / 2, total - MIN_HISTORY_HEIGHT);
        final int target = Math.min(needed, cap);
        if (target <= lower) {
            return;
        }
        sash.setWeights(new int[] { Math.max(1, total - target), target });
    }

    /**
     * UI thread only: stops draining the queue and keeps its messages. Called before the turn state
     * is cleared on every failure path (server error, failed send, interrupt, session restart), so
     * the next message never leaves on the back of a broken or deliberately stopped turn.
     */
    void pauseQueue(final String reason) {
        if (queuePanel.isDisposed() || queuePanel.isPaused()) { return; }
        queuePanel.setPaused(true, reason);
        if (queuePanel.isEmpty()) { return; }
        // "‖" rather than ⏸: the media-control glyphs fall back to an empty box in the UI font.
        postInfo("‖ Queue paused (" + reason + "): " + queuePanel.size() + " message(s) kept, select \"Resume\" to send them.");
    }

    /** UI thread only: stores exactly one submission until the new thread has an id. */
    private void queueStartupSubmission(final String message) {
        if (!threadStarting || startupPendingMessage != null) {
            return;
        }
        startupPendingMessage = message;
        if (startupPendingPermissions == null) { startupPendingPermissions = selectedPermissions(); }
        startupPendingIdeContext = contextFor(message);
        restoredIdeContext = null;
        startupPendingImages.addAll(attachedImages);
        attachedImages.clear();
        input.setText("");
        refreshAttachments();
        sendButton.setEnabled(false);
        postInfo("Initializing conversation… Your message will be sent automatically.");
    }

    /** UI thread only: sends the queued startup submission once no earlier turn is running. */
    private void sendStartupPendingIfReady() {
        if (threadId == null || turnInProgress || startupPendingMessage == null) {
            return;
        }
        final String message = startupPendingMessage;
        final String ideContext = startupPendingIdeContext;
        final List<String> images = new ArrayList<String>(startupPendingImages);
        startupPendingMessage = null;
        startupPendingIdeContext = null;
        startupPendingImages.clear();
        final QueuedMessage.Permissions permissions = startupPendingPermissions;
        startupPendingPermissions = null;
        sendText(message, ideContext, images, permissions);
    }

    /** UI thread only: restores the queued submission and exposes the existing button as Retry. */
    private void handleThreadStartFailure(final Exception error) {
        threadStarting = false;
        threadStartFailed = true;
        retryShouldSendDraft = startupPendingMessage != null;
        if (startupPendingMessage != null) {
            final String currentDraft = input.getText();
            final String queuedDraft = startupPendingMessage;
            if (currentDraft.isEmpty()) {
                input.setText(queuedDraft);
            } else if (!queuedDraft.isEmpty()) {
                input.setText(queuedDraft + "\n" + currentDraft);
            }
            attachedImages.addAll(0, startupPendingImages);
            startupPendingMessage = null;
            startupPendingIdeContext = null;
            startupPendingImages.clear();
            refreshAttachments();
        }
        input.setEnabled(true);
        attachButton.setEnabled(true);
        sendButton.setText("Retry");
        sendButton.setEnabled(true);
        input.setFocus();
        postInfo("✖ Unable to create the conversation: " + error.getMessage() + "  Your draft was preserved; select Retry to try again.");
    }

    /** UI thread only: retries the failed request while leaving the restored draft untouched. */
    private void retryThreadStart() {
        if (!threadStartFailed || threadStarting) {
            return;
        }
        threadStartFailed = false;
        threadStarting = true;
        final String restoredDraft = input.getText().trim();
        if (retryShouldSendDraft && (!restoredDraft.isEmpty() || !attachedImages.isEmpty())) {
            queueStartupSubmission(restoredDraft);
        }
        if (startupPendingMessage == null) { startupPendingPermissions = null; }
        retryShouldSendDraft = false;
        startNewThread(retryStartParams, retryInitialMessage, retryPlanMode, retryOnThreadStarted);
    }

    /** UI thread only: posts the user bubble and starts a turn with {@code message}. */
    private void sendText(final String message) {
        sendText(message, null);
    }

    /**
     * UI thread only: posts the user bubble showing {@code message} and starts a turn (or steers
     * the running one). When {@code ideContext} is non-null it is appended to the message on the
     * wire (the bubble keeps showing only what the user typed). Any attached images ride along and
     * are cleared.
     */
    private void sendText(final String message, final String ideContext) {
        if (threadId == null) {
            return;
        }
        if (message.isEmpty() && attachedImages.isEmpty()) {
            return;
        }
        final List<String> images = new ArrayList<String>(attachedImages);
        attachedImages.clear();
        refreshAttachments();
        sendText(message, ideContext, images);
    }

    /** UI thread only: starts a turn with an explicit attachment snapshot. */
    private void sendText(final String message, final String ideContext, final List<String> images) {
        sendText(message, ideContext, images, selectedPermissions());
    }

    private void sendText(final String message, final String ideContext, final List<String> images,
            final QueuedMessage.Permissions permissions) {
        if (threadId == null || message.isEmpty() && images.isEmpty()) {
            return;
        }
        if (!session.isConnected() || !threadReady || hasUncertainSubmission()) {
            pauseQueue("connection not ready");
            queuePanel.add(new QueuedMessage(message, ideContext, images, permissions));
            queuePanel.setPaused(true, "connection not ready");
            return;
        }
        final String bubbleText = message.isEmpty() ? "📎 (attachment)" : message;
        removeStartupPreview();
        pendingUserBubble = history.addBubble(ChatBubble.Kind.USER, bubbleText, false);
        history.reflowSoon(null, true);
        showExecutePlanBar(false);
        session.refreshRateLimits();

        final boolean steer = turnInProgress && currentTurnId != null;
        final boolean plan = permissions.mode() == MODE_PLAN && !steer;
        final String model = selectedModelId;
        final ReasoningEffort effort = selectedEffort;
        final int settingsGeneration = modelSettingsGeneration;
        final String settingsCwd = fileSearchRoot;
        final List<Model> settingsCatalog = new ArrayList<>(models);
        String wireText = ideContext == null || ideContext.isEmpty() ? message : message + "\n\n" + ideContext;
        if (plan) {
            wireText = "[Plan mode] Analyze only. Do NOT modify files or SAP objects, and do not call state-changing MCP tools."
                    + " The local sandbox is read-only; external MCP permissions are configured separately." + " Explore the code as much as needed, then produce a detailed implementation plan:"
                    + " numbered steps, files to change, risks, and open questions. Use the plan tool" + " (update_plan) to structure the steps, and end your reply with the full plan in markdown."
                    + " If a key decision is ambiguous, first ask the user with the request_user_input tool"
                    + " (short multiple-choice options) before finalizing the plan."
                    + "\n\n" + wireText;
        }
        final String wireMessage = wireText;
        final String targetThread = threadId;
        final String targetTurn = currentTurnId;
        final org.codexide.codex.CodexHarnessClient sendingClient = session.client();
        final List<InputItem> wireItems = buildInput(wireMessage, images);
        final JSONArray wireArray = new JSONArray();
        for (final InputItem item : wireItems) { wireArray.add(item.toJson()); }
        final SubmissionCard card = new SubmissionCard(new OutgoingSubmission(
                new QueuedMessage(message, ideContext, images, permissions), wireArray, receivedUserItems.keySet(),
                previousUserItem), pendingUserBubble);
        submissions.add(card);
        updateConnectionUi(); notifyStateChanged();
        // Local sandbox policy; external MCP operations have their own approval boundary.
        // Apply the local sandbox/approval policy selected for this turn.
        final SandboxPolicy sandbox = plan ? SandboxPolicy.readOnly() : sandboxForMode(permissions.mode());
        final ApprovalPolicy approval = plan ? ApprovalPolicy.NEVER : permissions.approval();
        final JSONObject outputSchema = steer ? null : nextTurnOutputSchema;
        if (!steer) {
            nextTurnOutputSchema = null;
            currentTurnHasStructuredVerdict = CodeAnalysisReporter.isVerdictSchema(outputSchema);
            currentTurnIsPlan = plan;
            currentTurnAutoApprove = !plan && approval == ApprovalPolicy.NEVER;
            setTurnInProgressOnUi(true);
        }
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (steer) {
                        sendingClient.turns().steer(targetThread, targetTurn, wireItems);
                    } else {
                        // Resolve again before each NEW task: CLI files may have changed and the
                        // thread may still carry a previous explicit model. Never rely on omission
                        // to reset a sticky thread-level override. Steers keep the active model.
                        final CliModelSettings settings = CliModelSettings.resolve(sendingClient, settingsCwd, model, effort, settingsCatalog);
                        asyncExec(() -> {
                            if (settingsGeneration == modelSettingsGeneration && session.client() == sendingClient) {
                                resolvedModelSettings = settings; modelSettingsFailed = false; updateModelLabel();
                            }
                        });
                        final CollaborationMode collaboration = plan ? CollaborationMode.plan(settings.model(), settings.effort())
                                : CollaborationMode.defaultMode(settings.model(), settings.effort());
                        final TurnStartParams params = new TurnStartParams(targetThread);
                        for (final InputItem item : wireItems) {
                            params.addInput(item);
                        }
                        params.model(settings.model());
                        if (settings.effort() != null) { params.effort(settings.effort()); }
                        if (sandbox != null) {
                            params.sandboxPolicy(sandbox);
                        }
                        if (approval != null) {
                            params.approvalPolicy(approval);
                        }
                        if (outputSchema != null) {
                            params.outputSchema(outputSchema);
                        }
                        if (collaboration != null) {
                            params.collaborationMode(collaboration);
                        }
                        final Turn turn = sendingClient.turns().start(params);
                        if (turn == null || turn.id() == null) { throw new org.codexide.codex.rpc.JsonRpcException("No turn acknowledgement", true); }
                        asyncExec(() -> {
                            if (session.client() == sendingClient && session.isConnected() && turnInProgress) {
                                currentTurnId = turn.id();
                                if (stopWhenTurnStarts) { interruptTurn(); }
                            }
                        });
                    }
                    card.submission.accepted();
                    asyncExec(() -> { card.refresh(); updateConnectionUi(); sendQueuedIfReady(); });
                } catch (final Exception ex) {
                    final boolean unknown = !(ex instanceof org.codexide.codex.rpc.JsonRpcException rpc) || rpc.outcomeUnknown();
                    card.submission.failed(unknown);
                    asyncExec(() -> { card.refresh(); updateConnectionUi(); });
                    LOGGER.log(Level.SEVERE, "Unable to send the message", ex);
                    postInfo("✖ Unable to send: " + ex);
                    asyncExec(() -> pauseQueue("the send failed"));
                    if (!steer && card.submission.state() != OutgoingSubmission.State.ACCEPTED) {
                        currentTurnHasStructuredVerdict = false;
                        currentTurnIsPlan = false;
                        asyncExec(new Runnable() {
                            @Override
                            public void run() {
                                // Before clearing the state, otherwise the drain fires on the way out.
                                pauseQueue("the send failed");
                                setTurnInProgressOnUi(false);
                                if (turnStateListener != null) {
                                    turnStateListener.turnFinished(true);
                                }
                            }
                        });
                    }
                }
            }
        });
    }

    /**
     * Builds the input item list: attached images first, then the message text with any skill
     * ({@code $name}) and app-mention ({@code @name}) references pulled out into
     * {@link InputItem#skill}/{@link InputItem#mention} items, in order. The referenced name may
     * contain spaces; the longest known name is matched after each prefix.
     */
    private List<InputItem> buildInput(final String message, final List<String> images) {
        final List<InputItem> items = new ArrayList<InputItem>();
        for (final String path : images) {
            items.add(InputItem.localImage(path));
        }
        if (message != null && !message.isEmpty()) {
            appendTextAndReferences(message, items);
        }
        if (items.isEmpty()) {
            items.add(InputItem.text(""));
        }
        return items;
    }

    /**
     * Scans {@code message} for skill ({@code $name}) and mention ({@code @name}) references and
     * appends them, interleaved with the surrounding text, to {@code items}. A reference is only
     * recognized at a word boundary and when its name matches a cached skill/app/file (names may
     * contain spaces). Skills are cached as {name, path}, apps as {id, name} and files chosen in
     * the completion popup as {absolute path, name}, so a skill becomes {@code skill(name, path)}
     * and a mention {@code mention(name, id-or-path)}.
     */
    private void appendTextAndReferences(final String message, final List<InputItem> items) {
        final StringBuilder text = new StringBuilder();
        final int length = message.length();
        int i = 0;
        while (i < length) {
            final char c = message.charAt(i);
            final boolean atBoundary = i == 0 || Character.isWhitespace(message.charAt(i - 1));
            if (atBoundary && (c == '$' || c == '@')) {
                final boolean skill = c == '$';
                final int nameIndex = skill ? 0 : 1;
                if (!skill && message.startsWith("@{file:", i)) {
                    final int end = message.indexOf('}', i + 2);
                    if (end > i) {
                        final File file = fileReference(message.substring(i + 2, end));
                        if (file != null) {
                            flushText(text, items);
                            items.add(InputItem.mention(file.getName(), file.getPath()));
                            i = end + 1;
                            continue;
                        }
                    }
                }
                final String[] match = longestNameMatch(message, i + 1, skill ? cachedSkills : cachedApps, nameIndex);
                if (match != null) {
                    flushText(text, items);
                    if (skill) {
                        items.add(InputItem.skill(match[0], match[1]));
                    } else {
                        items.add(InputItem.mention(match[1], match[0]));
                    }
                    i += 1 + match[nameIndex].length();
                    continue;
                }
            }
            text.append(c);
            i++;
        }
        flushText(text, items);
    }

    private static File fileReference(final String uri) {
        try {
            return new File(java.net.URI.create(uri));
        } catch (final IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * Longest cached entry whose name (at {@code nameIndex}) appears verbatim in {@code message}
     * starting at {@code start} and ends on a word boundary, or null.
     */
    private static String[] longestNameMatch(final String message, final int start, final List<String[]> cache, final int nameIndex) {
        String[] best = null;
        int bestLength = -1;
        for (final String[] entry : cache) {
            final String name = entry[nameIndex];
            if (name == null || name.isEmpty() || name.length() <= bestLength) {
                continue;
            }
            if (message.regionMatches(start, name, 0, name.length())) {
                final int end = start + name.length();
                if (end == message.length() || Character.isWhitespace(message.charAt(end))) {
                    best = entry;
                    bestLength = name.length();
                }
            }
        }
        return best;
    }

    /** Appends the trimmed accumulated text (if any) as a text item and resets the buffer. */
    private static void flushText(final StringBuilder text, final List<InputItem> items) {
        final String remaining = text.toString().trim();
        if (!remaining.isEmpty()) {
            items.add(InputItem.text(remaining));
        }
        text.setLength(0);
    }

    /**
     * Interrupts the running turn, if any. UI thread only; hosts expose this as their own control
     * (e.g. a view toolbar button) and track availability through {@link TurnStateListener}.
     */
    void interruptIfRequested() { if (stopWhenTurnStarts) { interruptTurn(); } }

    public void interruptTurn() {
        final String targetThread = threadId;
        final String targetTurn = currentTurnId;
        if (targetThread == null) { return; }
        pauseQueue("turn interrupted");
        if (targetTurn == null) {
            if (turnInProgress) { stopWhenTurnStarts = true; postInfo("Stop requested; waiting for the server to identify the turn. Reconnect if it does not respond."); }
            return;
        }
        stopWhenTurnStarts = false;
        final org.codexide.codex.CodexHarnessClient stoppingClient = session.client();
        // Stopping the turn on purpose must not launch the next queued message.
        pauseQueue("turn interrupted");
        session.executeControl(new Runnable() {
            @Override
            public void run() {
                try {
                    stoppingClient.turns().interrupt(targetThread, targetTurn);
                } catch (final Exception ex) {
                    LOGGER.log(Level.WARNING, "Unable to interrupt the turn", ex);
                    postInfo("✖ Stop was not confirmed. Use Reconnect to recover the connection; the task may be incomplete.");
                }
            }
        });
    }

    /**
     * UI thread only. Input stays enabled during a turn so the user can steer it; hosts track the
     * turn state through {@link TurnStateListener} (e.g. to enable their interrupt control).
     */
    void setTurnInProgressOnUi(final boolean inProgress) {
        if (inProgress && (!session.isConnected() || !threadReady)) { return; }
        turnInProgress = inProgress;
        updateModeHint();
        // A completed turn is authoritative even if an idle notification is delayed.
        if (!inProgress) { latestThreadStatus = null; }
        if (!inProgress) {
            stopWhenTurnStarts = false;
            currentTurnAutoApprove = false;
        }
        if (inProgress) {
            // Both diff sources restart with the turn; the tab keeps showing the previous
            // turn's diff until the new turn reports changes.
            serverTurnDiffReceived = false;
            fileChangeDiffsByItemId.clear();
            fallbackDiffTruncated = false;
            if (turnStateListener != null) {
                turnStateListener.turnStarted();
            }
        } else {
            currentTurnId = null;
            for (final SubmissionCard card : List.copyOf(submissions)) {
                if (card.submission.state() == OutgoingSubmission.State.ACCEPTED) {
                    card.refresh();
                    forgetDelivered(card);
                }
            }
            sendStartupPendingIfReady();
            // The startup submission keeps priority: when it fires it re-enters this method with
            // inProgress=true, so the queue drain below simply finds a turn running and waits.
            sendQueuedIfReady();
            if (!input.isDisposed()) {
                input.setFocus();
            }
        }
        updateConnectionUi();
    }

    // ------------------------------------------------------------------
    // Plan / diff / token rendering (UI thread)
    // ------------------------------------------------------------------

    /** UI thread only: renders the Plan tab from a {@code turn/plan/updated} payload. */
    void updatePlan(final JSONObject params) {
        final boolean any = planPanel.update(params) || planPanel.hasDocument();
        planTab.setText(any ? "Plan ●" : "Plan");
    }

    /**
     * UI thread only: replaces the Changes tab content from a {@code turn/diff/updated} payload.
     */
    void updateDiff(final JSONObject params) {
        String diff = params.optString("unifiedDiff", null);
        if (diff == null) {
            diff = params.optString("diff", null);
        }
        if (diff == null) {
            diff = params.optString("patch", null);
        }
        serverTurnDiffReceived = true;
        applyDiff(diff);
    }

    /** UI thread only: sets the Changes tab content (label now, rendering coalesced). */
    private void applyDiff(final String diff) {
        diffTruncated = diff != null && diff.length() > MAX_DIFF_PREVIEW_CHARS;
        currentDiff = diffTruncated ? diff.substring(0, MAX_DIFF_PREVIEW_CHARS) : diff;
        final boolean any = diff != null && !diff.isEmpty();
        changesTab.setText(diffTruncated ? "Changes (large)" : any ? "Changes ●" : "Changes");
        if (topTabs.getSelection() != changesTab) { return; }
        // The rendering (styling the whole diff, or rebuilding the compare viewer) is coalesced:
        // the scheduled run picks up whatever currentDiff holds by then.
        if (diffRenderScheduled) {
            return;
        }
        diffRenderScheduled = true;
        getDisplay().timerExec(DIFF_RENDER_THROTTLE_MS, new Runnable() {
            @Override
            public void run() {
                diffRenderScheduled = false;
                if (!isDisposed() && topTabs.getSelection() == changesTab) { renderDiff(); }
            }
        });
    }

    /**
     * UI thread only: aggregates the per-file diffs carried by a completed {@code fileChange} item
     * into the Changes tab. Fallback only: it stands down as soon as the server sends its own
     * {@code turn/diff/updated} aggregate for the turn.
     */
    private void recordFileChangeDiff(final ThreadItem item) {
        if (serverTurnDiffReceived || fallbackDiffTruncated || !"completed".equals(item.status())) {
            return;
        }
        final JSONArray changes = item.raw().optJSONArray("changes");
        if (changes == null || changes.size() == 0) {
            return;
        }
        final StringBuilder itemDiff = new StringBuilder();
        for (int i = 0; i < changes.size(); i++) {
            final JSONObject change = changes.optJSONObject(i);
            final String diff = change == null ? null : change.optString("diff", null);
            if (diff == null || diff.isEmpty()) {
                continue;
            }
            // Bare hunks get the file headers the diff parsers key on; a diff that already
            // carries them is appended as-is.
            if (!diff.startsWith("diff --git") && !diff.startsWith("--- ")) {
                final String path = change.optString("path", "changes");
                itemDiff.append("--- a/").append(path).append('\n');
                itemDiff.append("+++ b/").append(path).append('\n');
            }
            final int room = MAX_DIFF_PREVIEW_CHARS + 1 - itemDiff.length();
            itemDiff.append(diff, 0, Math.min(diff.length(), Math.max(0, room)));
            if (itemDiff.length() > MAX_DIFF_PREVIEW_CHARS) { break; }
            if (!diff.endsWith("\n")) {
                itemDiff.append('\n');
            }
        }
        if (itemDiff.length() == 0) {
            return;
        }
        fileChangeDiffsByItemId.put(item.id(), itemDiff.toString());
        final StringBuilder aggregate = new StringBuilder();
        for (final String diff : fileChangeDiffsByItemId.values()) {
            final int room = MAX_DIFF_PREVIEW_CHARS + 1 - aggregate.length();
            aggregate.append(diff, 0, Math.min(diff.length(), room));
            if (aggregate.length() > MAX_DIFF_PREVIEW_CHARS) {
                fallbackDiffTruncated = true;
                fileChangeDiffsByItemId.clear();
                break;
            }
        }
        applyDiff(aggregate.toString());
    }

    /** UI thread only: renders {@link #currentDiff} into the Changes tab. */
    private void renderDiff() {
        final String diff = currentDiff;
        final boolean any = diff != null && !diff.isEmpty();
        if (diffViewer != null) {
            if (diffTruncated) { diffViewer.showLargeDiff(); }
            else { diffViewer.setDiff(any ? diff : null); }
        } else if (!diffText.isDisposed()) {
            diffText.setText(any ? diff + (diffTruncated ? "\n[Preview truncated. Open Git diff for the full changes.]" : "") : "");
            if (any && !diffTruncated) {
                applyDiffColors(diff);
            }
        }
    }

    /** UI thread only: colors added/removed/hunk lines of a unified diff. */
    private void applyDiffColors(final String diff) {
        final Display display = getDisplay();
        final List<StyleRange> ranges = new ArrayList<StyleRange>();
        int offset = 0;
        for (final String line : diff.split("\n", -1)) {
            final int length = line.length();
            if (length > 0) {
                final StyleRange range = new StyleRange();
                range.start = offset;
                range.length = length;
                if (line.startsWith("+++") || line.startsWith("---")) {
                    range.foreground = display.getSystemColor(SWT.COLOR_DARK_GRAY);
                } else if (line.startsWith("@@")) {
                    range.foreground = display.getSystemColor(SWT.COLOR_BLUE);
                } else if (line.charAt(0) == '+') {
                    range.foreground = display.getSystemColor(SWT.COLOR_DARK_GREEN);
                } else if (line.charAt(0) == '-') {
                    range.foreground = display.getSystemColor(SWT.COLOR_RED);
                } else {
                    range.length = 0;
                }
                if (range.length > 0) {
                    ranges.add(range);
                }
            }
            offset += length + 1; // account for the split '\n'
        }
        diffText.setStyleRanges(ranges.toArray(new StyleRange[0]));
    }

    /**
     * UI thread only: refreshes the context-window ring (and its token-usage tooltip) from a
     * {@code thread/tokenUsage/updated} payload ({@code tokenUsage.total} = cumulative usage,
     * {@code tokenUsage.last} = last request, {@code modelContextWindow} = window size).
     */
    void updateTokens(final JSONObject params) {
        JSONObject usage = params.optJSONObject("usage");
        if (usage == null) {
            usage = params.optJSONObject("tokenUsage");
        }
        if (usage == null) {
            usage = params;
        }
        JSONObject totals = usage.optJSONObject("total");
        if (totals == null) {
            totals = usage;
        }
        final long input = firstLong(totals, "inputTokens", "input_tokens");
        final long output = firstLong(totals, "outputTokens", "output_tokens");

        // Context fill: tokens still sitting in the window after the last request (reasoning
        // output is not carried over), against the model's context window.
        final JSONObject last = usage.optJSONObject("last");
        long used = -1;
        if (last != null) {
            final long lastTotal = firstLong(last, "totalTokens", "total_tokens");
            final long reasoning = firstLong(last, "reasoningOutputTokens", "reasoning_output_tokens");
            used = Math.max(0L, lastTotal - reasoning);
        }
        final long window = usage.optLong("modelContextWindow", -1L);
        contextUsed = used;
        contextLimit = window;
        final boolean show = window > 0 && used >= 0;
        if (show) {
            // The per-conversation token usage (formerly a separate label) now lives in this
            // tooltip.
            final StringBuilder tip = new StringBuilder("Context: ");
            tip.append(formatCount(used)).append(" / ").append(formatCount(window)).append(" tokens");
            if (input > 0 || output > 0) {
                tip.append('\n').append("Tokens: ").append(formatCount(input)).append(" in / ").append(formatCount(output)).append(" out");
            }
            contextIndicator.setToolTipText(tip.toString());
            contextIndicator.redraw();
        }
        setBottomBarWidgetVisible(contextIndicator, show);
        contextIndicator.getParent().layout(true, true);
    }

    /**
     * Paints the context ring: full gray circle, blue arc = used fraction, clockwise from 12
     * o'clock.
     */
    private void paintContextIndicator(final PaintEvent event) {
        final GridData data = (GridData) contextIndicator.getLayoutData();
        final int size = Math.min(data.widthHint, data.heightHint) - 3;
        event.gc.setAntialias(SWT.ON);
        event.gc.setLineWidth(2);
        event.gc.setForeground(contextRingColor);
        event.gc.drawOval(1, 1, size, size);
        if (contextLimit > 0 && contextUsed > 0) {
            final double fraction = Math.min(1.0, contextUsed / (double) contextLimit);
            final int sweep = Math.max(1, (int) Math.round(360.0 * fraction));
            event.gc.setForeground(contextArcColor);
            event.gc.drawArc(1, 1, size, size, 90, -sweep);
        }
    }

    /**
     * UI thread only: shows the account quota label from a rate-limit snapshot (hidden when none).
     */
    private void updateQuota(final RateLimits limits) {
        if (quotaLabel.isDisposed()) {
            return;
        }
        final JSONObject primary = limits == null ? null : limits.primary();
        final JSONObject secondary = limits == null ? null : limits.secondary();
        final int primaryPercent = usedPercent(primary);
        final int secondaryPercent = usedPercent(secondary);
        final int shown = primaryPercent >= 0 ? primaryPercent : secondaryPercent;
        if (shown < 0) {
            // No quota window in this (possibly sparse) snapshot: keep whatever is shown; the
            // label simply never appears for accounts without a metered quota.
            return;
        }
        quotaLabel.setText(shown + "%");
        if (shown >= 100) {
            quotaLabel.setForeground(getDisplay().getSystemColor(SWT.COLOR_RED));
        } else if (shown >= 90) {
            quotaLabel.setForeground(quotaWarnColor);
        } else {
            // Back to the theme default (black on the standard light theme).
            quotaLabel.setForeground(null);
        }
        final boolean both = primaryPercent >= 0 && secondaryPercent >= 0;
        final StringBuilder details = new StringBuilder();
        if (primaryPercent >= 0) {
            details.append(quotaWindowText(primary, primaryPercent, both));
        }
        if (secondaryPercent >= 0) {
            if (details.length() > 0) {
                details.append('\n');
            }
            details.append(quotaWindowText(secondary, secondaryPercent, both));
        }
        quotaDetails = details.toString();

        if (quotaPopup != null && !quotaPopup.isDisposed() && quotaPopup.isVisible()) {
            quotaPopup.setMessage(quotaDetails);
        }
        setBottomBarWidgetVisible(quotaLabel, true);
        quotaLabel.getParent().layout(true, true);
    }

    /** UI thread only: pops the quota balloon just under the label, on a left click. */
    private void showQuotaPopup() {
        if (quotaDetails == null || quotaLabel.isDisposed()) {
            return;
        }
        if (quotaPopup == null || quotaPopup.isDisposed()) {
            quotaPopup = new ToolTip(getShell(), SWT.BALLOON | SWT.ICON_INFORMATION);
        }
        quotaPopup.setText("Quota used");
        quotaPopup.setMessage(quotaDetails);
        final Rectangle bounds = quotaLabel.getBounds();
        final Point anchor = quotaLabel.getParent().toDisplay(bounds.x + bounds.width / 2, bounds.y);
        quotaPopup.setLocation(anchor);
        quotaPopup.setVisible(true);
    }

    private static int usedPercent(final JSONObject window) {
        return window == null ? -1 : window.optInt("usedPercent", -1);
    }

    /**
     * One tooltip line for a quota window: "42%, resets on January 1, 2026 at 5:05 AM". The
     * window name is only prefixed when several windows are shown, since it carries no information
     * on its own.
     */
    private static String quotaWindowText(final JSONObject window, final int percent, final boolean named) {
        final StringBuilder text = new StringBuilder();
        if (named) {
            text.append(windowLabel(window)).append(": ");
        }
        text.append(percent).append('%');
        final String reset = resetLabel(window);
        if (reset != null) {
            text.append(", resets on ").append(reset);
        }
        return text.toString();
    }

    /** Local date and time of {@code resetsAt} (Unix seconds); {@code null} when unknown. */
    private static String resetLabel(final JSONObject window) {
        final long seconds = firstLong(window, "resetsAt", "resetAt");
        if (seconds <= 0) {
            return null;
        }
        return RESET_FORMAT.format(Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()));
    }

    /** "5h window", "7-day window" from {@code windowDurationMins}; "window" when unknown. */
    private static String windowLabel(final JSONObject window) {
        final long minutes = window.optLong("windowDurationMins", 0L);
        if (minutes <= 0) {
            return "window";
        }
        if (minutes < 60) {
            return minutes + " min window";
        }
        if (minutes < 48 * 60) {
            return Math.round(minutes / 60.0) + "h window";
        }
        return Math.round(minutes / (24.0 * 60.0)) + "-day window";
    }

    /** UI thread only: includes/excludes an optional bottom-bar widget from the layout. */
    private static void setBottomBarWidgetVisible(final Control control, final boolean visible) {
        final GridData data = (GridData) control.getLayoutData();
        if (data.exclude != visible && control.getVisible() == visible) {
            return;
        }
        data.exclude = !visible;
        control.setVisible(visible);
        control.getParent().layout(true, true);
    }

    private static long firstLong(final JSONObject object, final String... keys) {
        for (final String key : keys) {
            final long value = object.optLong(key, -1L);
            if (value >= 0) {
                return value;
            }
        }
        return 0L;
    }

    private static String formatCount(final long value) {
        return String.format("%,d", value);
    }

    // ------------------------------------------------------------------
    // Helpers callable from any thread
    // ------------------------------------------------------------------

    void asyncExec(final Runnable runnable) {
        final Display display = session.display();
        if (display.isDisposed()) {
            return;
        }
        try {
            display.asyncExec(() -> { if (!isDisposed()) { runnable.run(); } });
        } catch (final org.eclipse.swt.SWTException ex) {
            // The workbench can dispose Display between the guard and asyncExec during shutdown.
            if (ex.code != SWT.ERROR_DEVICE_DISPOSED) { throw ex; }
        }
    }

    // ------------------------------------------------------------------
    // ThreadItem rendering (UI thread)
    // ------------------------------------------------------------------

    void handleItemStarted(final ThreadItem item) {
        if (item == null || item.id() == null || archivedItemIds.contains(item.id()) || bubblesById.containsKey(item.id())) {
            return;
        }
        if (item.isType("userMessage")) {
            rememberUserItem(item);
            for (final SubmissionCard card : submissions) {
                if (card.itemId == null && card.submission.matches(item) && !bubblesById.containsKey(item.id())) {
                    card.itemId = item.id(); card.submission.accepted(); card.refresh();
                    bubblesById.put(item.id(), card.bubble);
                    pendingUserBubble = null;
                    forgetDelivered(card);
                    updateConnectionUi();
                    return;
                }
            }
        }
        if (item.isType("reasoning")) {
            reasoningItemIds.add(item.id());
        }
        if (item.isType("commandExecution")) {
            commandOutputItemIds.add(item.id());
        }
        if (item.isType("plan")) {
            planItemIds.add(item.id());
            // A new plan document supersedes the one of the previous plan turn.
            planPanel.clearDocument();
            planTab.setText(planPanel.hasContent() ? "Plan ●" : "Plan");
        }
        bubblesById.put(item.id(), createBubbleFor(item, false));
        history.reflowSoon(null, true);
    }

    void handleItemCompleted(final ThreadItem item) {
        if (item == null || item.id() == null || archivedItemIds.contains(item.id())) {
            return;
        }
        completedItems.add(item.id());
        if (item.isType("fileChange")) { recordFileChangeDiff(item); }
        if (item.isType("userMessage") && !bubblesById.containsKey(item.id())) { handleItemStarted(item); }

        ChatBubble bubble = bubblesById.get(item.id());
        if (bubble == null) {
            bubble = createBubbleFor(item, false);
            bubblesById.put(item.id(), bubble);
            history.reflowSoon(null, true);
        }
        if (bubble.kind() == ChatBubble.Kind.AGENT) {
            if (item.text() != null) {
                bubble.setFinalText(CodeAnalysisReporter.humanReadableReply(item.text()));
            }
        } else if (bubble.kind() == ChatBubble.Kind.INFO) {
            if (item.isType("plan") && item.text() != null) {
                // The completed plan item is authoritative: streamed deltas are
                // not guaranteed to concatenate into the final plan text.
                bubble.ensureInfoStream();
                bubble.setInfoStreamText(item.text());
                planPanel.setDocumentText(item.text());
                planTab.setText("Plan ●");
            }
            if (item.isType("commandExecution")) {
                bubble.setCommandOutput(true);
                final String output = item.raw().optString("aggregatedOutput", "");
                if (!output.isEmpty()) { bubble.ensureInfoStream(); bubble.setInfoStreamText(output); }
            }
            bubble.setInfoStatus(humanStatus(item.status()));
        }
        history.reflowSoon(bubble, true);
        archiveCompletedBubbles();
    }

    private ChatBubble createBubbleFor(final ThreadItem item, boolean reflow) {
        if (item.isType("agentMessage")) {
            return history.addBubble(ChatBubble.Kind.AGENT, messageText(item), reflow);
        }
        if (item.isType("userMessage")) {
            return history.addBubble(ChatBubble.Kind.USER, messageText(item), reflow);
        }
        final ChatBubble bubble = history.addBubble(ChatBubble.Kind.INFO, describeItem(item), reflow);
        if (item.isType("commandExecution")) {
            bubble.setCommandOutput(true);
            final String output = item.raw().optString("aggregatedOutput", "");
            if (!output.isEmpty()) { bubble.ensureInfoStream(); bubble.setInfoStreamText(output); }
        }
        return bubble;
    }

    /**
     * Message text of a user/agent item. Agent messages carry a {@code text} field; stored user
     * messages carry a {@code content} array of {@code {type:"text", text:...}} parts instead.
     */
    private static String messageText(final ThreadItem item) {
        if (item.text() != null) {
            return item.isType("agentMessage") ? CodeAnalysisReporter.humanReadableReply(item.text()) : item.text();
        }
        final JSONArray content = item.raw().optJSONArray("content");
        if (content == null) {
            return "";
        }
        final StringBuilder out = new StringBuilder();
        for (int i = 0; i < content.size(); i++) {
            final JSONObject part = content.optJSONObject(i);
            if (part != null && "text".equals(part.optString("type", null))) {
                final String text = part.optString("text", null);
                if (text != null) {
                    if (out.length() > 0) {
                        out.append('\n');
                    }
                    out.append(text);
                }
            }
        }
        return out.toString();
    }

    private static String describeItem(final ThreadItem item) {
        final JSONObject raw = item.raw();
        final String type = item.type() == null ? "item" : item.type();
        if ("commandExecution".equals(type)) {
            final String command = raw.optString("command", null);
            return "⚙ Command" + (command == null ? "" : ": " + command.replace('\n', ' ').replace('\r', ' '));
        }
        if ("fileChange".equals(type)) {
            final JSONArray array = item.raw().getJSONArray("changes");
            StringBuilder out = new StringBuilder();
            out.append("✏ File change");
            if (array != null && array.size() > 0) {
                out.append(":\n");
                for (int i = 0; i < array.size(); i++) {
                    final JSONObject change = array.optJSONObject(i);
                    if (change != null) {
                        final String path = change.optString("path", null);
                        if (path != null) {
                            out.append("    ");
                            out.append(path);
                            out.append("\n");
                        }
                    }
                }
            }
            return out.toString();
        }
        if ("reasoning".equals(type)) {
            return "💭 Reasoning";
        }
        if ("plan".equals(type)) {
            return "📋 Plan";
        }
        if ("webSearch".equals(type)) {
            final String query = raw.optString("query", null);
            return "🔎 Web search" + (query == null ? "" : ": " + query);
        }
        if ("mcpToolCall".equals(type) || "dynamicToolCall".equals(type) || "collabToolCall".equals(type)) {
            final String tool = item.tool();
            return "🔧 Tool" + (tool == null ? "" : ": " + tool);
        }
        if ("enteredReviewMode".equals(type)) {
            return "🔍 Review mode entered";
        }
        if ("exitedReviewMode".equals(type)) {
            return "🔍 Review mode exited";
        }
        if ("contextCompaction".equals(type)) {
            return "🗜 Context compaction";
        }
        return "• " + type;
    }

    private static String humanStatus(final String status) {
        if (status == null) {
            return null;
        }
        if ("completed".equals(status)) {
            return "done";
        }
        if ("failed".equals(status)) {
            return "failed";
        }
        if ("inProgress".equals(status)) {
            return "in progress";
        }
        return status;
    }

    // ------------------------------------------------------------------
    // Delta buffering: deltas arrive on the reader thread, are accumulated
    // under deltaLock, and applied to bubbles in one UI pass per flush.
    // ------------------------------------------------------------------

    void bufferDelta(final String itemId, final String delta) {
        if (itemId == null || delta == null || delta.isEmpty()) {
            return;
        }
        synchronized (deltaLock) {
            if (pendingDeltaChars >= 4 * ChatBubble.MAX_PREVIEW_CHARS || pendingDeltas.size() >= 128 && !pendingDeltas.containsKey(itemId)) { return; }
            StringBuilder pending = pendingDeltas.get(itemId);
            if (pending == null) {
                pending = new StringBuilder();
                pendingDeltas.put(itemId, pending);
            }
            final int room = Math.min(ChatBubble.MAX_PREVIEW_CHARS - pending.length(),
                    4 * ChatBubble.MAX_PREVIEW_CHARS - pendingDeltaChars);
            if (room > 0) {
                final int accepted = Math.min(room, delta.length());
                pending.append(delta, 0, accepted);
                pendingDeltaChars += accepted;
            }
            if (flushScheduled) {
                return;
            }
            flushScheduled = true;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                flushDeltas();
            }
        });
    }

    /** UI thread only. */
    void flushDeltas() {
        final Map<String, StringBuilder> batch;
        synchronized (deltaLock) {
            flushScheduled = false;
            if (pendingDeltas.isEmpty()) {
                return;
            }
            batch = new LinkedHashMap<String, StringBuilder>(pendingDeltas);
            pendingDeltas.clear();
            pendingDeltaChars = 0;
        }
        // Structural changes (a bubble or its stream widget was created) need a full layout;
        // otherwise the reflows are coalesced and limited to the bubbles that actually grew.
        // Agent bubbles request their own reflow from their throttled markdown render.
        boolean structural = false;
        for (final Map.Entry<String, StringBuilder> entry : batch.entrySet()) {
            final String itemId = entry.getKey();
            if (archivedItemIds.contains(itemId)) { continue; }
            final String deltaText = entry.getValue().toString();
            final boolean isReasoning = reasoningItemIds.contains(itemId);
            final boolean isCommandOutput = commandOutputItemIds.contains(itemId);
            final boolean isPlan = planItemIds.contains(itemId);

            if (isReasoning || isCommandOutput || isPlan) {
                ChatBubble bubble = bubblesById.get(itemId);
                if (bubble == null) {
                    final String desc = isReasoning ? "💭 Reasoning" : isPlan ? "📋 Plan" : "⚙ Command output";
                    bubble = history.addBubble(ChatBubble.Kind.INFO, desc, false);
                    bubblesById.put(itemId, bubble);
                    structural = true;
                }
                if (!bubble.hasInfoStream()) {
                    structural = true;
                }
                if (isCommandOutput) { bubble.setCommandOutput(true); }
                bubble.ensureInfoStream();
                bubble.appendInfoText(deltaText);
                if (isPlan) {
                    // The plan document also lives in the Plan tab (fed by plan items since
                    // collaboration plan mode; the plan tool only reports execution steps).
                    planPanel.appendDocumentDelta(deltaText);
                    planTab.setText("Plan ●");
                }
                if (!structural) {
                    history.reflowSoon(bubble, true);
                }
            } else {
                ChatBubble bubble = bubblesById.get(itemId);
                if (bubble == null) {
                    bubble = history.addBubble(ChatBubble.Kind.AGENT, "", false);
                    bubblesById.put(itemId, bubble);
                    structural = true;
                }
                bubble.appendText(deltaText);
            }
        }

        if (structural) {
            history.reflow(true);
        }
    }

    // ------------------------------------------------------------------
    // Notifications (transport reader thread), filtered on our threadId
    // ------------------------------------------------------------------

    /** Maps a ThreadStatus to a human-readable label for display in the chat. */
    static String threadStatusLabel(final ThreadStatus status) {
        if (status == null) {
            return "";
        }
        final String type = status.type();
        if (type == null) {
            return "";
        }
        if ("idle".equals(type)) {
            return "Idle";
        }
        if ("active".equals(type)) {
            return "Active";
        }
        if ("systemError".equals(type)) {
            return "Error";
        }
        return type;
    }
}

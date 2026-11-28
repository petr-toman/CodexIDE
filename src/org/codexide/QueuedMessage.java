package org.codexide;

import java.util.ArrayList;
import java.util.List;
import org.codexide.codex.model.ApprovalPolicy;

/**
 * One user submission waiting in the message queue: the text, the IDE context captured when it was
 * queued, and a snapshot of the images attached at that moment.
 *
 * <p>
 * The IDE context is captured at enqueue time on purpose: a queued "fix this file" refers to the
 * editor that was active while the user typed it, not to whatever is active minutes later when the
 * message finally starts its turn.
 *
 * <p>
 * The text is mutable so the queue panel can offer an edit action; everything else is fixed. UI
 * thread only.
 */
final class QueuedMessage {

    /** Maximum length of the single-line preview shown in the queue table. */
    private static final int PREVIEW_LENGTH = 90;

    record Permissions(int mode, ApprovalPolicy approval) {
        String label() {
            return ChatModeHelp.LABELS[mode] + (mode == ChatModeHelp.PLAN ? "" : approval == ApprovalPolicy.NEVER ? " / Auto" : " / Ask");
        }
    }

    private String text;
    private final String ideContext;
    private final List<String> images;
    private final Permissions permissions;

    QueuedMessage(final String text, final String ideContext, final List<String> images) {
        this(text, ideContext, images, null);
    }

    QueuedMessage(final String text, final String ideContext, final List<String> images, final Permissions permissions) {
        this.text = text == null ? "" : text;
        this.ideContext = ideContext;
        this.images = images == null ? new ArrayList<String>() : new ArrayList<String>(images);
        this.permissions = permissions;
    }

    String text() {
        return text;
    }

    void setText(final String value) {
        text = value == null ? "" : value;
    }

    String ideContext() {
        return ideContext;
    }

    /** A private copy, safe to hand to the send path (which keeps its own list). */
    List<String> images() {
        return new ArrayList<String>(images);
    }

    Permissions permissions() {
        return permissions;
    }

    int imageCount() {
        return images.size();
    }

    /** Single line shown in the queue table: the first line, truncated, plus the image count. */
    String previewLabel() {
        String preview = text.trim();
        final int newline = preview.indexOf('\n');
        if (newline >= 0) {
            preview = preview.substring(0, newline).trim() + " …";
        }
        if (preview.length() > PREVIEW_LENGTH) {
            preview = preview.substring(0, PREVIEW_LENGTH).trim() + "…";
        }
        if (preview.isEmpty()) {
            preview = "(attachments only)";
        }
        if (!images.isEmpty()) { preview += "   📎" + images.size(); }
        return permissions == null ? preview : preview + "   [" + permissions.label() + "]";
    }
}

package org.codexide;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Display;

/**
 * Fonts used by markdown rendering in {@link ChatBubble}, derived from a base
 * font. Created once per {@link ChatHistoryPanel} and shared by all bubbles;
 * the owner must call {@link #dispose()}.
 */
final class BubbleFonts {

    private final Font bold;
    private final Font italic;
    private final Font boldItalic;
    private final Font code;
    private final Font small;
    private final Font header1;
    private final Font header2;
    private final Font header3;

    BubbleFonts(final Display display, final Font base) {
        final FontData[] baseData = base.getFontData();
        bold = derive(display, baseData, SWT.BOLD, 0, null);
        italic = derive(display, baseData, SWT.ITALIC, 0, null);
        boldItalic = derive(display, baseData, SWT.BOLD | SWT.ITALIC, 0, null);
        small = derive(display, baseData, SWT.NORMAL, -1, null);
        final String platform = SWT.getPlatform();
        code = derive(display, baseData, SWT.NORMAL, 0,
                "cocoa".equals(platform) ? "Menlo" : "win32".equals(platform) ? "Consolas" : "Monospace");
        header1 = derive(display, baseData, SWT.BOLD, 5, null);
        header2 = derive(display, baseData, SWT.BOLD, 3, null);
        header3 = derive(display, baseData, SWT.BOLD, 1, null);
    }

    private static Font derive(final Display display, final FontData[] base,
                               final int style, final int heightDelta, final String faceName) {
        final FontData[] data = new FontData[base.length];
        for (int i = 0; i < base.length; i++) {
            data[i] = new FontData(faceName != null ? faceName : base[i].getName(),
                    Math.max(heightDelta < 0 ? Math.min(9, base[i].getHeight()) : 1, base[i].getHeight() + heightDelta), style);
        }
        return new Font(display, data);
    }

    Font bold() {
        return bold;
    }

    Font italic() {
        return italic;
    }

    Font boldItalic() {
        return boldItalic;
    }

    Font code() {
        return code;
    }

    Font small() { return small; }

    Font header(final int level) {
        if (level == 1) {
            return header1;
        }
        if (level == 2) {
            return header2;
        }
        return header3;
    }

    void dispose() {
        bold.dispose();
        italic.dispose();
        boldItalic.dispose();
        code.dispose();
        small.dispose();
        header1.dispose();
        header2.dispose();
        header3.dispose();
    }
}

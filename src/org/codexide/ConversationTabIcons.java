package org.codexide;

import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageDataProvider;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.widgets.Display;

/**
 * 16x16 icons for {@link ConversationView}, rendered in code (no bundled image files): a chat
 * bubble at rest, {@value #SPINNER_FRAMES} spinner frames while the agent works, the bubble with a
 * green (done) or red x (error) badge while the result has not been looked at yet, plus the
 * toolbar descriptors (conversation list, compact).
 *
 * <p>Icons are rasterized on demand per zoom level through an {@link ImageDataProvider}, so they
 * stay crisp on HiDPI monitors. All images carry a real alpha channel.
 *
 * <p>The software rasterization is slow, so the tab images (base, done, error, spinner frames) are
 * created once and shared by every conversation tab: callers must not dispose them. The plugin
 * activator calls {@link #dispose} at shutdown.
 */
final class ConversationTabIcons {

    /** Logical icon size in points (device pixels at 100% zoom). */
    private static final int SIZE = 16;

    /** Number of frames of the working spinner. */
    static final int SPINNER_FRAMES = 8;

    /** Muted Eclipse-ish blue that reads on both light and dark tab bars. */
    private static final int BUBBLE_COLOR = 0x00b4d8;
    private static final int DONE_COLOR = 0x2EA043;
    private static final int ERROR_COLOR = 0xD73A49;
    private static final int NEW_COLOR = 0xfff6b7;
    private static final int NEW_BORDER_COLOR = 0x432818;

    private static Image baseIcon;
    private static Image doneIcon;
    private static Image errorIcon;
    private static Image[] spinnerIcons;

    private ConversationTabIcons() {
    }

    /** Chat bubble: idle, nothing pending. Shared instance, do not dispose. */
    static synchronized Image base(final Display display) {
        if (baseIcon == null || baseIcon.isDisposed()) {
            baseIcon = render(display, new Painter() {
                @Override
                public void paint(final Canvas canvas) {
                    paintBubble(canvas);
                }
            });
        }
        return baseIcon;
    }

    /**
     * Bubble + green check badge: the turn finished and the tab has not been looked at yet. Shared
     * instance, do not dispose.
     */
    static synchronized Image done(final Display display) {
        if (doneIcon == null || doneIcon.isDisposed()) {
            doneIcon = render(display, new Painter() {
                @Override
                public void paint(final Canvas canvas) {
                    paintBubble(canvas);
                    paintBadge(canvas, DONE_COLOR);
                    canvas.segment(9.7f, 11.6f, 11f, 12.9f, 0.6f, 0xFFFFFF, 1f);
                    canvas.segment(11f, 12.9f, 13.4f, 10.2f, 0.6f, 0xFFFFFF, 1f);
                }
            });
        }
        return doneIcon;
    }

    /**
     * Bubble + red x badge: the turn failed and the tab has not been looked at yet. Shared
     * instance, do not dispose.
     */
    static synchronized Image error(final Display display) {
        if (errorIcon == null || errorIcon.isDisposed()) {
            errorIcon = render(display, new Painter() {
                @Override
                public void paint(final Canvas canvas) {
                    paintBubble(canvas);
                    paintBadge(canvas, ERROR_COLOR);
                    canvas.segment(10.3f, 10.3f, 12.7f, 12.7f, 0.6f, 0xFFFFFF, 1f);
                    canvas.segment(12.7f, 10.3f, 10.3f, 12.7f, 0.6f, 0xFFFFFF, 1f);
                }
            });
        }
        return errorIcon;
    }

    /**
     * The {@value #SPINNER_FRAMES} frames of the working spinner (head turns clockwise). Shared
     * instances, do not dispose.
     */
    static synchronized Image[] spinner(final Display display) {
        if (spinnerIcons == null || spinnerIcons[0].isDisposed()) {
            final Image[] frames = new Image[SPINNER_FRAMES];
            for (int f = 0; f < SPINNER_FRAMES; f++) {
                final int frame = f;
                frames[f] = render(display, new Painter() {
                    @Override
                    public void paint(final Canvas canvas) {
                        for (int k = 0; k < SPINNER_FRAMES; k++) {
                            final double angle = Math.PI * 2 * k / SPINNER_FRAMES - Math.PI / 2;
                            final float cx = (float) (8 + 5.3 * Math.cos(angle));
                            final float cy = (float) (8 + 5.3 * Math.sin(angle));
                            // 0 = head (opaque), 7 = end of the trail (faint).
                            final int tail = ((frame - k) % SPINNER_FRAMES + SPINNER_FRAMES) % SPINNER_FRAMES;
                            canvas.circle(cx, cy, 1.6f, BUBBLE_COLOR, 1f - 0.11f * tail);
                        }
                    }
                });
            }
            spinnerIcons = frames;
        }
        return spinnerIcons;
    }

    /** Disposes the cached icons; called by the plugin activator at shutdown. */
    static synchronized void dispose() {
        for (final Image icon : new Image[] { baseIcon, doneIcon, errorIcon }) {
            if (icon != null && !icon.isDisposed()) {
                icon.dispose();
            }
        }
        if (spinnerIcons != null) {
            for (final Image frame : spinnerIcons) {
                if (frame != null && !frame.isDisposed()) {
                    frame.dispose();
                }
            }
        }
        baseIcon = null;
        doneIcon = null;
        errorIcon = null;
        spinnerIcons = null;
    }

    /** Toolbar icon "new conversation": the same chat bubble as the conversation tab. */
    static ImageDescriptor bubbleDescriptor() {
        return descriptor(new Painter() {
            @Override
            public void paint(final Canvas canvas) {
                paintBubble(canvas);
            }
        });
    }

    /** Toolbar icon "new conversation": the chat bubble with a small yellow "+" badge on top right. */
    static ImageDescriptor newBubbleDescriptor() {
        return descriptor(new Painter() {
            @Override
            public void paint(final Canvas canvas) {
                paintBubble(canvas);
                paintPlusBadge(canvas);
            }
        });
    }

    /** Attachment paperclip, using the same HiDPI renderer as the existing toolbar icons. */
    static ImageDescriptor paperclipDescriptor() {
        return descriptor(canvas -> {
            final float[] points = { 6f,9.5f, 10f,5.5f, 11.5f,5.5f, 12.2f,7f,
                    11.5f,8.4f, 6.8f,13f, 4.5f,13f, 3f,11.5f, 3f,9.5f,
                    9.2f,3.5f, 11.5f,2.5f, 14f,4.5f, 14.5f,7f, 13.2f,9.5f, 7.5f,15f };
            for (int i = 0; i < points.length - 2; i += 2) {
                canvas.segment(points[i], points[i+1], points[i+2], points[i+3], 0.65f, BUBBLE_COLOR, 1f);
            }
        });
    }

    /** Toolbar icon "refresh": open circular arrow turning clockwise. */
    static ImageDescriptor refreshDescriptor() {
        return descriptor(new Painter() {
            @Override
            public void paint(final Canvas canvas) {
                final float cx = 8f;
                final float cy = 8f;
                final float radius = 5.1f;
                // Arc from the upper right round to the upper left, leaving the top open.
                final int steps = 24;
                final double from = Math.toRadians(-35);
                final double to = Math.toRadians(215);
                float px = (float) (cx + radius * Math.cos(from));
                float py = (float) (cy + radius * Math.sin(from));
                for (int i = 1; i <= steps; i++) {
                    final double angle = from + (to - from) * i / steps;
                    final float qx = (float) (cx + radius * Math.cos(angle));
                    final float qy = (float) (cy + radius * Math.sin(angle));
                    canvas.segment(px, py, qx, qy, 0.8f, BUBBLE_COLOR, 1f);
                    px = qx;
                    py = qy;
                }
                // Arrowhead at the upper-left end, pointing clockwise into the gap.
                canvas.segment(5.2f, 6.1f, 4.6f, 3.9f, 0.7f, BUBBLE_COLOR, 1f);
                canvas.segment(2.4f, 4.1f, 4.6f, 3.9f, 0.7f, BUBBLE_COLOR, 1f);
            }
        });
    }

    static ImageDescriptor connectionSpinnerDescriptor(final int frame, final int count) {
        final java.util.Map<Integer, ImageData> cache = new java.util.concurrent.ConcurrentHashMap<>();
        return ImageDescriptor.createFromImageDataProvider(zoom -> cache.computeIfAbsent(zoom, scale -> {
            final Canvas canvas = new Canvas(scale / 100f);
            for (int i = 0; i < count; i++) {
                final double angle = 2 * Math.PI * i / count - Math.PI / 2;
                final int distance = (frame - i + count) % count;
                canvas.circle(8f + 5f * (float) Math.cos(angle), 8f + 5f * (float) Math.sin(angle),
                        1.35f, 0x1672C4, 1f - 0.8f * distance / (count - 1));
            }
            return canvas.toImageData();
        }));
    }

    /** Connection/reconnect arrow with a status badge; logical 16px at every monitor zoom. */
    static ImageDescriptor connectionDescriptor(final CodexConnectionAction.Indicator indicator) {
        return descriptor(canvas -> {
            final int color = switch (indicator) {
                case READY -> DONE_COLOR;
                case ERROR -> ERROR_COLOR;
                case WAITING -> 0xB77900;
                case CONNECTING -> 0x697586;
                default -> 0x1672C4;
            };
            float px = 12.3f, py = 4.6f;
            for (int i = 1; i <= 24; i++) {
                final double angle = Math.toRadians(-38 + 292f * i / 24);
                final float x = 8f + 5.5f * (float) Math.cos(angle);
                final float y = 8f + 5.5f * (float) Math.sin(angle);
                canvas.segment(px, py, x, y, .8f, color, 1f); px = x; py = y;
            }
            canvas.segment(10.2f, 4.4f, 12.7f, 4.8f, .7f, color, 1f);
            canvas.segment(12.7f, 2.2f, 12.7f, 4.8f, .7f, color, 1f);
            canvas.circle(11.8f, 11.6f, 3.8f, color, 1f);
            switch (indicator) {
                case READY -> {
                    canvas.segment(9.7f, 11.6f, 11.1f, 13f, .6f, 0xFFFFFF, 1f);
                    canvas.segment(11.1f, 13f, 13.8f, 10.4f, .6f, 0xFFFFFF, 1f);
                }
                case ERROR -> {
                    canvas.segment(10.3f, 10.1f, 13.3f, 13.1f, .6f, 0xFFFFFF, 1f);
                    canvas.segment(13.3f, 10.1f, 10.3f, 13.1f, .6f, 0xFFFFFF, 1f);
                }
                case WAITING -> {
                    canvas.segment(10.6f, 10f, 10.6f, 13.2f, .6f, 0xFFFFFF, 1f);
                    canvas.segment(13f, 10f, 13f, 13.2f, .6f, 0xFFFFFF, 1f);
                }
                case WORKING -> {
                    canvas.segment(10.8f, 10f, 13f, 11.6f, .6f, 0xFFFFFF, 1f);
                    canvas.segment(13f, 11.6f, 10.8f, 13.2f, .6f, 0xFFFFFF, 1f);
                    canvas.segment(10.8f, 10f, 10.8f, 13.2f, .6f, 0xFFFFFF, 1f);
                }
                default -> {
                    canvas.circle(10.3f, 11.6f, .6f, 0xFFFFFF, 1f);
                    canvas.circle(11.9f, 11.6f, .6f, 0xFFFFFF, 1f);
                    canvas.circle(13.5f, 11.6f, .6f, 0xFFFFFF, 1f);
                }
            }
        });
    }

    /** Toolbar icon "conversation list": three bulleted rows. */
    static ImageDescriptor listDescriptor() {
        return descriptor(new Painter() {
            @Override
            public void paint(final Canvas canvas) {
                for (int row = 0; row < 3; row++) {
                    final float y = 4f + 4f * row;
                    canvas.circle(3.2f, y, 1.1f, BUBBLE_COLOR, 1f);
                    canvas.segment(6.4f, y, 13.6f, y, 0.75f, BUBBLE_COLOR, 1f);
                }
            }
        });
    }

    /** Toolbar icon "rename": a pencil pointing at its lower-left tip. */
    static ImageDescriptor renameDescriptor() {
        return descriptor(new Painter() {
            @Override
            public void paint(final Canvas canvas) {
                // Pencil body running from the lower-left tip up to the upper-right eraser.
                canvas.segment(6f, 10f, 11.8f, 4.2f, 1.3f, BUBBLE_COLOR, 1f);
                // Graphite tip narrowing to a point.
                canvas.segment(4.2f, 11.8f, 6f, 10f, 0.9f, BUBBLE_COLOR, 1f);
                canvas.circle(3.9f, 12.1f, 0.6f, BUBBLE_COLOR, 1f);
            }
        });
    }

    /** Toolbar icon "compact": two arrows squeezing against a middle bar. */
    static ImageDescriptor compactDescriptor() {
        return descriptor(new Painter() {
            @Override
            public void paint(final Canvas canvas) {
                canvas.segment(2.5f, 8f, 13.5f, 8f, 0.8f, BUBBLE_COLOR, 1f);
                // Down arrow above the bar.
                canvas.segment(8f, 1.3f, 8f, 5f, 0.7f, BUBBLE_COLOR, 1f);
                canvas.segment(5.9f, 3.5f, 8f, 5.6f, 0.7f, BUBBLE_COLOR, 1f);
                canvas.segment(10.1f, 3.5f, 8f, 5.6f, 0.7f, BUBBLE_COLOR, 1f);
                // Up arrow below the bar.
                canvas.segment(8f, 14.7f, 8f, 11f, 0.7f, BUBBLE_COLOR, 1f);
                canvas.segment(5.9f, 12.5f, 8f, 10.4f, 0.7f, BUBBLE_COLOR, 1f);
                canvas.segment(10.1f, 12.5f, 8f, 10.4f, 0.7f, BUBBLE_COLOR, 1f);
            }
        });
    }

    /** Filled speech bubble with a small tail and three white "typing" dots. */
    private static void paintBubble(final Canvas canvas) {
        canvas.roundRect(1f, 2f, 15f, 12f, 3f, BUBBLE_COLOR, 1f);
        canvas.segment(4.2f, 11f, 3.2f, 14.2f, 1f, BUBBLE_COLOR, 1f);
        canvas.circle(5f, 7f, 1.1f, 0xFFFFFF, 1f);
        canvas.circle(8f, 7f, 1.1f, 0xFFFFFF, 1f);
        canvas.circle(11f, 7f, 1.1f, 0xFFFFFF, 1f);
    }

    /** Bottom-right status disc, separated from the bubble by a transparent ring. */
    private static void paintBadge(final Canvas canvas, final int color) {
        canvas.erase(11.5f, 11.5f, 5.2f);
        canvas.circle(11.5f, 11.5f, 4.1f, color, 1f);
    }

    /** Yellow "+" with a thin orange outline at the top-right, set off by a transparent ring. */
    private static void paintPlusBadge(final Canvas canvas) {
        final float cx = 12.7f;
        final float cy = 3.3f;
        final float arm = 2.4f;
        canvas.erase(cx, cy, 4f);
        // Orange outline: a slightly thicker plus painted underneath the yellow fill.
        canvas.segment(cx - arm, cy, cx + arm, cy, 1.25f, NEW_BORDER_COLOR, 1f);
        canvas.segment(cx, cy - arm, cx, cy + arm, 1.25f, NEW_BORDER_COLOR, 1f);
        // Yellow fill.
        canvas.segment(cx - arm, cy, cx + arm, cy, 0.85f, NEW_COLOR, 1f);
        canvas.segment(cx, cy - arm, cx, cy + arm, 0.85f, NEW_COLOR, 1f);
    }

    // ------------------------------------------------------------------
    // Rasterizer
    // ------------------------------------------------------------------

    private interface Painter {
        void paint(Canvas canvas);
    }

    private static ImageDescriptor descriptor(final Painter painter) {
        return ImageDescriptor.createFromImageDataProvider(new ImageDataProvider() {
            @Override
            public ImageData getImageData(final int zoom) {
                final Canvas canvas = new Canvas(zoom / 100f);
                painter.paint(canvas);
                return canvas.toImageData();
            }
        });
    }

    private static Image render(final Display display, final Painter painter) {
        return new Image(display, new ImageDataProvider() {
            @Override
            public ImageData getImageData(final int zoom) {
                final Canvas canvas = new Canvas(zoom / 100f);
                painter.paint(canvas);
                return canvas.toImageData();
            }
        });
    }

    /**
     * Tiny RGBA raster with anti-aliased fills ("over" compositing, non-premultiplied). Shape
     * coordinates are logical (16x16 space); the canvas scales them to device pixels.
     */
    private static final class Canvas {

        private final int pixels;
        private final float scale;
        private final float[] red;
        private final float[] green;
        private final float[] blue;
        private final float[] alpha;

        Canvas(final float scale) {
            this.scale = scale;
            this.pixels = Math.max(1, Math.round(SIZE * scale));
            final int count = pixels * pixels;
            red = new float[count];
            green = new float[count];
            blue = new float[count];
            alpha = new float[count];
        }

        /** Anti-aliased filled disc. */
        void circle(final float cx, final float cy, final float radius, final int rgb, final float opacity) {
            for (int y = 0; y < pixels; y++) {
                for (int x = 0; x < pixels; x++) {
                    final float px = (x + 0.5f) / scale;
                    final float py = (y + 0.5f) / scale;
                    final float dist = (float) Math.hypot(px - cx, py - cy) - radius;
                    blend(x, y, rgb, coverage(dist) * opacity);
                }
            }
        }

        /** Anti-aliased filled rectangle from (x0,y0) to (x1,y1) with corner radius {@code r}. */
        void roundRect(final float x0, final float y0, final float x1, final float y1, final float r, final int rgb, final float opacity) {
            final float cx = (x0 + x1) / 2f;
            final float cy = (y0 + y1) / 2f;
            final float hw = (x1 - x0) / 2f - r;
            final float hh = (y1 - y0) / 2f - r;
            for (int y = 0; y < pixels; y++) {
                for (int x = 0; x < pixels; x++) {
                    final float qx = Math.abs((x + 0.5f) / scale - cx) - hw;
                    final float qy = Math.abs((y + 0.5f) / scale - cy) - hh;
                    final float outside = (float) Math.hypot(Math.max(qx, 0f), Math.max(qy, 0f));
                    final float inside = Math.min(Math.max(qx, qy), 0f);
                    blend(x, y, rgb, coverage(outside + inside - r) * opacity);
                }
            }
        }

        /** Anti-aliased capsule (thick line segment) of half-width {@code halfWidth}. */
        void segment(final float ax, final float ay, final float bx, final float by, final float halfWidth, final int rgb, final float opacity) {
            final float dx = bx - ax;
            final float dy = by - ay;
            final float lengthSq = dx * dx + dy * dy;
            for (int y = 0; y < pixels; y++) {
                for (int x = 0; x < pixels; x++) {
                    final float px = (x + 0.5f) / scale;
                    final float py = (y + 0.5f) / scale;
                    float t = lengthSq <= 0f ? 0f : ((px - ax) * dx + (py - ay) * dy) / lengthSq;
                    t = Math.max(0f, Math.min(1f, t));
                    final float dist = (float) Math.hypot(px - (ax + t * dx), py - (ay + t * dy)) - halfWidth;
                    blend(x, y, rgb, coverage(dist) * opacity);
                }
            }
        }

        /** Punches a transparent disc out of what has been painted so far. */
        void erase(final float cx, final float cy, final float radius) {
            for (int y = 0; y < pixels; y++) {
                for (int x = 0; x < pixels; x++) {
                    final float px = (x + 0.5f) / scale;
                    final float py = (y + 0.5f) / scale;
                    final float dist = (float) Math.hypot(px - cx, py - cy) - radius;
                    alpha[y * pixels + x] *= 1f - coverage(dist);
                }
            }
        }

        /** Pixel coverage (0..1) of a shape whose signed logical distance to the edge is {@code dist}. */
        private float coverage(final float dist) {
            final float device = dist * scale;
            if (device <= -0.5f) {
                return 1f;
            }
            if (device >= 0.5f) {
                return 0f;
            }
            return 0.5f - device;
        }

        private void blend(final int x, final int y, final int rgb, final float srcAlpha) {
            if (srcAlpha <= 0f) {
                return;
            }
            final float sr = ((rgb >> 16) & 0xFF) / 255f;
            final float sg = ((rgb >> 8) & 0xFF) / 255f;
            final float sb = (rgb & 0xFF) / 255f;
            final int i = y * pixels + x;
            final float outAlpha = srcAlpha + alpha[i] * (1f - srcAlpha);
            if (outAlpha <= 0f) {
                return;
            }
            final float keep = alpha[i] * (1f - srcAlpha);
            red[i] = (sr * srcAlpha + red[i] * keep) / outAlpha;
            green[i] = (sg * srcAlpha + green[i] * keep) / outAlpha;
            blue[i] = (sb * srcAlpha + blue[i] * keep) / outAlpha;
            alpha[i] = outAlpha;
        }

        ImageData toImageData() {
            final ImageData data = new ImageData(pixels, pixels, 24, new PaletteData(0xFF0000, 0xFF00, 0xFF));
            for (int y = 0; y < pixels; y++) {
                for (int x = 0; x < pixels; x++) {
                    final int i = y * pixels + x;
                    final int pixel = (channel(red[i]) << 16) | (channel(green[i]) << 8) | channel(blue[i]);
                    data.setPixel(x, y, pixel);
                    data.setAlpha(x, y, channel(alpha[i]));
                }
            }
            return data;
        }

        private static int channel(final float value) {
            return Math.max(0, Math.min(255, Math.round(value * 255f)));
        }
    }
}

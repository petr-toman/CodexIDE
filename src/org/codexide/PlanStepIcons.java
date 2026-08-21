package org.codexide;

import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageDataProvider;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.widgets.Display;

/**
 * 16x16 plan icons, rendered in code (no bundled image files): a gray ring for a pending step, a
 * blue disc with a play chevron for the running step, a green disc with a white check for a
 * completed step, and an Eclipse-style "Run" icon (green disc, white play triangle) for the
 * "Execute plan" button. Icons are rasterized per zoom level through an {@link ImageDataProvider},
 * so they stay crisp on HiDPI monitors, and carry a real alpha channel.
 *
 * <p>
 * The software rasterization is slow, so the four images are created once and cached: the plugin
 * activator calls {@link #initialize} at startup and {@link #dispose} at shutdown. The accessors
 * return the shared instances : callers must not dispose them.
 */
public final class PlanStepIcons {

    /** Logical icon size in points (device pixels at 100% zoom). */
    private static final int SIZE = 16;

    /** Colors matching the conversation tab icons (muted blue, GitHub-ish green, neutral gray). */
    private static final int PENDING_COLOR = 0x8B949E;
    private static final int RUNNING_COLOR = 0x4A7EBB;
    private static final int DONE_COLOR = 0x2EA043;

    private static Image pendingIcon;
    private static Image runningIcon;
    private static Image doneIcon;
    private static Image runIcon;

    private PlanStepIcons() {
    }

    /** Creates all icons up front; safe to call more than once. */
    public static synchronized void initialize(final Display display) {
        if (pendingIcon == null || pendingIcon.isDisposed()) {
            pendingIcon = render(display, new Painter() {
                @Override
                public void paint(final Canvas canvas) {
                    canvas.circle(8f, 8f, 5.4f, PENDING_COLOR, 1f);
                    canvas.erase(8f, 8f, 3.8f);
                }
            });
        }
        if (runningIcon == null || runningIcon.isDisposed()) {
            runningIcon = render(display, new Painter() {
                @Override
                public void paint(final Canvas canvas) {
                    canvas.circle(8f, 8f, 5.8f, RUNNING_COLOR, 1f);
                    canvas.segment(6.6f, 5.2f, 9.7f, 8f, 0.8f, 0xFFFFFF, 1f);
                    canvas.segment(9.7f, 8f, 6.6f, 10.8f, 0.8f, 0xFFFFFF, 1f);
                }
            });
        }
        if (doneIcon == null || doneIcon.isDisposed()) {
            doneIcon = render(display, new Painter() {
                @Override
                public void paint(final Canvas canvas) {
                    canvas.circle(8f, 8f, 5.8f, DONE_COLOR, 1f);
                    canvas.segment(5f, 8.4f, 7.1f, 10.4f, 0.8f, 0xFFFFFF, 1f);
                    canvas.segment(7.1f, 10.4f, 11.1f, 6.2f, 0.8f, 0xFFFFFF, 1f);
                }
            });
        }
        if (runIcon == null || runIcon.isDisposed()) {
            runIcon = render(display, new Painter() {
                @Override
                public void paint(final Canvas canvas) {
                    canvas.circle(8f, 8f, 7f, DONE_COLOR, 1f);
                    canvas.triangle(6f, 4.7f, 12f, 8f, 6f, 11.3f, 0xFFFFFF, 1f);
                }
            });
        }
    }

    /** Disposes the cached icons; called by the plugin activator at shutdown. */
    public static synchronized void dispose() {
        for (final Image icon : new Image[] { pendingIcon, runningIcon, doneIcon, runIcon }) {
            if (icon != null && !icon.isDisposed()) {
                icon.dispose();
            }
        }
        pendingIcon = null;
        runningIcon = null;
        doneIcon = null;
        runIcon = null;
    }

    /** Gray ring: the step has not started yet. Shared instance, do not dispose. */
    static synchronized Image pending(final Display display) {
        initialize(display);
        return pendingIcon;
    }

    /** Blue disc with a white play chevron: the step is running. Shared instance, do not dispose. */
    static synchronized Image running(final Display display) {
        initialize(display);
        return runningIcon;
    }

    /** Green disc with a white check: the step is done. Shared instance, do not dispose. */
    static synchronized Image done(final Display display) {
        initialize(display);
        return doneIcon;
    }

    /**
     * Green disc with a white play triangle, like the Eclipse "Run" button. Shared instance, do not
     * dispose.
     */
    static synchronized Image run(final Display display) {
        initialize(display);
        return runIcon;
    }

    // ------------------------------------------------------------------
    // Rasterizer
    // ------------------------------------------------------------------

    private interface Painter {
        void paint(Canvas canvas);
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

        /** Anti-aliased filled triangle with vertices (ax,ay), (bx,by), (cx,cy), given clockwise. */
        void triangle(final float ax, final float ay, final float bx, final float by, final float cx, final float cy, final int rgb, final float opacity) {
            for (int y = 0; y < pixels; y++) {
                for (int x = 0; x < pixels; x++) {
                    final float px = (x + 0.5f) / scale;
                    final float py = (y + 0.5f) / scale;
                    final float d1 = edgeDistance(ax, ay, bx, by, px, py);
                    final float d2 = edgeDistance(bx, by, cx, cy, px, py);
                    final float d3 = edgeDistance(cx, cy, ax, ay, px, py);
                    final float dist = -Math.min(d1, Math.min(d2, d3));
                    blend(x, y, rgb, coverage(dist) * opacity);
                }
            }
        }

        /** Signed distance of (px,py) to the line (a,b): positive on the triangle's inner side. */
        private static float edgeDistance(final float ax, final float ay, final float bx, final float by, final float px, final float py) {
            final float dx = bx - ax;
            final float dy = by - ay;
            final float length = (float) Math.hypot(dx, dy);
            return length <= 0f ? 0f : (dx * (py - ay) - dy * (px - ax)) / length;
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

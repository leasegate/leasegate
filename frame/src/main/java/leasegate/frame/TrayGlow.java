package leasegate.frame;

import java.util.ArrayList;

import javafx.geometry.Point2D;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/// The tray icon in the gate's three states, told apart at a glance at 16 px:
///
/// - LOCKED: the icon greyed out. Nothing is reachable through the gate.
/// - ACTIVE: unlocked, granting per request: full colour with a backlight behind the shape, white on a
///   dark taskbar and the light of the gate's colour on a light one.
/// - OPEN: blanket mode, every request passes: ACTIVE plus a laser running round the edge, `FRAMES`
///   pictures shown `FRAME_MS` apart.
///
/// The cue that carries the state is the same on every icon (grey or colour, still or moving), so it
/// holds for icons that fill their whole square and leave no room for a halo. JavaFX thread only.
public final class TrayGlow {

    public enum State { LOCKED, ACTIVE, OPEN }

    public static final int FRAMES = 12, FRAME_MS = 110;

    /// `icon` scaled to `size` pixels in `state`; `frame` (0..FRAMES-1) places the laser when OPEN.
    public static Image picture(Image icon, int size, String brandColor, State state, boolean dark, int frame) {
        var src = pixels(icon, size);
        var glow = Glow.of(brandColor).core();
        return switch (state) {
            case LOCKED -> image(grey(src, dark), size);
            case ACTIVE -> image(backlit(src, size, glow), size);
            case OPEN -> laser(image(backlit(src, size, glow), size), size, sameHue(src, size, glow, Math.max(2, Math.round(size / 6f))), glow, frame);
        };
    }

    static int[] pixels(Image icon, int size) {
        var img = icon;
        if ((int) img.getWidth() != size || (int) img.getHeight() != size) {
            var c = new Canvas(size, size);
            c.getGraphicsContext2D().setImageSmoothing(true);
            c.getGraphicsContext2D().drawImage(icon, 0, 0, size, size);
            img = snapshot(c);
        }
        var px = new int[size * size];
        img.getPixelReader().getPixels(0, 0, size, size, PixelFormat.getIntArgbInstance(), px, 0, size);
        return px;
    }

    static Image image(int[] argb, int size) {
        var out = new WritableImage(size, size);
        out.getPixelWriter().setPixels(0, 0, size, size, PixelFormat.getIntArgbInstance(), argb, 0, size);
        return out;
    }

    static Image snapshot(Canvas c) {
        var p = new SnapshotParameters();
        p.setFill(Color.TRANSPARENT);
        return c.snapshot(p, null);
    }

    /// Grey, a little faded, still the gate's shape: dark grey would vanish on a dark taskbar, so the
    /// grey is lifted there.
    static int[] grey(int[] src, boolean dark) {
        var out = new int[src.length];
        for (int i = 0; i < src.length; i++) {
            int p = src[i], a = p >>> 24;
            if (a == 0) continue;
            int l = (int) Math.round(0.30 * ((p >> 16) & 255) + 0.59 * ((p >> 8) & 255) + 0.11 * (p & 255));
            l = dark ? 90 + l * 110 / 255 : 70 + l * 120 / 255;
            out[i] = ((a * 3 / 4) << 24) | (l << 16) | (l << 8) | l;
        }
        return out;
    }

    /// A light behind the shape: the silhouette, widened and blurred, in `light`, under the icon.
    static int[] backlit(int[] src, int size, Color light) {
        var a = new float[src.length];
        for (int i = 0; i < a.length; i++) a[i] = (src[i] >>> 24) / 255f;
        int r = Math.max(1, size / 14);
        var halo = blur(dilate(a, size, size, r), size, size, r);
        var out = new int[src.length];
        float lr = (float) light.getRed() * 255, lg = (float) light.getGreen() * 255, lb = (float) light.getBlue() * 255;
        for (int i = 0; i < a.length; i++) {
            int p = src[i];
            float sa = a[i], ha = (float) Math.min(1, halo[i] * 1.6) * (1 - sa);
            float oa = sa + ha;
            if (oa <= 0) continue;
            float or = (((p >> 16) & 255) * sa + lr * ha) / oa, og = (((p >> 8) & 255) * sa + lg * ha) / oa, ob = ((p & 255) * sa + lb * ha) / oa;
            out[i] = (Math.round(Math.min(1, oa) * 255) << 24) | (Math.round(or) << 16) | (Math.round(og) << 8) | Math.round(ob);
        }
        return out;
    }

    /// Two lasers chasing round the edge of the square, opposite each other, in the gate's own colour at
    /// full brightness (blue for a blue gate, red for a red one), turning white only at the very head. A
    /// thin dark edge under the beam keeps it visible where it crosses an icon of the same colour.
    static Image laser(Image base, int s, boolean same, Color glow, int frame) {
        var canvas = new Canvas(s, s);
        var g = canvas.getGraphicsContext2D();
        g.drawImage(base, 0, 0);
        double sw = Math.max(2.5, s / 6.0), inset = sw / 2;
        // Where the icon's own edge is the laser's colour (a red square, a blue shield) the beam becomes a
        // light tint of that colour with a stronger dark edge, so it still stands apart from the body.
        var beamColor = same ? glow.interpolate(Color.WHITE, 0.55) : glow;
        double underAlpha = (same ? 190 : 120) / 255.0;
        var points = outline(inset, s - sw, s / 6.0);
        int n = points.size(), tail = Math.max(3, n * 3 / 10);
        g.setLineCap(StrokeLineCap.ROUND);
        g.setLineJoin(StrokeLineJoin.ROUND);
        for (var pass = 0; pass < 2; pass++) {
            g.setLineWidth(pass == 0 ? sw + Math.max(1.2, s / 14.0) : sw);
            for (int beam = 0; beam < 2; beam++) {
                int head = (int) ((long) frame * n / FRAMES) + beam * n / 2;
                for (int k = tail; k >= 1; k--) {
                    var p0 = points.get(((head - k) % n + n) % n);
                    var p1 = points.get(((head - k + 1) % n + n) % n);
                    double t = 1 - (double) k / tail;   // 0 at the tail's end, 1 at the head
                    if (pass == 0) g.setStroke(Color.color(0, 0, 0, underAlpha * (0.3 + 0.7 * t)));
                    else {
                        var col = beamColor.interpolate(Color.WHITE, 0.85 * t * t * t * t);
                        g.setStroke(Color.color(col.getRed(), col.getGreen(), col.getBlue(), 0.5 + 0.5 * t));
                    }
                    g.strokeLine(p0.getX(), p0.getY(), p1.getX(), p1.getY());
                }
            }
        }
        return snapshot(canvas);
    }

    /// The corner points of a rounded square starting at (`at`, `at`), `side` long, corner radius `r`,
    /// clockwise: the straight edges are the joins between one corner's arc and the next.
    static ArrayList<Point2D> outline(double at, double side, double r) {
        var points = new ArrayList<Point2D>();
        double lo = at + r, hi = at + side - r;
        double[][] corners = {{hi, lo, -90}, {hi, hi, 0}, {lo, hi, 90}, {lo, lo, 180}};
        for (var c : corners)
            for (int i = 0; i <= 4; i++) {
                var angle = Math.toRadians(c[2] + i * 22.5);
                points.add(new Point2D(c[0] + r * Math.cos(angle), c[1] + r * Math.sin(angle)));
            }
        return points;
    }

    /// Whether the icon's coloured pixels near its edge (within `ring` of the border, where the laser
    /// runs) share the laser's hue, so a beam of that colour would vanish into them.
    static boolean sameHue(int[] icon, int size, Color glow, int ring) {
        int near = 0, coloured = 0;
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            if (Math.min(Math.min(x, y), Math.min(size - 1 - x, size - 1 - y)) >= ring) continue;
            int p = icon[y * size + x];
            if ((p >>> 24) < 128) continue;
            var c = Color.rgb((p >> 16) & 255, (p >> 8) & 255, p & 255);
            if (c.getSaturation() < 0.35 || c.getBrightness() < 0.3) continue;
            coloured++;
            var d = Math.abs(c.getHue() - glow.getHue());
            if (Math.min(d, 360 - d) < 40) near++;
        }
        return coloured > 0 && near * 2 > coloured;
    }

    static float[] dilate(float[] a, int w, int h, int r) {
        var out = new float[a.length];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float m = 0;
            for (int dy = -r; dy <= r; dy++) for (int dx = -r; dx <= r; dx++) {
                int xx = x + dx, yy = y + dy;
                if (xx >= 0 && yy >= 0 && xx < w && yy < h && dx * dx + dy * dy <= r * r) m = Math.max(m, a[yy * w + xx]);
            }
            out[y * w + x] = m;
        }
        return out;
    }

    /// Three box passes, close enough to a gaussian at these sizes.
    static float[] blur(float[] a, int w, int h, int r) {
        var t = a.clone();
        for (int pass = 0; pass < 3; pass++) { t = box(t, w, h, r, true); t = box(t, w, h, r, false); }
        return t;
    }

    static float[] box(float[] a, int w, int h, int r, boolean horizontal) {
        var out = new float[a.length];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float s = 0;
            for (int d = -r; d <= r; d++) {
                int xx = horizontal ? x + d : x, yy = horizontal ? y : y + d;
                if (xx >= 0 && yy >= 0 && xx < w && yy < h) s += a[yy * w + xx];
            }
            out[y * w + x] = s / (2 * r + 1);
        }
        return out;
    }

    private TrayGlow() {}
}

package leasegate.frame;

import javafx.geometry.Insets;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;

/// Keeps a window on the screen it opens on, whole, however small that screen (1024x768 with a taskbar
/// leaves about 720 pixels): a GLOW window first gives up its halo margin, then the window is made no
/// larger than the work area and moved fully onto it. What shrinks is the window's middle (see
/// `GateFrame.fitted`), so its buttons stay in view.
final class ScreenFit {

    static void fit(GateFrame f) {
        var s = f.stage;
        var screens = Screen.getScreensForRectangle(s.getX(), s.getY(), Math.max(1, s.getWidth()), Math.max(1, s.getHeight()));
        fit(f, (screens.isEmpty() ? Screen.getPrimary() : screens.getFirst()).getVisualBounds());
    }

    static void fit(GateFrame f, Rectangle2D area) {
        var s = f.stage;
        if (f.haloRoot != null && f.restored == null) {
            var halo = f.haloRoot.getPadding().getTop();
            var cardW = s.getWidth() - 2 * halo;
            var cardH = s.getHeight() - 2 * halo;
            var next = Math.max(0, Math.min(GateFrame.HALO, Math.min(area.getWidth() - cardW, area.getHeight() - cardH) / 2));
            if (next != halo) {
                f.haloRoot.setPadding(new Insets(next));
                s.setWidth(cardW + 2 * next);
                s.setHeight(cardH + 2 * next);
            }
        }
        if (s.getHeight() > area.getHeight()) s.setHeight(area.getHeight());
        if (s.getWidth() > area.getWidth()) s.setWidth(area.getWidth());
        s.setX(clamp(s.getX(), area.getMinX(), area.getMaxX() - s.getWidth()));
        s.setY(clamp(s.getY(), area.getMinY(), area.getMaxY() - s.getHeight()));
    }

    static double clamp(double v, double min, double max) { return Math.max(min, Math.min(v, max)); }

    /// The body of a window that must fit: `middle` scrolls when the screen is too short, `footer` (its
    /// buttons and the lines that go with them) never does.
    static VBox fitted(Region middle, Node... footer) {
        var scroll = new FitScroll(middle);
        var bottom = new VBox(8, footer);
        bottom.setMinHeight(Region.USE_PREF_SIZE);
        var box = new VBox(10, scroll, bottom);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        return box;
    }

    /// Where `node`'s bounds lie on the screen, for a trial.
    static Rectangle2D onScreen(Node node) {
        var b = node.localToScreen(node.getBoundsInLocal());
        return new Rectangle2D(b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight());
    }

    static boolean inside(Stage s, Rectangle2D area) {
        return s.getX() >= area.getMinX() - 0.5 && s.getY() >= area.getMinY() - 0.5
            && s.getX() + s.getWidth() <= area.getMaxX() + 0.5 && s.getY() + s.getHeight() <= area.getMaxY() + 0.5;
    }

    private ScreenFit() {}
}

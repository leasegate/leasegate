package leasegate.frame;

import javafx.geometry.Orientation;
import javafx.scene.layout.Region;

/// The middle of a window that must fit a small screen: as tall as its content wherever there is room,
/// so no scroll bar shows, and the part that gives way, with a scroll bar, when the screen is too short.
/// Its preferred height is the content's at the width it is given (wrapped text included), which a plain
/// ScrollPane does not ask for.
final class FitScroll extends javafx.scene.control.ScrollPane {

    static final double MIN = 90;
    final Region content;

    FitScroll(Region content) {
        super(content);
        this.content = content;
        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        setVbarPolicy(ScrollBarPolicy.AS_NEEDED);
        setFocusTraversable(false);
        // transparent so the window's own background (the trust window's risk tint) shows through; not by
        // setting -fx-background, which the controls inside derive their text colour from (it made text white)
        setStyle("-fx-background-color: transparent; -fx-padding: 0; -fx-background-insets: 0;");
        skinProperty().addListener((o, was, now) -> { if (lookup(".viewport") instanceof Region v) v.setStyle("-fx-background-color: transparent;"); });
    }

    @Override public Orientation getContentBias() { return Orientation.HORIZONTAL; }

    @Override protected double computePrefHeight(double width) {
        var outer = width > 0 ? width : getWidth() > 0 ? getWidth() : -1;
        var w = outer > 0 ? outer - snappedLeftInset() - snappedRightInset() : content.prefWidth(-1);
        return snappedTopInset() + content.prefHeight(w) + snappedBottomInset();
    }

    /// It gives way down to a few lines, or to its whole content when that is shorter.
    @Override protected double computeMinHeight(double width) { return Math.min(MIN, computePrefHeight(width)); }

    @Override protected double computePrefWidth(double height) {
        return snappedLeftInset() + content.prefWidth(-1) + snappedRightInset();
    }
}

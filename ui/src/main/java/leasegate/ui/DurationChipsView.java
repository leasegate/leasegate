package leasegate.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/// The chip row. Chips above the current cap are shown struck through and cannot be reached, so
/// choosing a broader anchor or a wider scope visibly removes the longer durations. A chip within
/// the cap is chosen with the arrow keys or by clicking it; choosing never approves anything, and
/// while the window settles (see Arming) its clicks are swallowed before they reach a chip.
final class DurationChipsView {

    final DurationChips.Chip[] chips;
    final HBox row = new HBox(6);
    final Label capLine = new Label();
    final Map<Integer, Label> chipNodes = new LinkedHashMap<>();
    int cap, selected;
    String capReason = "";
    Runnable onChange = () -> {};

    DurationChipsView(DurationChips.Chip[] chips) {
        this.chips = chips;
        for (var chip : chips) {
            var l = new Label(chip.label());
            l.setOnMouseClicked(e -> { if (e.getButton() == MouseButton.PRIMARY) pick(chip.minutes()); });
            chipNodes.put(chip.minutes(), l);
            row.getChildren().add(l);
        }
        capLine.setStyle("-fx-font-size: 11;");
        render();
    }

    Node node() { return new VBox(4, capLine, row); }

    /// Runs after the human changes the choice, by key or by click; not after `setCap`.
    DurationChipsView onChange(Runnable r) { onChange = r; return this; }

    void setCap(int capMinutes, Integer requested, String reason) {
        cap = capMinutes;
        capReason = reason;
        selected = DurationChips.preselect(chips, capMinutes, requested);
        render();
    }

    void move(boolean right) {
        var enabled = enabledAscending();
        if (enabled.isEmpty()) return;
        var idx = Math.max(0, enabled.indexOf(selected));
        selected = enabled.get(right ? Math.min(idx + 1, enabled.size() - 1) : Math.max(idx - 1, 0));
        render();
        onChange.run();
    }

    /// Chooses the chip of `minutes`, as a click on it does. A chip above the cap, or one that is not
    /// on this row, is refused.
    boolean pick(int minutes) {
        if (minutes > cap || !chipNodes.containsKey(minutes)) return false;
        selected = minutes;
        render();
        onChange.run();
        return true;
    }

    int selectedMinutes() { return selected; }

    /// Why nothing can be approved with the duration as it stands, or null when something can.
    String whyNone() {
        if (selected > 0) return null;
        if (cap <= 0) return "No duration is available here" + (capReason.isEmpty() ? "" : " (" + capReason + ")") + ", so this cannot be approved.";
        return "The cap is " + DurationChips.label(cap) + (capReason.isEmpty() ? "" : ", set by " + capReason) + ", shorter than the shortest choice ("
            + chips[0].label() + "), so this cannot be approved.";
    }

    List<Integer> enabledAscending() {
        var list = new ArrayList<Integer>();
        for (var chip : chips) if (chip.minutes() <= cap) list.add(chip.minutes());
        return list;
    }

    void render() {
        capLine.setText(cap <= 0 ? "duration: none available here"
            : "duration: at most " + DurationChips.label(cap) + (capReason.isEmpty() ? "" : ", set by " + capReason));
        for (var chip : chips) {
            var enabled = chip.minutes() <= cap;
            var l = chipNodes.get(chip.minutes());
            l.setStyle(chip.minutes() == selected ? SELECTED : enabled ? BASE : DISABLED);
            l.setCursor(enabled ? Cursor.HAND : Cursor.DEFAULT);
        }
    }

    static final String
        BASE = "-fx-border-color: #999; -fx-padding: 3 9; -fx-font-size: 11; -fx-background-color: white;",
        SELECTED = BASE + " -fx-background-color: #2e6da8; -fx-text-fill: white; -fx-border-color: #1c4d80;",
        DISABLED = "-fx-border-color: #ddd; -fx-padding: 3 9; -fx-font-size: 11;"
            + " -fx-background-color: #e4e4e4; -fx-text-fill: #aaa; -fx-strikethrough: true;";
}

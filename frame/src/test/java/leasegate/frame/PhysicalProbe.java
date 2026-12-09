package leasegate.frame;

import javafx.application.Platform;
import javafx.scene.control.Label;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.VBox;

/// For a person at a real desktop, once per platform: a small guarded window, open for 40 seconds, that
/// prints where each key and click made in it came from. Keys pressed and clicks made by hand must print
/// DEVICE; a robot's or a script's never reach it and only raise the "ignored" count.
/// java --enable-native-access=ALL-UNNAMED -cp <frame classes and test-classes> leasegate.frame.PhysicalProbe
public final class PhysicalProbe {

    public static void main(String[] args) {
        Platform.startup(() -> {});
        Platform.runLater(() -> {
            var frame = new GateFrame(new Brand("probe", "#2e6da8", GateIcons.leasegate()), "press F2 here, click here");
            var line = new Label("Press F2 and click in this window with your own keyboard and mouse.");
            var scene = frame.scene(new VBox(12, line));
            PhysicalInput.guard(scene);
            scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> say(line, "key " + e.getCode(), PhysicalInput.now(scene), PhysicalInput.ignored(scene)));
            scene.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> say(line, "click", PhysicalInput.now(scene), PhysicalInput.ignored(scene)));
            frame.stage.show();
            var close = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(40));
            close.setOnFinished(e -> { System.out.println("ignored from programs: " + PhysicalInput.ignored(scene)); System.exit(0); });
            close.play();
        });
    }

    static void say(Label line, String what, InputOrigin origin, int ignored) {
        var text = what + ": " + origin + (PhysicalInput.WINDOWS ? " (GetCurrentInputMessageSource " + Integer.toHexString(WinInput.last) + ")" : "") + "; ignored so far " + ignored;
        System.out.println(text);
        line.setText(text);
    }
}

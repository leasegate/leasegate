package leasegate.frame;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.control.Label;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.VBox;

/// PRP 0018: a mouse press on a window's body counts as a key does while the window settles: it is
/// swallowed before it reaches a button, a chip or a row, and it starts the settling again. The band
/// (moving, closing) is left alone. Driven by Arming's own tick, on the FX thread, so nothing depends on
/// how fast an animation runs; the window is built but never shown. Prints PASS or FAIL lines; exit
/// code 1 on any FAIL.
public final class ArmingClicksTrial {

    static int failed;

    public static void main(String[] args) {
        Platform.startup(() -> {});
        Platform.setImplicitExit(false);
        PhysicalInput.source = (e, s) -> InputOrigin.DEVICE;
        var done = new CompletableFuture<Void>();
        Platform.runLater(() -> { try { run(); done.complete(null); } catch (Throwable t) { done.completeExceptionally(t); } });
        done.join();
        System.exit(failed == 0 ? 0 : 1);
    }

    static void run() {
        var hits = new int[1];
        var chip = new Label("1 day");
        chip.setOnMouseClicked(e -> hits[0]++);
        var approve = Parts.button("F2  Approve", Parts.GREEN, () -> hits[0] += 100);
        var line = Parts.line(" ", Parts.AMBER);
        var frame = new GateFrame(new Brand("trialgate", "#2e7d32", GateIcons.leasegate()), "a choice");
        var scene = frame.scene(new VBox(chip, approve, line));
        scene.getRoot().applyCss();
        var arming = new Arming(List.of(approve), line).guard(scene);

        click(chip);
        check("a click on a chip while the window settles is swallowed", hits[0] == 0);
        check("the line says clicks are ignored too", line.getText().contains("clicks"));
        arming.tick();
        check("one second on, the countdown has one second left", arming.left == 1 && !arming.armed);
        click(chip);
        check("a click then starts the countdown again", arming.left == Arming.SECONDS && !arming.armed && approve.isDisabled());
        approve.fire();
        check("Approve does nothing while disabled", hits[0] == 0);
        arming.tick();
        arming.tick();
        check("two quiet seconds later it is armed and Approve is enabled", arming.armed && !approve.isDisabled());
        click(chip);
        check("once armed, a click reaches the chip", hits[0] == 1);
        click(approve);
        check("and a click on Approve acts", hits[0] == 101);

        var band = new VBox(new Label("not under the guard"));
        var other = new Label("plain");
        var bandHits = new int[1];
        other.setOnMouseClicked(e -> bandHits[0]++);
        band.getChildren().add(other);
        var guarded = new VBox(new Label("body"));
        var plain = new Arming(List.of(), new Label()).guardClicks(guarded);
        new VBox(band, guarded);
        click(other);
        check("a node outside the guarded body still gets its clicks while the window settles", bandHits[0] == 1 && !plain.armed);
    }

    static void click(javafx.scene.Node n) {
        for (var type : List.of(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED))
            Event.fireEvent(n, new MouseEvent(type, 5, 5, 5, 5, MouseButton.PRIMARY, 1, false, false, false, false,
                true, false, false, false, false, true, null));
    }

    static void check(String what, boolean ok) {
        if (!ok) failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + what);
    }
}

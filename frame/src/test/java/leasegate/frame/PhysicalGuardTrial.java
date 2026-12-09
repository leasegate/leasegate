package leasegate.frame;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.AccessibleAction;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.input.*;
import javafx.scene.layout.VBox;

import static leasegate.frame.InputOrigin.*;

/// PRP 0019: a guarded window, built but never shown, with the origin of each event set by the trial as
/// the platform would report it. A program's key or click never reaches the window (it is counted and
/// said), nor starts the settling again; a device's does. Typing into a passphrase field is let through
/// and marks the field. A button invoked outside any key or click (UI Automation's Invoke, `fire()`) does
/// nothing, while a click on it does. Unguarded windows are unchanged.
/// java -cp <frame classes and test-classes> leasegate.frame.PhysicalGuardTrial
public final class PhysicalGuardTrial {

    static int failed;
    static InputOrigin origin = DEVICE;

    public static void main(String[] args) {
        Platform.startup(() -> {});
        Platform.setImplicitExit(false);
        PhysicalInput.source = (e, s) -> origin;
        var done = new CompletableFuture<Void>();
        Platform.runLater(() -> { try { run(); done.complete(null); } catch (Throwable t) { done.completeExceptionally(t); } });
        done.join();
        System.out.println(failed == 0 ? "ALL CHECKS PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    static void run() {
        var hits = new int[1];
        var keys = new int[1];
        var approve = Parts.button("F2  Approve", Parts.GREEN, () -> hits[0]++);
        var line = Parts.line(" ", Parts.AMBER);
        var field = new SecretField();
        var frame = new GateFrame(new Brand("trialgate", "#2e7d32", GateIcons.leasegate()), "a choice");
        var scene = frame.scene(new VBox(field, approve, line));
        scene.getRoot().applyCss();
        var arming = new Arming(List.of(approve), line).guard(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> { if (arming.armed && e.getCode() == KeyCode.F2) keys[0]++; });
        check("the window is guarded", PhysicalInput.guarded(scene));
        arming.tick();
        origin = PROGRAM;
        key(scene, KeyCode.F2);
        check("a program's key while settling does not start the countdown again", arming.left == 1);
        arming.tick();
        check("so the window settles as if it had not come", arming.armed);

        key(scene, KeyCode.F2);
        check("a program's F2 never reaches the window", keys[0] == 0 && PhysicalInput.ignored(scene) == 4);
        check("and the window says so", frame.saying() != null && frame.saying().contains("F2") && frame.saying().contains("program"));
        click(approve);
        check("a program's click on Approve does nothing", hits[0] == 0 && PhysicalInput.ignored(scene) == 7);
        origin = DEVICE;
        key(scene, KeyCode.F2);
        check("this computer's own F2 reaches it", keys[0] == 1);
        click(approve);
        check("this computer's own click on Approve acts", hits[0] == 1);
        approve.fire();
        check("Approve invoked outside any key or click (as UI Automation's Invoke does) does nothing", hits[0] == 1);
        approve.executeAccessibleAction(AccessibleAction.FIRE);
        check("nor through the accessibility action", hits[0] == 1);
        check("and the window says why", frame.saying() != null && frame.saying().contains("invoked by a program"));

        field.requestFocus();
        type(scene, field, "ab", DEVICE);
        check("typed by hand: the field knows", field.getText().equals("ab") && field.typedByHand());
        type(scene, field, "c", PROGRAM);
        check("a program may type into the field (password managers, voice typing)", field.getText().equals("abc"));
        check("but the field is then not typed by hand", !field.typedByHand());
        origin = PROGRAM;
        key(scene, KeyCode.ENTER);
        key(scene, KeyCode.ESCAPE);
        key(scene, KeyCode.RIGHT);
        check("a program's Enter, Esc or arrow into the field never reaches the window", PhysicalInput.ignored(scene) == 13);
        field.clear();
        check("emptied, the field starts over", !field.typedByHand() && run(() -> type(scene, field, "x", DEVICE)) && field.typedByHand());
        field.setText("set by code");
        check("text set by code is not typed by hand", !field.typedByHand());

        var plain = new Scene(new VBox());
        var free = Parts.button("Revoke", Parts.RED, () -> hits[0] += 10);
        ((VBox) plain.getRoot()).getChildren().add(free);
        free.fire();
        check("an unguarded window's button still acts when invoked", hits[0] == 11 && !PhysicalInput.guarded(plain));
        origin = DEVICE;
    }

    static boolean run(Runnable r) { r.run(); return true; }

    static void key(Scene scene, KeyCode c) {
        var target = scene.getFocusOwner() != null ? scene.getFocusOwner() : scene.getRoot();
        Event.fireEvent(target, new KeyEvent(KeyEvent.KEY_PRESSED, KeyEvent.CHAR_UNDEFINED, "", c, false, false, false, false));
        Event.fireEvent(target, new KeyEvent(KeyEvent.KEY_RELEASED, KeyEvent.CHAR_UNDEFINED, "", c, false, false, false, false));
    }

    /// Each character as the platform sends it: a key press, the character, a release, all of one origin.
    static void type(Scene scene, SecretField field, String text, InputOrigin o) {
        origin = o;
        var target = field.input();
        for (var ch : text.toCharArray()) {
            var s = String.valueOf(ch);
            var code = KeyCode.getKeyCode(s.toUpperCase());
            Event.fireEvent(target, new KeyEvent(KeyEvent.KEY_PRESSED, KeyEvent.CHAR_UNDEFINED, s, code, false, false, false, false));
            Event.fireEvent(target, new KeyEvent(KeyEvent.KEY_TYPED, s, "", KeyCode.UNDEFINED, false, false, false, false));
            Event.fireEvent(target, new KeyEvent(KeyEvent.KEY_RELEASED, KeyEvent.CHAR_UNDEFINED, s, code, false, false, false, false));
        }
    }

    static void click(javafx.scene.Node n) {
        for (var type : List.of(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED))
            Event.fireEvent(n, new MouseEvent(type, 5, 5, 5, 5, MouseButton.PRIMARY, 1, false, false, false, false,
                type == MouseEvent.MOUSE_PRESSED, false, false, false, false, true, null));
    }

    static void check(String what, boolean ok) {
        if (!ok) failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + what);
    }
}

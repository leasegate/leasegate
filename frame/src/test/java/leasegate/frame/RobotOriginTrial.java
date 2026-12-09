package leasegate.frame;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import javafx.application.Platform;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.VBox;
import javafx.scene.robot.Robot;

/// PRP 0019 on any desktop CI runner: a guarded window is shown and a robot (JavaFX's Robot: SendInput on
/// Windows, CGEventPost on macOS, XTest on Linux) presses F2 into it. Where the platform can tell, the key
/// must be ignored as a program's; where it cannot (Linux), it arrives as UNKNOWN, the documented limit. A
/// key that never arrives (a Mac runner whose Java may not post events) is reported, not failed. Also
/// prints what the presence watcher would read on this platform. Never on a desktop someone is using.
/// java -cp <frame classes and test-classes> leasegate.frame.RobotOriginTrial
public final class RobotOriginTrial {

    public static void main(String[] args) throws Exception {
        Platform.startup(() -> {});
        Platform.setImplicitExit(false);
        var seen = new InputOrigin[1];
        var arrived = new boolean[1];
        var frame = fx(() -> new GateFrame(new Brand("trialgate", "#2e7d32", GateIcons.leasegate()), "origin probe"));
        var scene = fx(() -> {
            var s = frame.scene(new VBox(new Label("a robot presses F2 here")));
            PhysicalInput.guard(s);
            s.addEventFilter(KeyEvent.KEY_PRESSED, e -> { arrived[0] = true; seen[0] = PhysicalInput.now(s); });
            frame.stage.show();
            frame.stage.toFront();
            frame.stage.requestFocus();
            return s;
        });
        Thread.sleep(1500);
        fx(() -> { var r = new Robot(); r.keyPress(KeyCode.F2); r.keyRelease(KeyCode.F2); return null; });
        Thread.sleep(1000);
        var ignored = fx(() -> PhysicalInput.ignored(scene));
        var os = System.getProperty("os.name");
        System.out.println(os + ": verifiable " + PhysicalInput.verifiable() + ", watchable " + PhysicalInput.watchable()
            + "; the robot's F2: ignored " + ignored + ", reached the window " + arrived[0] + " as " + seen[0]);
        if (PhysicalInput.MAC && MacInput.available()) System.out.println("macOS: screen locked " + MacInput.screenLocked() + ", HID idle " + MacInput.idleSeconds() + " s");
        int code;
        if (arrived[0] && seen[0] == InputOrigin.DEVICE) { System.out.println("FAIL: a robot's key was taken for the device's"); code = 1; }
        else if (PhysicalInput.verifiable() && ignored > 0 && !arrived[0]) { System.out.println("PASS: the robot's key was ignored as a program's"); code = 0; }
        else if (!PhysicalInput.verifiable() && arrived[0] && seen[0] == InputOrigin.UNKNOWN) { System.out.println("PASS (documented limit): this platform cannot tell; the key arrived as UNKNOWN"); code = 0; }
        else if (ignored == 0 && !arrived[0]) { System.out.println("INCONCLUSIVE: the robot's key never reached the window"); code = 0; }
        else { System.out.println("FAIL: unexpected outcome"); code = 1; }
        System.exit(code);
    }

    static <T> T fx(Supplier<T> s) {
        var f = new CompletableFuture<T>();
        Platform.runLater(() -> { try { f.complete(s.get()); } catch (Throwable t) { f.completeExceptionally(t); } });
        return f.join();
    }
}

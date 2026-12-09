package leasegate.ui;

import java.time.Duration;

import javafx.application.Platform;
import javafx.scene.robot.Robot;

import leasegate.core.access.PresenceEnd;
import leasegate.frame.PhysicalInput;

import static leasegate.ui.KeyProbe.*;

/// PRP 0019 on a real desktop (a CI runner): presence started by a passphrase typed by hand is watched
/// through the hooks, and input a program sends does not keep it: with an idle limit of 6 s and a robot
/// moving the pointer the whole time, it ends for idle. With `--lock` it then starts again and locks the
/// session (LockWorkStation), which must end it at once; run that last, since the desktop stays locked.
/// A runner has no keyboard or mouse, so that real input keeps it is shown only by PresenceTrial's clock.
/// java -cp <ui test classpath> leasegate.ui.PresenceRunnerTrial [--lock]
public final class PresenceRunnerTrial {

    public static void main(String[] args) throws Exception {
        Platform.startup(() -> {});
        Platform.setImplicitExit(false);
        var gate = MouseChoiceTrial.gate();
        var p = gate.presence().idle(Duration.ofSeconds(6));
        HumanPresence.passphraseTyped(gate, true);
        check("a passphrase typed by hand starts presence, watched from this computer", p.present() && p.watched() == PhysicalInput.watchable());
        var table = InjectedInputTrial.field(null, "leasegate.frame.WinHooks", "TABLE");
        var tickBefore = (int) InjectedInputTrial.field(table, "anyTick");
        var physicalBefore = (long) InjectedInputTrial.field(table, "physicalNanos");
        var start = System.nanoTime();
        while (System.nanoTime() - start < 12_000_000_000L && p.present()) {
            fx(() -> { var r = new Robot(); var at = r.getMousePosition(); r.mouseMove(at.getX() + 7, at.getY() + 5); r.mouseMove(at.getX(), at.getY()); return null; });
            sleep(400);
        }
        var took = (System.nanoTime() - start) / 1_000_000;
        check("the hooks saw the robot's moves", (int) InjectedInputTrial.field(table, "anyTick") != tickBefore);
        check("and did not count them as physical input", (long) InjectedInputTrial.field(table, "physicalNanos") == physicalBefore);
        check("so they did not keep presence: it ended for idle after " + took + " ms (" + p.reason() + ")", p.ended() == PresenceEnd.IDLE && took > 5000 && took < 11_000);
        sleep(2500);
        check("ended, it is no longer watched (the hooks are released)", !(boolean) InjectedInputTrial.call("leasegate.frame.WinHooks", "running"));
        if (args.length > 0 && args[0].equals("--lock")) {
            p.idle(Duration.ofMinutes(30));
            HumanPresence.passphraseTyped(gate, true);
            sleep(2500);
            var locked = new ProcessBuilder("rundll32.exe", "user32.dll,LockWorkStation").start().waitFor();
            for (var i = 0; i < 20 && p.present(); i++) sleep(500);
            check("locking the session ends it at once (" + p.reason() + ", rundll32 exit " + locked + ")", p.ended() == PresenceEnd.LOCKED);
        }
        System.out.println(failures == 0 ? "ALL OK" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}

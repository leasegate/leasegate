package leasegate.ui;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.input.MouseButton;
import javafx.scene.robot.Robot;

import static leasegate.ui.GateWindowsTrial.*;
import static leasegate.ui.KeyProbe.*;

/// PRP 0018 with real windows and the real pointer: the approval and trust windows are shown and clicked
/// where they are on the screen. A click in the first moment is swallowed; once the window has settled a
/// click on a chip chooses that duration and a click on an anchor row chooses that anchor; neither
/// approves. It moves the pointer and takes the focus, so it runs on a CI runner's desktop, never on a
/// desktop someone is working at.
/// java -cp <ui test classpath> leasegate.ui.RealClickTrial [<shot-prefix>]
public final class RealClickTrial {

    public static void main(String[] args) {
        Platform.startup(() -> {});
        TestInput.pretend(leasegate.frame.InputOrigin.DEVICE);
        Platform.setImplicitExit(false);
        var shots = args.length > 0 ? args[0] : null;
        approval(shots);
        trust(shots);
        System.out.println(failures == 0 ? "ALL OK" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    static void approval(String shots) {
        var w = fx(() -> new ApprovalWindow<>(MouseChoiceTrial.request(), MouseChoiceTrial.gate(), RULES, GIT, d -> {}));
        fx(() -> { w.show(); return null; });
        sleep(500);
        clickOn(fx(() -> w.chips.chipNodes.get(60)));
        check("real approval window: a click in the first moment chooses nothing", fx(() -> w.chips.selectedMinutes() == 1440 && !w.decided));
        MouseChoiceTrial.armed(w.arming);
        clickOn(fx(() -> w.chips.chipNodes.get(120)));
        check("real approval window: a click on the 2h chip chooses it, approving nothing", fx(() -> w.chips.selectedMinutes() == 120 && !w.decided));
        clickOn(fx(() -> (Node) w.table.selectable.get(0).getParent().getParent()));
        check("real approval window: a click on the first row chooses that anchor, approving nothing", fx(() -> w.table.selectedHop().orElse(-1) == 0 && !w.decided));
        clickOn(fx(() -> w.chips.chipNodes.get(30)));
        if (shots != null) fx(() -> { shot(shots + "-approval.png"); return null; });
        check("real approval window: then the 30m chip", fx(() -> w.chips.selectedMinutes() == 30 && !w.decided));
        fx(() -> { w.withdraw(); return null; });
    }

    static void trust(String shots) {
        var w = fx(() -> new TrustWindow<>(new leasegate.core.access.TrustApproval.Request<>(MouseChoiceTrial.request().client(),
            MouseChoiceTrial.request().chain().get(1), new Items(java.util.Set.of("example-org/example-repo"), null), "git"),
            MouseChoiceTrial.gate(), RULES, GIT, d -> {}));
        fx(() -> { w.show(); return null; });
        sleep(500);
        clickOn(fx(() -> w.chips.chipNodes.get(1440)));
        check("real trust window: a click in the first moment chooses nothing", fx(() -> w.chips.selectedMinutes() == 480 && !w.decided));
        MouseChoiceTrial.armed(w.arming);
        clickOn(fx(() -> w.chips.chipNodes.get(1440)));
        if (shots != null) fx(() -> { shot(shots + "-trust.png"); return null; });
        check("real trust window: a click on 1 day chooses it and paints the band, approving nothing",
            fx(() -> w.chips.selectedMinutes() == 1440 && w.band.getText().contains("1 day") && !w.decided));
        fx(() -> { w.withdraw(); return null; });
    }

    /// Moves the real pointer to the middle of `n` on the screen and clicks there.
    static void clickOn(Node n) {
        fx(() -> {
            var b = n.localToScreen(n.getBoundsInLocal());
            var robot = new Robot();
            robot.mouseMove(b.getCenterX(), b.getCenterY());
            robot.mouseClick(MouseButton.PRIMARY);
            return null;
        });
        sleep(400);
    }
}

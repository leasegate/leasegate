package leasegate.ui;


import javafx.application.Platform;
import javafx.scene.control.PasswordField;
import javafx.scene.input.KeyCode;
import javafx.scene.robot.Robot;
import javafx.stage.Stage;
import javafx.stage.Window;

import leasegate.core.access.Proof;
import leasegate.frame.InputOrigin;

import static leasegate.ui.KeyProbe.*;

/// On a real Windows desktop (a CI runner: it takes the focus and presses keys): an approval window whose
/// gate asks for presence, nobody present. F2 opens the passphrase prompt, which must come to the front, in
/// front of the approval window, with the keyboard in its passphrase field; Esc there cancels, and the
/// approval window then says, in plain words, that nothing was approved. Keys are a robot's, with the
/// origin pretended to be the device (PhysicalInput itself is InjectedInputTrial's).
/// java -cp <ui test classpath> leasegate.ui.PromptFocusTrial
public final class PromptFocusTrial {

    public static void main(String[] args) {
        Platform.startup(() -> {});
        Platform.setImplicitExit(false);
        TestInput.pretend(InputOrigin.DEVICE);
        var w = fx(() -> new ApprovalWindow<>(MouseChoiceTrial.request(), MouseChoiceTrial.gate(),
            PresenceWindowTrial.rules(Proof.PRESENCE, Proof.PASSPHRASE), GateWindowsTrial.GIT, d -> {}));
        fx(() -> { w.show(); return null; });
        MouseChoiceTrial.armed(w.arming);
        fx(() -> { w.stage.toFront(); w.stage.requestFocus(); return null; });
        sleep(500);
        press(KeyCode.F2);
        Stage prompt = null;
        for (var i = 0; i < 40 && prompt == null; i++) {
            sleep(100);
            prompt = fx(() -> Window.getWindows().stream().filter(x -> x instanceof Stage s && s.isShowing() && s != w.stage
                && s.getTitle() != null && s.getTitle().endsWith("confirm this approval")).map(x -> (Stage) x).findFirst().orElse(null));
        }
        check("F2 opens the passphrase prompt", prompt != null);
        if (prompt != null) {
            var p = prompt;
            sleep(800);
            check("the prompt belongs to the approval window", fx(() -> p.getOwner() == w.stage));
            check("the prompt has the focus", fx(p::isFocused));
            check("the keyboard is in its passphrase field", fx(() -> p.getScene().getFocusOwner() instanceof PasswordField));
            check("it is the foreground window", (boolean) InjectedInputTrial.callScene(fx(p::getScene)));
            check("the approval window is not answered meanwhile", !fx(() -> w.decided));
            press(KeyCode.ESCAPE);
            sleep(800);
            check("Esc cancels the prompt", !fx(p::isShowing));
            check("and the approval window says nothing was approved, and what to do: " + fx(() -> w.refused.getText()),
                fx(() -> w.refused.isVisible() && w.refused.getText().equals("Not approved: the passphrase was not typed. F2 to try again, Esc to refuse.")) && !fx(() -> w.decided));
        }
        fx(() -> { w.withdraw(); return null; });
        System.out.println(failures == 0 ? "ALL OK" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    static void press(KeyCode k) {
        fx(() -> { var r = new Robot(); r.keyPress(k); r.keyRelease(k); return null; });
    }

}

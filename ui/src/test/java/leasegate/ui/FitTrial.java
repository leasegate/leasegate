package leasegate.ui;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Optional;
import java.util.Set;

import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ScrollPane;
import javafx.stage.Screen;
import javafx.stage.Stage;

import leasegate.core.access.*;
import leasegate.core.win.PeerIdentity;
import leasegate.frame.InputOrigin;

import static leasegate.ui.GateWindowsTrial.*;
import static leasegate.ui.KeyProbe.*;

/// PRP 0019: the windows fit a 1024x768 screen with their buttons in view. Without arguments, off screen:
/// the approval and trust windows are laid out at their preferred size (no scroll bar) and then squeezed to
/// 700 pixels, where the middle scrolls and the buttons stay inside. With `--show <shot-prefix>` (a CI
/// runner, whose screen is 1024x768): each window is shown, must lie inside the screen's work area with
/// its Approve button inside it too, and is photographed.
/// java -cp <ui test classpath> leasegate.ui.FitTrial [--show <shot-prefix>]
public final class FitTrial {

    public static void main(String[] args) {
        Platform.startup(() -> {});
        Platform.setImplicitExit(false);
        TestInput.pretend(InputOrigin.DEVICE);
        var show = args.length > 1 && args[0].equals("--show") ? args[1] : null;
        var gate = MouseChoiceTrial.gate();
        var approval = fx(() -> new ApprovalWindow<>(tall(), gate, RULES, GIT, d -> {}));
        var trust = fx(() -> new TrustWindow<>(new TrustApproval.Request<>(PeerIdentity.resolve(ProcessHandle.current().pid()), tall().chain().get(1),
            new Items(Set.of("example-org/example-repo"), null), "git"), gate, RULES, GIT, d -> {}));
        if (show == null) {
            squeeze("approval", fx(approval::build));
            squeeze("trust", fx(trust::build));
        } else {
            shown("approval", approval.stage, () -> approval.show(), show + "-approval.png");
            shown("trust", trust.stage, () -> trust.show(), show + "-trust.png");
            shown("passphrase prompt", null, () -> PassphrasePrompt.confirmOnce(gate, GIT, "confirm this approval", "Type the passphrase to approve: "
                + "nobody has used this computer's keyboard or mouse for 35 min. ".repeat(3)), show + "-prompt.png");
        }
        System.out.println(failures == 0 ? "ALL OK" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    static void squeeze(String name, Scene scene) {
        fx(() -> {
            var root = scene.getRoot();
            root.applyCss();
            var w = root.prefWidth(-1);
            var h = root.prefHeight(w);
            root.resize(w, h);
            root.layout();
            var scroll = (ScrollPane) root.lookup(".scroll-pane");
            check(name + ": at its own size (" + Math.round(w) + "x" + Math.round(h) + ") the middle shows whole, no scroll bar",
                scroll.getViewportBounds().getHeight() + 1 >= ((javafx.scene.layout.Region) scroll.getContent()).getHeight());
            check(name + ": it is taller than a 1024x768 screen's work area leaves, so squeezing it means something", h > 700);
            root.resize(w, 700);
            root.layout();
            var approve = MouseChoiceTrial.button(scene, "F2  Approve");
            var b = approve.localToScene(approve.getBoundsInLocal());
            check(name + ": squeezed to 700, the Approve button is still inside (bottom at " + Math.round(b.getMaxY()) + ")", b.getMaxY() <= 700 && b.getMinY() > 0);
            check(name + ": and the middle scrolls instead", scroll.getViewportBounds().getHeight() + 1 < ((javafx.scene.layout.Region) scroll.getContent()).getHeight());
            return null;
        });
    }

    static void shown(String name, Stage known, Runnable open, String shot) {
        var before = new ArrayList<>(showing());
        Platform.runLater(open);
        Stage stage = known;
        for (var i = 0; i < 50 && (stage == null || !fx(stage::isShowing)); i++) {
            sleep(100);
            if (known == null) stage = showing().stream().filter(x -> !before.contains(x) && x instanceof Stage).map(x -> (Stage) x).findFirst().orElse(null);
        }
        sleep(1200);
        var s = stage;
        var area = fx(() -> Screen.getPrimary().getVisualBounds());
        System.out.println(name + ": screen work area " + area + ", window " + fx(() -> new Rectangle2D(s.getX(), s.getY(), s.getWidth(), s.getHeight())));
        check(name + ": the window lies inside the screen's work area", fx(() -> inside(new Rectangle2D(s.getX(), s.getY(), s.getWidth(), s.getHeight()), area)));
        var button = fx(() -> s.getScene().getRoot().lookupAll(".button").stream()
            .filter(n -> n instanceof javafx.scene.control.Button b && (b.getText().startsWith("F2") || b.getText().startsWith("Enter"))).findFirst().map(Node.class::cast).orElseThrow());
        var b = fx(() -> button.localToScreen(button.getBoundsInLocal()));
        check(name + ": its Approve (or Confirm) button is on the screen", inside(new Rectangle2D(b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight()), area));
        fx(() -> { shot(shot); s.close(); return null; });
        sleep(300);
    }

    static boolean inside(Rectangle2D r, Rectangle2D area) {
        return r.getMinX() >= area.getMinX() - 0.5 && r.getMinY() >= area.getMinY() - 0.5 && r.getMaxX() <= area.getMaxX() + 0.5 && r.getMaxY() <= area.getMaxY() + 0.5;
    }

    /// This process asks, under eight ancestors: a tall window.
    static Approval.Request<Items> tall() {
        var me = PeerIdentity.resolve(ProcessHandle.current().pid());
        var chain = new ArrayList<AncestryNode>();
        chain.add(new AncestryNode(me.pid(), me.imagePath(), me.startInstant(), 0));
        for (var i = 1; i <= 8; i++)
            chain.add(new AncestryNode(900_000_300L + i, "C:\\Apps\\Example\\tool-" + i + ".exe", Optional.of(Instant.now().minus(Duration.ofMinutes(10L * i))), i));
        return new Approval.Request<>(Approval.Kind.ATTESTED, me, chain, new ProcessTree(), new Items(Set.of("example-org/example-repo"), null), "git", null, null);
    }
}

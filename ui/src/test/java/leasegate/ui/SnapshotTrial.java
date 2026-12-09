package leasegate.ui;

import java.io.File;
import java.util.Set;

import javafx.application.Platform;
import javafx.scene.Scene;

import leasegate.core.access.TrustApproval;
import leasegate.core.win.PeerIdentity;
import leasegate.frame.InputOrigin;

import static leasegate.ui.GateWindowsTrial.*;
import static leasegate.ui.KeyProbe.*;

/// Pictures of the approval and trust windows rendered off screen (a scene snapshot: no window is shown,
/// no focus taken), at their own size and squeezed to 700 pixels, to look at the layout.
/// java -cp <ui test classpath> leasegate.ui.SnapshotTrial <folder>
public final class SnapshotTrial {

    public static void main(String[] args) {
        Platform.startup(() -> {});
        Platform.setImplicitExit(false);
        TestInput.pretend(InputOrigin.DEVICE);
        var dir = new File(args[0]);
        dir.mkdirs();
        var gate = MouseChoiceTrial.gate();
        var approval = fx(() -> new ApprovalWindow<>(FitTrial.tall(), gate, RULES, GIT, d -> {}));
        var trust = fx(() -> new TrustWindow<>(new TrustApproval.Request<>(PeerIdentity.resolve(ProcessHandle.current().pid()), FitTrial.tall().chain().get(1),
            new Items(Set.of("example-org/example-repo"), null), "git"), gate, RULES, GIT, d -> {}));
        gate.presence().start();
        gate.presence().watched(true);
        save(fx(approval::build), new File(dir, "approval"));
        save(fx(trust::build), new File(dir, "trust"));
        System.exit(0);
    }

    static void save(Scene scene, File base) {
        fx(() -> {
            var root = scene.getRoot();
            root.applyCss();
            var w = root.prefWidth(-1);
            for (var h : new double[] { root.prefHeight(w), 700 }) {
                root.resize(w, h);
                root.layout();
                var img = root.snapshot(null, null);
                var pr = img.getPixelReader();
                int iw = (int) img.getWidth(), ih = (int) img.getHeight();
                var bi = new java.awt.image.BufferedImage(iw, ih, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < ih; y++) for (int x = 0; x < iw; x++) bi.setRGB(x, y, pr.getArgb(x, y));
                try { javax.imageio.ImageIO.write(bi, "png", new File(base + "-" + (int) h + ".png")); } catch (Exception e) { throw new RuntimeException(e); }
            }
            return null;
        });
    }
}

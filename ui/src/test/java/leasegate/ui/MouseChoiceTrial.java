package leasegate.ui;

import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.input.*;
import javafx.scene.layout.HBox;

import leasegate.core.access.*;
import leasegate.core.win.PeerIdentity;

import static leasegate.ui.GateWindowsTrial.*;
import static leasegate.ui.KeyProbe.*;

/// PRP 0018: every choice that moves with the keyboard can be made with the mouse too -- a duration
/// chip, an anchor row -- and choosing never approves. Clicks, like keys, are swallowed while the window
/// settles and each one starts the settling again; the Approve button stays disabled meanwhile. The
/// windows are built and wired but never shown: the mouse events go into their own dispatch chains, so
/// nothing appears on the desktop and no focus is taken.
/// java -cp <ui test classpath> leasegate.ui.MouseChoiceTrial
public final class MouseChoiceTrial {

    public static void main(String[] args) throws Exception {
        Platform.startup(() -> {});
        TestInput.pretend(leasegate.frame.InputOrigin.DEVICE);
        Platform.setImplicitExit(false);
        fx(() -> { chips(); return null; });
        approvalWindow();
        trustWindow();
        System.out.println(failures == 0 ? "ALL OK" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    static void chips() {
        var changed = new int[1];
        var v = new DurationChipsView(DurationChips.ATTESTED).onChange(() -> changed[0]++);
        v.setCap(120, null, "a test");
        check("chips: preselected is the longest within the cap", v.selectedMinutes() == 120);
        click(v.chipNodes.get(30));
        check("chips: a click on an enabled chip selects it and says so", v.selectedMinutes() == 30 && changed[0] == 1);
        click(v.chipNodes.get(480));
        check("chips: a click on a struck-through chip changes nothing", v.selectedMinutes() == 30 && changed[0] == 1);
        click(v.chipNodes.get(60), MouseButton.SECONDARY);
        check("chips: a right click chooses nothing", v.selectedMinutes() == 30);
        check("chips: a hand over the chips that can be chosen, none over the struck-through ones",
            v.chipNodes.get(120).getCursor() == Cursor.HAND && v.chipNodes.get(240).getCursor() == Cursor.DEFAULT);
        v.move(true);
        check("chips: the arrow keys still move, on from the clicked chip", v.selectedMinutes() == 60 && changed[0] == 2);
        v.setCap(15, null, "a narrower anchor");
        click(v.chipNodes.get(60));
        check("chips: once the cap drops, a chip it struck out cannot be clicked", v.selectedMinutes() == 15);
    }

    static void approvalWindow() throws Exception {
        var decision = new Object[1];
        var w = fx(() -> new ApprovalWindow<>(request(), gate(), longNeedsPass(), GIT, d -> decision[0] = d));
        var scene = fx(() -> {
            var s = w.build();
            s.getRoot().applyCss();
            var approve = button(s, "F2  Approve");
            check("approval: a fresh window is not armed and its Approve button is disabled", !w.arming.armed && approve.isDisabled());
            check("approval: the suggested anchor is the long-lived app, with the longest duration", w.table.selectedHop().orElse(-1) == 1 && w.chips.selectedMinutes() == 1440);
            check("approval: the passphrase line names the long duration", w.passNeed.isVisible() && w.passNeed.getText().contains("1 day"));
            click(w.chips.chipNodes.get(60));
            click(approve);
            click(approve);
            check("approval: while it settles, a chip click is swallowed and Approve does nothing", w.chips.selectedMinutes() == 1440 && !w.decided);
            return s;
        });
        var approve = button(scene, "F2  Approve");
        armed(w.arming);
        fx(() -> {
            check("approval: once settled it is armed and Approve is enabled", w.arming.armed && !approve.isDisabled());
            click(w.chips.chipNodes.get(120));
            check("approval: a click on a chip selects it and approves nothing", w.chips.selectedMinutes() == 120 && !w.decided);
            check("approval: 2h needs no passphrase here, so the line goes", !w.passNeed.isVisible());
            var row = (HBox) w.table.selectable.get(0).getParent().getParent();
            check("approval: a hand over a selectable anchor row", row.getCursor() == Cursor.HAND);
            click(((HBox) row.getChildren().get(1)).getChildren().getFirst());
            check("approval: a click on the row's name selects that anchor and approves nothing", w.table.selectedHop().orElse(-1) == 0 && !w.decided);
            click(w.chips.chipNodes.get(30));
            key(scene, KeyCode.RIGHT);
            check("approval: the arrow keys still move the duration", w.chips.selectedMinutes() == 60);
            key(scene, KeyCode.UP);
            check("approval: and the anchor", w.table.selectedHop().orElse(-1) == 0);
            click(approve);
            var d = decision[0] instanceof Optional<?> o ? o.orElse(null) : null;
            check("approval: Approve, clicked once armed, grants what was chosen with the mouse",
                w.decided && d instanceof Approval.Decision<?> a && a.durationMinutes() == 60 && a.anchor().pid() == ProcessHandle.current().pid());
            return null;
        });
    }

    static void trustWindow() throws Exception {
        var decision = new Object[1];
        var w = fx(() -> new TrustWindow<>(new TrustApproval.Request<>(PeerIdentity.resolve(ProcessHandle.current().pid()), request().chain().get(1),
            new Items(Set.of("example-org/example-repo"), null), "git"), gate(), RULES, GIT, d -> decision[0] = d));
        var scene = fx(() -> {
            var s = w.build();
            s.getRoot().applyCss();
            key(s, KeyCode.RIGHT);
            key(s, KeyCode.ESCAPE);
            check("trust: while it settles, an arrow moves nothing and Esc denies nothing", w.chips.selectedMinutes() == 480 && !w.decided);
            return s;
        });
        armed(w.arming);
        fx(() -> {
            click(w.chips.chipNodes.get(1440));
            check("trust: a click on a chip selects it, repaints the band and approves nothing",
                w.chips.selectedMinutes() == 1440 && w.band.getText().contains("1 day") && !w.decided);
            w.passphrase.setText("trial1");
            click(button(scene, "F2  Approve"));
            check("trust: Approve with the passphrase grants the clicked duration",
                w.decided && decision[0] instanceof Optional<?> o && o.orElse(null) instanceof TrustApproval.Decision<?> t && t.minutes() == 1440);
            return null;
        });
    }

    /// This process as the client, an app started an hour ago above it, and the desktop.
    static Approval.Request<Items> request() {
        var me = PeerIdentity.resolve(ProcessHandle.current().pid());
        var chain = List.of(new AncestryNode(me.pid(), me.imagePath(), me.startInstant(), 0),
            new AncestryNode(900_000_201L, "C:\\Apps\\Example\\example.exe", Optional.of(Instant.now().minus(Duration.ofHours(1))), 1),
            new AncestryNode(900_000_202L, "C:\\Windows\\explorer.exe", Optional.of(Instant.now().minus(Duration.ofDays(2))), 40));
        return new Approval.Request<>(Approval.Kind.ATTESTED, me, chain, new ProcessTree(), new Items(Set.of("example-org/example-repo"), null), "git", null, null);
    }

    static PassphraseGate gate() {
        try {
            var g = new PassphraseGate(Files.createTempDirectory("lg").resolve("p.json"));
            g.setInitialPassphrase("trial1");
            return g;
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    /// RULES, with the passphrase asked only for more than two hours.
    static LeaseRules<Items> longNeedsPass() {
        return new LeaseRules<>() {
            @Override public String product() { return RULES.product(); }
            @Override public int keyedMaxMinutes(Items s) { return RULES.keyedMaxMinutes(s); }
            @Override public boolean needsPassphrase(Items s) { return false; }
            @Override public boolean needsPassphrase(Items s, int minutes) { return minutes > 120; }
            @Override public List<ScopeLine> describe(Items s) { return RULES.describe(s); }
            @Override public ScopeLine summary(Items s) { return RULES.summary(s); }
            @Override public void writeScope(com.fasterxml.jackson.databind.node.ObjectNode n, Items s) {}
            @Override public Items readScope(com.fasterxml.jackson.databind.JsonNode n) { return RULES.readScope(n); }
            @Override public Items stored(Items s) { return RULES.stored(s); }
        };
    }

    /// Waits for the window to settle. Off screen JavaFX runs its animations at an uneven pace (a two-second
    /// countdown took from 1.5 to 6 s here), so the trial waits for the state rather than for a time; the
    /// countdown itself is checked tick by tick in frame's ArmingClicksTrial.
    static void armed(leasegate.frame.Arming a) {
        for (var i = 0; i < 300 && !fx(() -> a.armed); i++) sleep(50);
        check("the window settles", fx(() -> a.armed));
    }

    static Button button(Scene scene, String text) {
        return fx(() -> scene.getRoot().lookupAll(".button").stream().filter(n -> n instanceof Button b && text.equals(b.getText()))
            .map(Button.class::cast).findFirst().orElseThrow());
    }

    static void click(Node n) { click(n, MouseButton.PRIMARY); }

    static void click(Node n, MouseButton b) {
        for (var type : List.of(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED))
            Event.fireEvent(n, new MouseEvent(type, 5, 5, 5, 5, b, 1, false, false, false, false,
                b == MouseButton.PRIMARY, false, b == MouseButton.SECONDARY, false, false, true, null));
    }

    static void key(Scene scene, KeyCode c) {
        Event.fireEvent(scene.getRoot(), new KeyEvent(KeyEvent.KEY_PRESSED, KeyEvent.CHAR_UNDEFINED, "", c, false, false, false, false));
    }
}

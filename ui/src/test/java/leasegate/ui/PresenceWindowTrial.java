package leasegate.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;

import leasegate.core.access.*;
import leasegate.core.win.PeerIdentity;
import leasegate.frame.InputOrigin;
import leasegate.frame.PhysicalInput;

import static leasegate.ui.GateWindowsTrial.*;
import static leasegate.ui.KeyProbe.*;
import static leasegate.ui.MouseChoiceTrial.*;

/// PRP 0019: the approval and trust windows with a gate whose proof is PRESENCE. Not present: the line
/// says why in plain words and F2 asks the passphrase; the passphrase given, it approves. Present: the line
/// says until when, and F2 alone approves. Ended (a lock): back to the passphrase. A program's F2 asks
/// nothing and approves nothing; Approve invoked outside a key or click does nothing. The windows are built
/// but never shown, and the passphrase prompt is a stand-in, so nothing appears on the desktop and no hook
/// is installed here (HumanPresence's watching is tried on a runner, in PresenceRunnerTrial).
/// java -cp <ui test classpath> leasegate.ui.PresenceWindowTrial
public final class PresenceWindowTrial {

    public static void main(String[] args) {
        Platform.startup(() -> {});
        Platform.setImplicitExit(false);
        TestInput.pretend(InputOrigin.DEVICE);
        approval();
        trust();
        System.out.println(failures == 0 ? "ALL OK" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    static void approval() {
        var gate = gate();
        var asked = new ArrayList<String>();
        var answer = new boolean[] { false };
        var decision = new Object[1];
        var w = window(gate, asked, answer, decision);
        fx(() -> {
            check("approval, not present: the line says F2 asks for the passphrase, and why",
                w.passNeed.isVisible() && w.passNeed.getText().equals("F2 asks for your passphrase: it has not been typed since gitgate started."));
            key(w.stage.getScene(), KeyCode.F2);
            check("F2 opens the passphrase prompt, which says why", asked.size() == 1 && asked.getFirst().startsWith("Type the passphrase to approve: it has not been typed"));
            check("cancelled, nothing is approved", !w.decided);
            check("and the window says so in plain words", w.refused.isVisible()
                && w.refused.getText().equals("Not approved: the passphrase was not typed. F2 to try again, Esc to refuse."));
            MouseChoiceTrial.click(w.chips.chipNodes.get(30));
            check("choosing again takes that line away", !w.refused.isVisible());
            TestInput.pretend(InputOrigin.PROGRAM);
            key(w.stage.getScene(), KeyCode.F2);
            check("a program's F2 asks nothing and approves nothing", asked.size() == 1 && !w.decided && PhysicalInput.ignored(w.stage.getScene()) == 1);
            TestInput.pretend(InputOrigin.DEVICE);
            answer[0] = true;
            key(w.stage.getScene(), KeyCode.F2);
            check("the passphrase given, F2 approves", asked.size() == 2 && w.decided && decision[0] instanceof Optional<?> o && o.isPresent());
            return null;
        });

        gate.presence().start();
        gate.presence().watched(true);
        var w2 = window(gate, asked, answer, decision);
        fx(() -> {
            check("present: the line says until when, in green", w2.passNeed.getText().startsWith("You typed your passphrase 0 min ago: F2 approves until ")
                && w2.passNeed.getText().endsWith("or until this computer locks, sleeps or goes unused for 30 min.") && w2.passNeed.getStyle().contains(ApprovalParts.GREEN));
            button(w2.stage.getScene(), "F2  Approve").fire();
            check("present: Approve invoked by a program (accessibility) still does nothing", !w2.decided && asked.size() == 2);
            key(w2.stage.getScene(), KeyCode.F2);
            check("present: F2 alone approves, no passphrase asked", w2.decided && asked.size() == 2);
            return null;
        });

        gate.presence().end(PresenceEnd.LOCKED);
        answer[0] = false;
        var w3 = window(gate, asked, answer, decision);
        fx(() -> {
            check("after a lock: the line says the session was locked", w3.passNeed.getText().startsWith("F2 asks for your passphrase: the session was locked at "));
            key(w3.stage.getScene(), KeyCode.F2);
            check("after a lock: F2 asks the passphrase again", asked.size() == 3 && !w3.decided);
            w3.withdraw();
            return null;
        });
    }

    static void trust() {
        var gate = gate();
        var decision = new Object[1];
        var w = fx(() -> new TrustWindow<>(new TrustApproval.Request<>(PeerIdentity.resolve(ProcessHandle.current().pid()), request().chain().get(1),
            new Items(Set.of("example-org/example-repo"), null), "git"), gate, rules(Proof.KEY, Proof.PRESENCE), GIT, d -> decision[0] = d));
        var scene = fx(() -> { var s = w.build(); s.getRoot().applyCss(); return s; });
        armed(w.arming);
        fx(() -> {
            check("trust, not present: the line says F2 asks for the passphrase", w.proofLine.getText().startsWith("F2 asks for your passphrase"));
            key(scene, KeyCode.F2);
            check("trust, not present: F2 without the passphrase approves nothing", !w.decided && w.error.getText().equals("type the passphrase first"));
            gate.presence().start();
        gate.presence().watched(true);
            w.paint();
            check("trust, present: the line says F2 approves without it", w.proofLine.getText().startsWith("You typed your passphrase"));
            key(scene, KeyCode.F2);
            check("trust, present: F2 alone trusts", w.decided && decision[0] instanceof Optional<?> o && o.isPresent());
            return null;
        });
    }

    static ApprovalWindow<Items> window(PassphraseGate gate, List<String> asked, boolean[] answer, Object[] decision) {
        var w = fx(() -> new ApprovalWindow<>(request(), gate, rules(Proof.PRESENCE, Proof.PASSPHRASE), GIT, d -> decision[0] = d));
        fx(() -> {
            w.ask = (subtitle, message) -> { asked.add(message); if (answer[0]) gate.presence().start(); return answer[0]; };
            w.build().getRoot().applyCss();
            return null;
        });
        armed(w.arming);
        return w;
    }

    static LeaseRules<Items> rules(Proof approval, Proof trust) {
        return new LeaseRules<>() {
            @Override public String product() { return RULES.product(); }
            @Override public int keyedMaxMinutes(Items s) { return RULES.keyedMaxMinutes(s); }
            @Override public Proof proof(Items s, int minutes) { return approval; }
            @Override public Proof trustProof(Items s, int minutes) { return trust; }
            @Override public List<ScopeLine> describe(Items s) { return RULES.describe(s); }
            @Override public ScopeLine summary(Items s) { return RULES.summary(s); }
            @Override public void writeScope(com.fasterxml.jackson.databind.node.ObjectNode n, Items s) {}
            @Override public Items readScope(com.fasterxml.jackson.databind.JsonNode n) { return RULES.readScope(n); }
            @Override public Items stored(Items s) { return RULES.stored(s); }
        };
    }

    static void key(Scene scene, KeyCode c) { MouseChoiceTrial.key(scene, c); }
}

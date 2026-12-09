package leasegate.ui;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import leasegate.frame.*;
import leasegate.core.ProcInfo;
import leasegate.core.access.*;

/// One process, and everything it starts, trusted for hours. The whole window takes the colour of
/// the risk -- green, amber or red -- and changes it as the duration is changed, so how much is
/// being handed over is seen before anything is read. Approving needs the passphrase, typed into
/// the box, unless the gate's `LeaseRules.trustProof` lets a human known to be present approve with F2
/// alone: F2 approves, Esc denies, ←/→ or a click on a chip change the duration. Keys and clicks are
/// ignored until the window has settled (see Arming), only this computer's own count (PhysicalInput),
/// and Enter approves nothing: a stray Enter with the passphrase half-typed elsewhere must not grant hours of trust.
final class TrustWindow<S extends Scope<S>> {

    final TrustApproval.Request<S> r;
    final PassphraseGate gate;
    final LeaseRules<S> rules;
    final Brand brand;
    final Consumer<Optional<TrustApproval.Decision<S>>> onDecision;
    final DurationChipsView chips = new DurationChipsView(DurationChips.TRUST);
    final GateFrame frame;
    final Stage stage;
    final Label band = new Label(), proofLine = ApprovalParts.line(" ", ApprovalParts.GREY);
    final SecretField passphrase = new SecretField();
    final Label error = PassphrasePrompt.errorLabel();
    VBox root;
    boolean decided;
    Arming arming;

    TrustWindow(TrustApproval.Request<S> r, PassphraseGate gate, LeaseRules<S> rules, Brand brand, Consumer<Optional<TrustApproval.Decision<S>>> onDecision) {
        this.r = r;
        this.gate = gate;
        this.rules = rules;
        this.brand = brand;
        this.onDecision = onDecision;
        this.frame = new GateFrame(brand, "trust request: a process and everything it starts").onClose(() -> decide(Optional.empty()));
        this.stage = frame.stage;
    }

    void show() {
        build();
        stage.show();
        stage.toFront();
        passphrase.requestFocus();
    }

    /// Everything but showing it: the window's scene, guarded and wired.
    Scene build() {
        chips.onChange(this::paint);
        chips.setCap(TrustApproval.MAX_MINUTES, r.requested().requestedMinutes() == null ? 480 : r.requested().requestedMinutes(),
            "the passphrase");
        band.setMaxWidth(Double.MAX_VALUE);
        var t = r.target();
        var name = new Label(t.imageName() + "  (PID " + t.pid() + ")");
        name.setStyle("-fx-font-weight: bold; -fx-font-size: 14;");
        var what = ApprovalParts.small("Trust this process and every program it starts, whatever their executable, until the time below."
            + " The trust ends early if this process exits.", "#333");
        var asked = ApprovalParts.small("asked by \"" + r.app() + "\" · PID " + r.client().pid() + " · " + r.client().imagePath(), ApprovalParts.GREY);
        var approve = ApprovalParts.button("F2  Approve", "#2e7d32", this::approve);
        var deny = ApprovalParts.button("Esc  Deny", "#b3261e", () -> decide(Optional.empty()));
        var armingLine = ApprovalParts.line(" ", ApprovalParts.AMBER);
        arming = new Arming(List.of(approve, deny), armingLine);
        passphrase.setPromptText("passphrase");
        var middle = new VBox(10, band, name, what,
            ApprovalParts.box("command line of the process to be trusted", ProcInfo.commandLine(t.pid())),
            ApprovalParts.box("its working directory", ProcInfo.currentDirectory(t.pid())),
            asked, ApprovalParts.scope(r.requested(), rules), chips.node());
        root = GateFrame.fitted(middle, proofLine, new VBox(4, ApprovalParts.small("PASSPHRASE", "#777"), passphrase, error),
            new HBox(8, approve, deny), armingLine, ApprovalParts.small("←/→ or click: duration · F2 approve (with the passphrase typed above) · Esc deny", "#777"));
        root.setPadding(new Insets(14));
        root.setPrefWidth(660);
        paint();

        var scene = frame.scene(root);
        arming.guard(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);
        stage.setTitle(brand.shown() + ": trust " + t.imageName() + " for hours");
        return scene;
    }

    void paint() {
        var minutes = chips.selectedMinutes();
        var risk = TrustRisk.of(rules, r.requested(), minutes);
        band.setText(risk.badge + " · " + DurationChips.label(minutes) + " · until "
            + GrantExtend.when(Instant.now().plusSeconds(minutes * 60L)));
        band.setStyle("-fx-background-color: " + risk.accent + "; -fx-text-fill: white; -fx-font-size: 13; -fx-font-weight: bold; -fx-padding: 8 14;");
        if (root != null) root.setStyle("-fx-background-color: " + risk.tint + ";");
        var rule = rules.trustProof(r.requested(), minutes);
        var line = rule == Proof.PASSPHRASE ? null : ProofLine.of(rule, rules, r.requested(), minutes, gate.presence());
        ApprovalWindow.say(proofLine, line == null ? null : line.text(), line == null ? ApprovalParts.GREY : line.color());
    }

    /// Other filters of the scene still run after Arming swallows a key, so this one checks too: Esc
    /// while the window settles must not deny, nor an arrow change the duration.
    void onKey(KeyEvent e) {
        if (!arming.armed) { e.consume(); return; }
        switch (e.getCode()) {
            case LEFT, RIGHT -> { chips.move(e.getCode() == KeyCode.RIGHT); e.consume(); }
            case F2 -> { approve(); e.consume(); }
            case ESCAPE -> { decide(Optional.empty()); e.consume(); }
            default -> {}
        }
    }

    /// The passphrase, when it is needed or typed anyway; a right one typed by hand starts presence.
    void approve() {
        var scene = stage.getScene();
        if (!arming.armed || decided || !PhysicalInput.gesture(scene)) return;
        var minutes = chips.selectedMinutes();
        var needed = ProofLine.needed(rules.trustProof(r.requested(), minutes), gate.presence());
        var typed = passphrase.getText();
        if (needed == Proof.PASSPHRASE || !typed.isEmpty()) {
            if (!gate.verify(typed)) { error.setText(typed.isEmpty() ? "type the passphrase first" : "wrong passphrase"); passphrase.clear(); return; }
            HumanPresence.passphraseTyped(gate, passphrase.typedByHand());
        } else if (!PhysicalInput.byHand(scene)) return;
        decide(Optional.of(new TrustApproval.Decision<>(minutes, r.requested())));
    }

    void withdraw() {
        if (decided) return;
        decided = true;
        stage.close();
    }

    void decide(Optional<TrustApproval.Decision<S>> d) {
        if (decided) return;
        decided = true;
        stage.close();
        onDecision.accept(d);
    }
}

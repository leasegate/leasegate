package leasegate.ui;

import java.util.List;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import leasegate.frame.*;
import leasegate.core.access.*;

/// The one approval window, for both kinds of request. Attested: the human picks how far up the
/// process tree the approval reaches, and a broader anchor visibly shortens the longest duration.
/// Keyed: the approval belongs to the app's key and its length is capped by how narrow the scope
/// is. Nothing is granted until Approve. The gate's brand band comes first, so it is plain which
/// gate is asking; keys and clicks are ignored for the first moments, and approving takes F2 or the
/// Approve button, never a letter. The anchor and the duration are chosen with the arrow keys or the
/// mouse; choosing never approves. Only this computer's own keys and clicks count (PhysicalInput), and
/// what approving takes beyond that is the gate's `LeaseRules.proof`: a key, a key from a human known to
/// be present (else the passphrase), or the passphrase. The middle scrolls on a small screen; the
/// buttons never do.
final class ApprovalWindow<S extends Scope<S>> {

    final Approval.Request<S> r;
    final PassphraseGate passphraseGate;
    final LeaseRules<S> rules;
    final Brand brand;
    final Consumer<Optional<Approval.Decision<S>>> onDecision;
    final boolean keyed;
    final AncestryTableView table;
    final DurationChipsView chips;
    final GateFrame frame;
    final Stage stage;
    final Timeline refresh = new Timeline(new KeyFrame(Duration.seconds(5), e -> explain()));
    boolean decided, asking;
    Arming arming;
    /// Asks the passphrase (subtitle, message): the prompt by default, a stand-in in the trials.
    BiPredicate<String, String> ask;
    final Label blocked = ApprovalParts.line(" ", ApprovalParts.RED), passNeed = ApprovalParts.line(" ", ApprovalParts.RED),
        refused = ApprovalParts.line(" ", ApprovalParts.RED), coversLine = ApprovalParts.small(" ", "#555");

    ApprovalWindow(Approval.Request<S> r, PassphraseGate passphraseGate, LeaseRules<S> rules, Brand brand, Consumer<Optional<Approval.Decision<S>>> onDecision) {
        this.r = r;
        this.passphraseGate = passphraseGate;
        this.rules = rules;
        this.brand = brand;
        this.onDecision = onDecision;
        this.keyed = r.kind() == Approval.Kind.KEYED;
        this.table = keyed ? null : new AncestryTableView(AncestryRow.build(r.chain(), r.tree(), r.requested(), rules));
        this.chips = new DurationChipsView(keyed ? DurationChips.KEYED : DurationChips.ATTESTED).onChange(this::chosen);
        this.frame = new GateFrame(brand, "approval request: " + (keyed ? "a keyed app" : "a process") + " asks for access")
            .onClose(() -> decide(Optional.empty()));
        this.stage = frame.stage;
        this.ask = (subtitle, message) -> PassphrasePrompt.confirmOnce(passphraseGate, brand, subtitle, message, stage);
    }

    void show() {
        build();
        refresh.setCycleCount(Animation.INDEFINITE);
        refresh.play();
        stage.setOnHidden(e -> refresh.stop());
        stage.show();
        stage.toFront();
    }

    /// Everything but showing it: the window's scene, guarded and wired.
    Scene build() {
        var approve = ApprovalParts.button("F2  Approve", "#2e7d32", this::approve);
        var deny = ApprovalParts.button("Esc  Deny", "#b3261e", () -> decide(Optional.empty()));
        var legend = ApprovalParts.small((keyed ? "" : "↑/↓ or click a row: anchor · ") + "←/→ or click: duration · F2 approve · Esc deny", "#777");
        var armingLine = ApprovalParts.line(" ", ApprovalParts.AMBER);
        arming = new Arming(List.of(approve, deny), armingLine);

        var middle = new VBox(10, ApprovalParts.header(r), ApprovalParts.scope(r.requested(), rules));
        if (keyed) {
            middle.getChildren().add(ApprovalParts.keyedNote(r));
            chips.setCap(rules.keyedMaxMinutes(r.requested()), r.requested().requestedMinutes(), "how narrowly it is scoped");
        } else {
            middle.getChildren().add(ApprovalParts.small("Choose how far up the process tree this approval reaches."
                + " Broader anchors allow shorter durations. The approval ends when the anchor exits.", "#333"));
            var scroll = new ScrollPane(table.node());
            scroll.setFitToWidth(true);
            scroll.setPrefHeight(Math.min(240, 34 + table.rows.size() * 24));
            scroll.setFocusTraversable(false);
            middle.getChildren().addAll(scroll, coversLine);
            table.onSelectionChange(this::onAnchorChanged);
            var hops = table.selectableHopsAscending();
            var suggested = AnchorSuggestion.suggest(r.chain(), r.tree(), r.requested(), rules);
            table.selectHop(suggested >= 0 ? suggested : hops.isEmpty() ? -1 : hops.getLast());
            onAnchorChanged();
        }
        middle.getChildren().add(chips.node());
        say(refused, null, ApprovalParts.RED);
        explain();
        var body = GateFrame.fitted(middle, blocked, passNeed, refused, new HBox(8, approve, deny), armingLine, legend);
        body.setPadding(new Insets(14));
        body.setPrefWidth(660);

        var scene = frame.scene(body);
        arming.guard(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);
        stage.setTitle(brand.shown() + ": request from " + r.app());
        return scene;
    }

    void onAnchorChanged() {
        var row = table.selectedHop().map(table.rows::get);
        chips.setCap(row.map(x -> x.cap().minutes()).orElse(0), r.requested().requestedMinutes(),
            row.map(x -> x.cap().boundBy()).orElse(""));
        coversLine.setText(row.map(x -> ApprovalParts.covers(x.node().imageName(),
            r.tree().descendantImageNames(x.node().pid(), 200), x.node().descendantCount())).orElse(" "));
        chosen();
    }

    /// The human changed the anchor or the duration: what the window said about the last refusal no longer applies.
    void chosen() {
        say(refused, null, ApprovalParts.RED);
        explain();
    }

    void onKey(KeyEvent e) {
        if (!arming.armed) { e.consume(); return; }
        switch (e.getCode()) {
            case UP, DOWN -> { if (!keyed) moveAnchor(e.getCode() == KeyCode.DOWN); }
            case LEFT, RIGHT -> chips.move(e.getCode() == KeyCode.RIGHT);
            case F2 -> approve();
            case ESCAPE -> decide(Optional.empty());
            default -> { return; }
        }
        e.consume();
    }

    /// Says in the window why F2 cannot approve as things stand (F2 that silently did nothing once had a
    /// human pressing it again and again), and what approving the chosen duration takes.
    boolean explain() {
        var noAnchor = !keyed && table.selectedHop().map(table.rows::get).filter(AncestryRow::selectable).isEmpty();
        var why = noAnchor ? "Pick an anchor first: ↑/↓, or click its row." : chips.whyNone();
        say(blocked, why, ApprovalParts.RED);
        var minutes = chips.selectedMinutes();
        var line = why == null && minutes > 0 ? ProofLine.of(rules, r.requested(), minutes, passphraseGate.presence()) : null;
        say(passNeed, line == null ? null : line.text(), line == null ? ApprovalParts.RED : line.color());
        return why == null;
    }

    static void say(Label l, String text, String color) {
        l.setText(text == null ? "" : text);
        l.setStyle("-fx-font-size: 11; -fx-font-weight: bold; -fx-text-fill: " + color + ";");
        l.setManaged(text != null);
        l.setVisible(text != null);
    }

    void moveAnchor(boolean down) {
        var hops = table.selectableHopsAscending();
        if (hops.isEmpty()) return;
        var idx = hops.indexOf(table.selectedHop().orElse(hops.getFirst()));
        table.selectHop(hops.get(down ? Math.min(idx + 1, hops.size() - 1) : Math.max(idx - 1, 0)));
    }

    void approve() {
        var scene = stage.getScene();
        if (!arming.armed || decided || asking || !PhysicalInput.gesture(scene)) return;
        say(refused, null, ApprovalParts.RED);
        var minutes = chips.selectedMinutes();
        if (!explain()) return;
        AncestryNode anchor = null;
        var cap = rules.keyedMaxMinutes(r.requested());
        if (!keyed) {
            var row = table.selectedHop().map(table.rows::get).filter(AncestryRow::selectable).orElse(null);
            if (row == null || minutes > row.cap().minutes()) return;
            anchor = row.node();
            cap = row.cap().minutes();
        }
        var proof = ProofLine.needed(rules.proof(r.requested(), minutes), passphraseGate.presence());
        if (proof == Proof.PASSPHRASE) {
            asking = true;
            try {
                if (!ask.test("confirm this approval", ProofLine.ask(rules, r.requested(), minutes, passphraseGate.presence()))) {
                    say(refused, "Not approved: the passphrase was not typed. F2 to try again, Esc to refuse.", ApprovalParts.RED);
                    return;
                }
            }
            finally { asking = false; }
        } else if (!PhysicalInput.byHand(scene)) return;
        decide(Optional.of(new Approval.Decision<>(anchor, minutes, cap, r.requested())));
    }

    /// The requester is gone: close without asking, as a denial nobody will read.
    void withdraw() { decide(Optional.empty()); }

    void decide(Optional<Approval.Decision<S>> d) {
        if (decided) return;
        decided = true;
        refresh.stop();
        onDecision.accept(d);
        stage.close();
    }
}

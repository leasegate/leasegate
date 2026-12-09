package leasegate.ui;

import java.time.Duration;
import java.time.Instant;

import leasegate.core.access.*;
import leasegate.frame.PhysicalInput;

import static leasegate.ui.ApprovalParts.*;

/// What approving takes, said in one line under the duration chips, and the rule behind it: the gate's
/// proof (LeaseRules.proof), made the passphrase where this computer cannot tell a human's keys from a
/// program's (and the gate insists), or where presence is asked and the human is not known to be present.
record ProofLine(String text, String color) {

    static Proof needed(Proof rule, Presence p) {
        if (rule == Proof.PASSPHRASE || !PhysicalInput.canProve()) return Proof.PASSPHRASE;
        if (rule == Proof.PRESENCE && !p.present()) return Proof.PASSPHRASE;
        return Proof.KEY;
    }

    /// The line, or null when there is nothing to say (a key approves, or the request already says the passphrase is needed).
    static <S extends Scope<S>> ProofLine of(LeaseRules<S> rules, S scope, int minutes, Presence p) { return of(rules.proof(scope, minutes), rules, scope, minutes, p); }

    static <S extends Scope<S>> ProofLine of(Proof rule, LeaseRules<S> rules, S scope, int minutes, Presence p) {
        if (rule != Proof.PASSPHRASE && !PhysicalInput.canProve())
            return new ProofLine("This computer cannot tell your keys from a program's, so approving needs the passphrase.", RED);
        return switch (rule) {
            case KEY -> null;
            case PASSPHRASE -> rules.needsPassphrase(scope) ? null : new ProofLine("Approving for " + DurationChips.label(minutes) + " needs the passphrase.", RED);
            case PRESENCE -> p.present() ? new ProofLine(present(p), GREEN) : new ProofLine("F2 asks for your passphrase: " + absent(rules, p) + ".", AMBER);
        };
    }

    /// The message of the passphrase prompt F2 opens.
    static <S extends Scope<S>> String ask(LeaseRules<S> rules, S scope, int minutes, Presence p) {
        var rule = rules.proof(scope, minutes);
        if (rule == Proof.PASSPHRASE)
            return (rules.needsPassphrase(scope) ? rules.passphraseReason(scope) : "Approving for " + DurationChips.label(minutes) + " needs the passphrase.")
                + " Type the passphrase to approve it anyway.";
        if (!PhysicalInput.canProve()) return "This computer cannot tell your keys from a program's. Type the passphrase to approve.";
        return "Type the passphrase to approve: " + absent(rules, p) + ". Typed here on this computer's keyboard, it also lets F2 approve without it for up to "
            + Presence.words(p.period()) + ", for as long as you are at this computer.";
    }

    /// "You typed your passphrase 1 h 20 min ago: F2 approves until 15:40, ..."
    static String present(Presence p) {
        var ago = Presence.words(Duration.between(p.startedAt().orElseGet(Instant::now), Instant.now()));
        if (!p.watched()) return "You typed your passphrase " + ago + " ago: F2 approves until " + p.endsAt().map(GrantExtend::when).orElse("?")
            + " (this computer's keyboard and mouse cannot be watched here, so it counts from the passphrase).";
        return "You typed your passphrase " + ago + " ago: F2 approves until " + p.periodEnd().map(GrantExtend::when).orElse("?")
            + ", or until this computer locks, sleeps or goes unused for " + Presence.words(p.idle()) + ".";
    }

    static String absent(LeaseRules<?> rules, Presence p) {
        return p.ended() == PresenceEnd.NOT_STARTED ? "it has not been typed since " + rules.product() + " started" : p.reason();
    }
}

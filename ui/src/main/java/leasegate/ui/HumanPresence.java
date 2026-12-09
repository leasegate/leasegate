package leasegate.ui;

import java.util.Map;
import java.util.WeakHashMap;

import leasegate.core.access.PassphraseGate;
import leasegate.core.access.Presence;
import leasegate.core.access.PresenceEnd;
import leasegate.frame.Away;
import leasegate.frame.PhysicalInput;

/// Ties a gate's Presence to this computer: the gate's windows start it when the passphrase is typed by
/// hand and checks out, and from then on this computer's own keyboard and mouse keep it, while a lock or
/// sleep ends it (PhysicalInput.watch). The watching stops when presence ends and starts again with it.
public final class HumanPresence {

    static final Map<Presence, AutoCloseable> WATCHING = new WeakHashMap<>();
    static final Map<Presence, Boolean> LISTENING = new WeakHashMap<>();

    /// The passphrase was just checked and was right. If every key of it was this computer's own (and the
    /// platform can tell, or the gate does not insist), the human counts as present from now.
    public static void passphraseTyped(PassphraseGate gate, boolean byHand) {
        if (!byHand || !PhysicalInput.canProve()) return;
        var p = gate.presence();
        p.start();
        watch(p);
    }

    /// Watches this computer for `p` until it ends. The passphrase windows call it; a gate need not.
    public static void watch(Presence p) {
        synchronized (WATCHING) {
            if (LISTENING.putIfAbsent(p, Boolean.TRUE) == null) p.onEnd(e -> stop(p));
            if (WATCHING.containsKey(p) || !p.present()) return;
            p.watched(PhysicalInput.watchable());
            WATCHING.put(p, PhysicalInput.watch(
                at -> { if (at != null) p.input(at); else p.present(); },
                away -> p.end(away == Away.LOCKED ? PresenceEnd.LOCKED : PresenceEnd.SLEPT)));
        }
    }

    static void stop(Presence p) {
        AutoCloseable w;
        synchronized (WATCHING) { w = WATCHING.remove(p); }
        if (w != null) try { w.close(); } catch (Exception ignored) {}
    }

    private HumanPresence() {}
}

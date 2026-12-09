package leasegate.core.trial;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;

import leasegate.core.access.*;

import static leasegate.core.trial.Checks.check;

/// PRP 0019: the presence lease, on a clock moved by hand. It starts with the passphrase, lasts the
/// period at most, ends early on idle (physical input keeps it), on a lock, on sleep or when the gate ends
/// it; it says why in plain words, tells its listeners once, and starts again with the passphrase. The
/// default proofs keep 0.4's behaviour.
/// java -cp <core classes and test-classes> leasegate.core.trial.PresenceTrial
public final class PresenceTrial {

    static final Instant T0 = Instant.parse("2026-12-09T08:00:00Z");

    public static void main(String[] args) {
        lease();
        ends();
        limits();
        proofs();
        System.exit(Checks.summary());
    }

    static void lease() {
        var clock = new TestClock(T0);
        var p = new Presence(clock);
        var ends = new ArrayList<PresenceEnd>();
        p.onEnd(ends::add);
        check("not present before the passphrase, and says so", !p.present() && p.ended() == PresenceEnd.NOT_STARTED && p.reason().contains("not been typed"));
        check("input before the passphrase starts nothing", run(() -> p.input(T0.plusSeconds(5))) && !p.present());
        p.start();
        check("present once the passphrase is typed", p.present() && p.startedAt().orElseThrow().equals(T0));
        check("ends at the idle limit while nothing is used", p.endsAt().orElseThrow().equals(T0.plus(Presence.IDLE)));
        check("the period ends at four hours", p.periodEnd().orElseThrow().equals(T0.plus(Duration.ofHours(4))));
        for (var m = 20; m <= 220; m += 20) { clock.plus(Duration.ofMinutes(20)); p.input(clock.instant()); }
        check("physical input every 20 min keeps it for 3 h 40 min", p.present() && ends.isEmpty());
        check("its reason counts from the passphrase", p.reason().equals("the passphrase was typed 3 h 40 min ago"));
        check("input that went back in time moves nothing", run(() -> p.input(T0)) && p.endsAt().orElseThrow().equals(T0.plus(Presence.PERIOD)));
        clock.plus(Duration.ofMinutes(20));
        p.input(clock.instant());
        check("but never past the period, however busy", !p.present() && p.ended() == PresenceEnd.PERIOD && ends.equals(java.util.List.of(PresenceEnd.PERIOD)));
        check("the period's reason names the time it was typed", p.reason().equals("the passphrase was typed at 08:00, over 4 h ago"));
        check("ended, it has no end time", p.endsAt().isEmpty() && p.periodEnd().isEmpty());
        p.start();
        check("the passphrase starts it again", p.present() && ends.size() == 1);
        clock.plus(Duration.ofMinutes(29));
        check("29 idle minutes: still present", p.present());
        clock.plus(Duration.ofMinutes(1));
        check("30 idle minutes: ended for idle, the listener told once", !p.present() && p.ended() == PresenceEnd.IDLE && ends.size() == 2 && ends.getLast() == PresenceEnd.IDLE);
        clock.plus(Duration.ofMinutes(5));
        check("the idle reason counts the minutes since the last input", p.reason().equals("nobody has used this computer's keyboard or mouse for 35 min"));
        check("asking again tells nobody again", !p.present() && ends.size() == 2);
        p.input(clock.instant());
        check("input after it ended does not bring it back", !p.present());
        p.start();
        clock.plus(Duration.ofMinutes(40));
        p.input(clock.instant());
        check("input after an idle lapse nobody had asked about does not bring it back either", !p.present() && p.ended() == PresenceEnd.IDLE);
    }

    static void ends() {
        var clock = new TestClock(T0);
        var p = new Presence(clock);
        var ends = new ArrayList<PresenceEnd>();
        p.onEnd(ends::add);
        p.end(PresenceEnd.LOCKED);
        check("a lock before the passphrase leaves it not started", p.ended() == PresenceEnd.NOT_STARTED && ends.isEmpty());
        p.start();
        clock.plus(Duration.ofMinutes(10));
        p.end(PresenceEnd.LOCKED);
        check("a lock ends it at once and says when", !p.present() && p.ended() == PresenceEnd.LOCKED && p.reason().equals("the session was locked at 08:10"));
        p.end(PresenceEnd.SLEPT);
        check("a second end changes nothing", p.ended() == PresenceEnd.LOCKED && ends.size() == 1);
        p.start();
        p.end(PresenceEnd.SLEPT);
        check("sleep ends it", p.ended() == PresenceEnd.SLEPT && p.reason().equals("the computer slept at 08:10"));
        p.start();
        p.end("the gate was locked from its tray");
        check("the gate ends it in its own words", p.ended() == PresenceEnd.ENDED && p.reason().equals("the gate was locked from its tray") && ends.size() == 3);
        clock.plus(Duration.ofHours(5));
        check("time running on after an end changes the reason to nothing else", p.ended() == PresenceEnd.ENDED);
    }

    static void limits() {
        var clock = new TestClock(T0);
        var p = new Presence(clock).period(Duration.ofHours(1)).idle(Duration.ofMinutes(10));
        p.start();
        check("a gate sets its own period and idle limit", p.endsAt().orElseThrow().equals(T0.plus(Duration.ofMinutes(10))) && p.periodEnd().orElseThrow().equals(T0.plus(Duration.ofHours(1))));
        var refused = 0;
        for (var d : new Duration[] { Duration.ZERO, Duration.ofMinutes(-1), null }) try { p.idle(d); } catch (IllegalArgumentException e) { refused++; }
        check("a zero, negative or missing limit is refused", refused == 3);
        check("durations in words", Presence.words(Duration.ofMinutes(35)).equals("35 min") && Presence.words(Duration.ofMinutes(80)).equals("1 h 20 min") && Presence.words(Duration.ofHours(4)).equals("4 h"));
        var gate = new PassphraseGate(java.nio.file.Path.of(System.getProperty("java.io.tmpdir"), "lg-presence-trial", "none.json"));
        check("every passphrase gate has a presence, not started", gate.presence() != null && !gate.presence().present() && !gate.presence().watched());
    }

    static void proofs() {
        var rules = TestScope.RULES;
        check("default proof: a key for a narrow request (0.4 behaviour)", rules.proof(TestScope.of("a"), 1440) == Proof.KEY);
        check("default proof: the passphrase where needsPassphrase says so", rules.proof(TestScope.ALL, 30) == Proof.PASSPHRASE);
        check("default trust proof: the passphrase", rules.trustProof(TestScope.of("a"), 60) == Proof.PASSPHRASE);
    }

    static boolean run(Runnable r) { r.run(); return true; }
}

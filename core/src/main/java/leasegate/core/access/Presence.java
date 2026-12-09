package leasegate.core.access;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/// Whether a gate is convinced a human is operating this computer and has been at it: a lease on the
/// human, not on a request. It starts when the passphrase is typed with this computer's own keys in a
/// window of the gate, and ends at the earliest of: the presence period after that (4 hours unless the
/// gate says otherwise), the session locking, the computer sleeping, or nobody using this computer's own
/// keyboard or mouse for the idle limit (30 minutes unless the gate says otherwise). Keys and clicks
/// sent by programs never count. While it lasts, a request whose proof is `Proof.PRESENCE` is approved
/// with a key or a click; when it has ended, the passphrase is asked, and typing it starts it again.
///
/// It guards approvals only: a gate's vault or keys stay open when it ends, unless the gate listens
/// (`onEnd`) and locks them itself. Where nothing watches the machine's keyboard and mouse (`watched`
/// false), no input is seen after the passphrase, so presence lasts the idle limit from it.
public final class Presence {

    public static final Duration PERIOD = Duration.ofHours(4), IDLE = Duration.ofMinutes(30);

    final Clock clock;
    final DateTimeFormatter hhmm;
    final List<Consumer<PresenceEnd>> listeners = new CopyOnWriteArrayList<>();
    Duration period = PERIOD, idle = IDLE;
    Instant startedAt, lastInput, endedAt;
    PresenceEnd end = PresenceEnd.NOT_STARTED;
    String endWords;
    volatile boolean watched;

    public Presence() { this(Clock.systemDefaultZone()); }

    public Presence(Clock clock) {
        this.clock = clock;
        this.hhmm = DateTimeFormatter.ofPattern("HH:mm").withZone(clock.getZone());
    }

    /// How long presence lasts after the passphrase, at most.
    public synchronized Presence period(Duration d) { period = positive(d); return this; }

    /// How long nobody may use this computer's keyboard and mouse before presence ends.
    public synchronized Presence idle(Duration d) { idle = positive(d); return this; }

    public synchronized Duration period() { return period; }

    public synchronized Duration idle() { return idle; }

    /// The passphrase was just typed, with this computer's own keys, in a window of this gate.
    public synchronized void start() {
        var now = clock.instant();
        startedAt = now;
        lastInput = now;
        end = null;
        endedAt = null;
        endWords = null;
    }

    /// Someone used this computer's own keyboard or mouse at `at`. Only physical input may be fed here.
    public void input(Instant at) {
        if (check() != null) return;
        synchronized (this) {
            if (end == null && at.isAfter(lastInput) && at.isBefore(lastInput.plus(idle))) lastInput = at;
        }
    }

    public boolean present() { return check() == null; }

    /// Why the human is not counted present, or null while they are.
    public PresenceEnd ended() { return check(); }

    /// Ends presence now (the session locked, the computer slept). Nothing changes when it had already ended.
    public void end(PresenceEnd why) { close(why, null); }

    /// Ends presence now, in the gate's own words ("bwgate was locked from its tray").
    public void end(String words) { close(PresenceEnd.ENDED, words); }

    public synchronized Optional<Instant> startedAt() { return Optional.ofNullable(startedAt); }

    /// When presence ends if nothing else ends it sooner: the passphrase plus the period. Empty while not present.
    public Optional<Instant> periodEnd() {
        if (check() != null) return Optional.empty();
        synchronized (this) { return Optional.of(startedAt.plus(period)); }
    }

    /// When presence ends as things stand: the earlier of the period's end and the idle limit after the
    /// last physical input. Empty while not present.
    public Optional<Instant> endsAt() {
        if (check() != null) return Optional.empty();
        synchronized (this) { return Optional.of(min(startedAt.plus(period), lastInput.plus(idle))); }
    }

    /// Runs `listener` once each time presence ends, on the thread that noticed (a watcher's, or whoever
    /// asked `present()` first after the time ran out).
    public Presence onEnd(Consumer<PresenceEnd> listener) { listeners.add(listener); return this; }

    /// Whether something feeds `input` from this computer's own keyboard and mouse.
    public boolean watched() { return watched; }

    public void watched(boolean on) { watched = on; }

    /// The state in plain words, for a window: "the passphrase was typed 1 h 20 min ago" while present,
    /// otherwise why not ("nobody has used this computer's keyboard or mouse for 35 min").
    public String reason() {
        var e = check();
        synchronized (this) {
            var now = clock.instant();
            if (e == null) return "the passphrase was typed " + words(Duration.between(startedAt, now)) + " ago";
            return switch (e) {
                case NOT_STARTED -> "the passphrase has not been typed since this gate started";
                case PERIOD -> "the passphrase was typed at " + hhmm.format(startedAt) + ", over " + words(period) + " ago";
                case IDLE -> "nobody has used this computer's keyboard or mouse for " + words(Duration.between(lastInput, now));
                case LOCKED -> "the session was locked at " + hhmm.format(endedAt);
                case SLEPT -> "the computer slept at " + hhmm.format(endedAt);
                case ENDED -> endWords != null ? endWords : "it was ended at " + hhmm.format(endedAt);
            };
        }
    }

    /// "35 min", "1 h 20 min", "4 h".
    public static String words(Duration d) {
        var m = Math.max(0, d.toMinutes());
        if (m < 60) return m + " min";
        return m / 60 + " h" + (m % 60 == 0 ? "" : " " + m % 60 + " min");
    }

    PresenceEnd check() {
        var now = clock.instant();
        PresenceEnd newly = null;
        synchronized (this) {
            if (end == null && startedAt != null) {
                var periodEnd = startedAt.plus(period);
                var idleEnd = lastInput.plus(idle);
                if (!now.isBefore(periodEnd) && !idleEnd.isBefore(periodEnd)) newly = mark(PresenceEnd.PERIOD, periodEnd);
                else if (!now.isBefore(idleEnd)) newly = mark(PresenceEnd.IDLE, idleEnd);
            }
            if (newly == null) return end;
        }
        tell(newly);
        return newly;
    }

    void close(PresenceEnd why, String words) {
        if (check() != null) return;
        synchronized (this) {
            if (end != null) return;
            mark(why, clock.instant());
            endWords = words;
        }
        tell(why);
    }

    PresenceEnd mark(PresenceEnd why, Instant at) {
        end = why;
        endedAt = at;
        return why;
    }

    void tell(PresenceEnd why) {
        for (var l : listeners) try { l.accept(why); } catch (RuntimeException ignored) {}
    }

    static Instant min(Instant a, Instant b) { return a.isBefore(b) ? a : b; }

    static Duration positive(Duration d) {
        if (d == null || d.isNegative() || d.isZero()) throw new IllegalArgumentException("a presence limit must be positive: " + d);
        return d;
    }
}

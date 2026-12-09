package leasegate.frame;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/// One subscriber of PhysicalInput.watch, and the thread that serves them all: every two seconds it
/// passes on the time of the last physical input (Windows: the hooks; macOS: the HID idle time; elsewhere
/// none) and any sign that the human left (the session locked, the computer slept). Sleep is also seen on
/// every platform as a jump of the wall clock that a two-second sleep cannot explain. On Windows it also
/// notices hooks that Windows dropped (input in the session that the hooks never saw) and hooks again.
final class InputWatcher implements AutoCloseable {

    static final List<InputWatcher> ALL = new CopyOnWriteArrayList<>();
    static final long TICK_MS = 2000, SLEPT_MS = 30_000, DROPPED_MS = 5000;
    static Thread thread;

    final Consumer<Instant> physical;
    final Consumer<Away> away;
    boolean closed;

    InputWatcher(Consumer<Instant> physical, Consumer<Away> away) {
        this.physical = physical;
        this.away = away;
    }

    static InputWatcher start(Consumer<Instant> physical, Consumer<Away> away) {
        var w = new InputWatcher(physical, away);
        synchronized (InputWatcher.class) {
            if (PhysicalInput.WINDOWS) WinHooks.acquire();
            if (ALL.isEmpty()) WinHooks.away.clear();
            ALL.add(w);
            if (thread == null || !thread.isAlive()) thread = Thread.ofPlatform().daemon().name("leasegate-presence-watch").start(InputWatcher::loop);
        }
        return w;
    }

    @Override public void close() {
        synchronized (InputWatcher.class) {
            if (closed) return;
            closed = true;
            ALL.remove(this);
            if (PhysicalInput.WINDOWS) WinHooks.release();
        }
    }

    static void loop() {
        var lastWall = System.currentTimeMillis();
        var macLocked = false;
        while (!ALL.isEmpty()) {
            try { Thread.sleep(TICK_MS); } catch (InterruptedException e) { return; }
            var wall = System.currentTimeMillis();
            var events = new ArrayList<Away>();
            if (wall - lastWall > SLEPT_MS) events.add(Away.SLEPT);
            lastWall = wall;
            Instant last = null;
            if (PhysicalInput.WINDOWS) {
                for (Away a; (a = WinHooks.away.poll()) != null; ) events.add(a);
                var n = WinHooks.TABLE.physicalNanos;
                if (n != 0) last = Instant.now().minusNanos(System.nanoTime() - n);
                watchdog();
            } else if (PhysicalInput.MAC && MacInput.available()) {
                var locked = MacInput.screenLocked();
                if (locked && !macLocked) events.add(Away.LOCKED);
                macLocked = locked;
                var idle = MacInput.idleSeconds();
                if (idle >= 0) last = Instant.now().minusMillis((long) (idle * 1000));
            }
            var at = last;
            for (var w : ALL) {
                for (var e : events) safely(() -> w.away.accept(e));
                safely(() -> w.physical.accept(at));
            }
        }
    }

    /// Windows drops a hook that answered too slowly, without a word: input then reaches the session
    /// (GetLastInputInfo moves) while the hooks see nothing. Hook again when that has lasted a while.
    static void watchdog() {
        if (!WinHooks.running() || WinHooks.locked) return;
        var last = WinHooks.lastInputTick();
        if (last != 0 && last - WinHooks.TABLE.anyTick > DROPPED_MS) {
            WinHooks.TABLE.anyTick = last;
            WinHooks.rehook();
        }
    }

    static void safely(Runnable r) {
        try { r.run(); } catch (RuntimeException e) { System.err.println("[leasegate] presence watcher: " + e); }
    }
}

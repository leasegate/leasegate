package leasegate.frame;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static java.lang.foreign.ValueLayout.*;

/// The low-level keyboard and mouse hooks (WH_KEYBOARD_LL, WH_MOUSE_LL), on a thread of their own with a
/// message loop, as Windows requires. The callbacks only note what they saw in `TABLE` and pass the event
/// on: Windows waits for them before any input reaches any program, and drops a hook that is slow, silently.
/// The same thread owns a hidden window that hears the session lock (WTS notifications) and suspend
/// (WM_POWERBROADCAST); those land in `away`, for the watcher to pass on. Counted: it runs while anyone
/// holds it (a guarded window showing, a presence being watched).
final class WinHooks {

    static final HookTable TABLE = new HookTable();
    static final Queue<Away> away = new ConcurrentLinkedQueue<>();
    static final int WH_KEYBOARD_LL = 13, WH_MOUSE_LL = 14, WM_CLOSE = 0x10, WM_DESTROY = 0x2, WM_POWERBROADCAST = 0x218,
        PBT_APMSUSPEND = 4, WM_WTSSESSION_CHANGE = 0x2B1, REHOOK = 0x8001;
    static final Linker LINKER = Linker.nativeLinker();
    static final MemorySegment NULL = MemorySegment.NULL;
    static MethodHandle setHook, unhook, next, getMessage, translate, dispatch, post, quit, defProc, registerClass, unregisterClass,
        createWindow, destroyWindow, moduleHandle, wtsRegister, wtsUnregister, lastInput;

    static int users;
    static volatile long hwnd;
    static volatile boolean locked;
    static Thread thread;
    static volatile MemorySegment keyboardHook = NULL, mouseHook = NULL;
    static MemorySegment keyboardProc, mouseProc;

    static synchronized void acquire() {
        if (users++ > 0) return;
        try { bind(); } catch (Throwable t) { return; }
        var ready = new CountDownLatch(1);
        thread = Thread.ofPlatform().name("leasegate-input-hooks").daemon().start(() -> run(ready));
        try { ready.await(3, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    static synchronized void release() {
        if (users == 0 || --users > 0) return;
        var h = hwnd;
        if (h != 0) try { var r = (int) post.invokeExact(MemorySegment.ofAddress(h), WM_CLOSE, 0L, 0L); } catch (Throwable ignored) {}
        try { if (thread != null) thread.join(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    static boolean running() { return hwnd != 0 && !keyboardHook.equals(NULL); }

    /// Asks the hook thread to hook again: Windows removed the hooks without a word (see InputWatch).
    static void rehook() {
        var h = hwnd;
        if (h != 0) try { var r = (int) post.invokeExact(MemorySegment.ofAddress(h), REHOOK, 0L, 0L); } catch (Throwable ignored) {}
    }

    /// The tick (GetTickCount) of the session's last input of any kind, or 0 if unknown.
    static int lastInputTick() {
        try (var a = Arena.ofConfined()) {
            var info = a.allocate(8, 4);
            info.set(JAVA_INT, 0, 8);
            return (int) lastInput.invokeExact(info) == 0 ? 0 : info.get(JAVA_INT, 4);
        } catch (Throwable t) { return 0; }
    }

    static void run(CountDownLatch ready) {
        try (var a = Arena.ofConfined()) {
            var module = (MemorySegment) moduleHandle.invokeExact(NULL);
            var lookup = MethodHandles.lookup();
            var hookType = MethodType.methodType(long.class, int.class, long.class, long.class);
            var hookDesc = FunctionDescriptor.of(JAVA_LONG, JAVA_INT, JAVA_LONG, JAVA_LONG);
            keyboardProc = LINKER.upcallStub(lookup.findStatic(WinHooks.class, "keyboard", hookType), hookDesc, a);
            mouseProc = LINKER.upcallStub(lookup.findStatic(WinHooks.class, "mouse", hookType), hookDesc, a);
            var name = a.allocateFrom("leasegate.input." + ProcessHandle.current().pid(), StandardCharsets.UTF_16LE);
            var w = window(a, lookup, name, module);
            hook(module);
            TABLE.anyTick = lastInputTick();
            var registered = (int) wtsRegister.invokeExact(w, 0) != 0;
            hwnd = w.address();
            ready.countDown();
            var msg = a.allocate(48, 8);
            while ((int) getMessage.invokeExact(msg, NULL, 0, 0) > 0) {
                var t = (int) translate.invokeExact(msg);
                var d = (long) dispatch.invokeExact(msg);
            }
            if (registered) { var u = (int) wtsUnregister.invokeExact(w); }
            unhookAll();
            var u = (int) unregisterClass.invokeExact(name, module);
        } catch (Throwable t) {
            System.err.println("[leasegate] input hooks stopped: " + t);
        } finally {
            hwnd = 0;
            keyboardHook = NULL;
            mouseHook = NULL;
            ready.countDown();
        }
    }

    static MemorySegment window(Arena a, MethodHandles.Lookup lookup, MemorySegment name, MemorySegment module) throws Throwable {
        var proc = LINKER.upcallStub(lookup.findStatic(WinHooks.class, "proc", MethodType.methodType(long.class, MemorySegment.class, int.class, long.class, long.class)),
            FunctionDescriptor.of(JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG), a);
        var wc = a.allocate(80, 8);
        wc.set(JAVA_INT, 0, 80);
        wc.set(ADDRESS, 8, proc);
        wc.set(ADDRESS, 24, module);
        wc.set(ADDRESS, 64, name);
        if ((short) registerClass.invokeExact(wc) == 0) throw new IllegalStateException("RegisterClassExW failed");
        var w = (MemorySegment) createWindow.invokeExact(0x80, name, name, 0x80000000, 0, 0, 0, 0, NULL, NULL, module, NULL);
        if (w.equals(NULL)) throw new IllegalStateException("CreateWindowExW failed");
        return w;
    }

    static void hook(MemorySegment module) throws Throwable {
        keyboardHook = (MemorySegment) setHook.invokeExact(WH_KEYBOARD_LL, keyboardProc, module, 0);
        mouseHook = (MemorySegment) setHook.invokeExact(WH_MOUSE_LL, mouseProc, module, 0);
    }

    static void unhookAll() throws Throwable {
        if (!keyboardHook.equals(NULL)) { var r = (int) unhook.invokeExact(keyboardHook); }
        if (!mouseHook.equals(NULL)) { var r = (int) unhook.invokeExact(mouseHook); }
        keyboardHook = NULL;
        mouseHook = NULL;
    }

    static long keyboard(int code, long w, long l) {
        if (code >= 0) try {
            var s = MemorySegment.ofAddress(l).reinterpret(24);
            TABLE.key((int) w, s.get(JAVA_INT, 0), s.get(JAVA_INT, 8), s.get(JAVA_INT, 12), System.nanoTime());
        } catch (Throwable ignored) {}
        return passOn(code, w, l);
    }

    static long mouse(int code, long w, long l) {
        if (code >= 0) try {
            var s = MemorySegment.ofAddress(l).reinterpret(32);
            TABLE.mouse((int) w, s.get(JAVA_INT, 12), s.get(JAVA_INT, 16), System.nanoTime());
        } catch (Throwable ignored) {}
        return passOn(code, w, l);
    }

    static long passOn(int code, long w, long l) {
        try { return (long) next.invokeExact(NULL, code, w, l); } catch (Throwable t) { return 0; }
    }

    static long proc(MemorySegment h, int msg, long w, long l) {
        try {
            switch (msg) {
                case WM_WTSSESSION_CHANGE -> {
                    if (w == 2 || w == 4 || w == 6 || w == 7) { locked = true; away.add(Away.LOCKED); }
                    else if (w == 8 || w == 1 || w == 3) locked = false;
                }
                case WM_POWERBROADCAST -> { if (w == PBT_APMSUSPEND) away.add(Away.SLEPT); }
                case REHOOK -> { unhookAll(); hook((MemorySegment) moduleHandle.invokeExact(NULL)); return 0; }
                case WM_CLOSE -> { var d = (int) destroyWindow.invokeExact(h); return 0; }
                case WM_DESTROY -> { quit.invokeExact(0); return 0; }
                default -> {}
            }
            return (long) defProc.invokeExact(h, msg, w, l);
        } catch (Throwable t) { return 0; }
    }

    static synchronized void bind() {
        if (setHook != null) return;
        var user32 = SymbolLookup.libraryLookup("user32", Arena.global());
        var kernel32 = SymbolLookup.libraryLookup("kernel32", Arena.global());
        var wts = SymbolLookup.libraryLookup("wtsapi32", Arena.global());
        unhook = fn(user32, "UnhookWindowsHookEx", JAVA_INT, ADDRESS);
        next = fn(user32, "CallNextHookEx", JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG);
        getMessage = fn(user32, "GetMessageW", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT);
        translate = fn(user32, "TranslateMessage", JAVA_INT, ADDRESS);
        dispatch = fn(user32, "DispatchMessageW", JAVA_LONG, ADDRESS);
        post = fn(user32, "PostMessageW", JAVA_INT, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG);
        quit = LINKER.downcallHandle(user32.findOrThrow("PostQuitMessage"), FunctionDescriptor.ofVoid(JAVA_INT));
        defProc = fn(user32, "DefWindowProcW", JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG);
        registerClass = fn(user32, "RegisterClassExW", JAVA_SHORT, ADDRESS);
        unregisterClass = fn(user32, "UnregisterClassW", JAVA_INT, ADDRESS, ADDRESS);
        createWindow = fn(user32, "CreateWindowExW", ADDRESS, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS);
        destroyWindow = fn(user32, "DestroyWindow", JAVA_INT, ADDRESS);
        lastInput = fn(user32, "GetLastInputInfo", JAVA_INT, ADDRESS);
        moduleHandle = fn(kernel32, "GetModuleHandleW", ADDRESS, ADDRESS);
        wtsRegister = fn(wts, "WTSRegisterSessionNotification", JAVA_INT, ADDRESS, JAVA_INT);
        wtsUnregister = fn(wts, "WTSUnRegisterSessionNotification", JAVA_INT, ADDRESS);
        setHook = fn(user32, "SetWindowsHookExW", ADDRESS, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT);
    }

    static MethodHandle fn(SymbolLookup lib, String name, MemoryLayout result, MemoryLayout... args) {
        return LINKER.downcallHandle(lib.findOrThrow(name), FunctionDescriptor.of(result, args));
    }

    private WinHooks() {}
}

package leasegate.frame;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;

import javafx.scene.Scene;
import javafx.scene.input.InputEvent;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;

import static java.lang.foreign.ValueLayout.*;

/// Where a key or click being handled right now came from, on Windows. JavaFX's glass calls into Java
/// from the window procedure while it handles WM_KEYDOWN or WM_LBUTTONUP, so GetCurrentInputMessageSource
/// answers for exactly that message: IMO_HARDWARE for this computer's own devices, IMO_INJECTED for
/// SendInput (SendKeys, robots), IMO_UNAVAILABLE for a message posted straight to the window. The hooks
/// (WinHooks) answer a second time, catching what GetCurrentInputMessageSource counts as hardware: input
/// injected by a program allowed UIAccess. A key, and the release of a click, must also find the window in front.
final class WinInput {

    static final int IMO_HARDWARE = 0x1;
    static final Linker LINKER = Linker.nativeLinker();
    static final MethodHandle SOURCE, FOREGROUND, THREAD_OF, CURRENT_THREAD;
    static {
        MethodHandle source = null, fg = null, threadOf = null, current = null;
        try {
            var user32 = SymbolLookup.libraryLookup("user32", Arena.global());
            var kernel32 = SymbolLookup.libraryLookup("kernel32", Arena.global());
            source = LINKER.downcallHandle(user32.findOrThrow("GetCurrentInputMessageSource"), FunctionDescriptor.of(JAVA_INT, ADDRESS));
            fg = LINKER.downcallHandle(user32.findOrThrow("GetForegroundWindow"), FunctionDescriptor.of(ADDRESS));
            threadOf = LINKER.downcallHandle(user32.findOrThrow("GetWindowThreadProcessId"), FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
            current = LINKER.downcallHandle(kernel32.findOrThrow("GetCurrentThreadId"), FunctionDescriptor.of(JAVA_INT));
        } catch (Throwable ignored) {
            // not Windows 8 or later: nothing here can tell
        }
        SOURCE = source;
        FOREGROUND = fg;
        THREAD_OF = threadOf;
        CURRENT_THREAD = current;
    }

    static boolean available() { return SOURCE != null && FOREGROUND != null && THREAD_OF != null && CURRENT_THREAD != null; }

    /// Call on the FX thread while `e` is being dispatched.
    static InputOrigin origin(InputEvent e, Scene scene) {
        var hook = !WinHooks.running() ? InputOrigin.UNKNOWN
            : e instanceof KeyEvent k && k.getEventType() == KeyEvent.KEY_PRESSED ? WinHooks.TABLE.keyDown(k.getCode())
            : e instanceof MouseEvent m && m.getEventType() == MouseEvent.MOUSE_PRESSED ? WinHooks.TABLE.button(true)
            : e instanceof MouseEvent ? WinHooks.TABLE.button(false)
            : InputOrigin.UNKNOWN;
        var needsFront = e instanceof KeyEvent k ? k.getEventType() == KeyEvent.KEY_PRESSED
            : e.getEventType() == MouseEvent.MOUSE_RELEASED || e.getEventType() == MouseEvent.MOUSE_CLICKED;
        return decide(source(), hook, !needsFront || front(scene));
    }

    /// The rule, apart from the calls that feed it: the message must come from hardware, the hooks must
    /// not have seen it injected, and the window must be in front where that is asked.
    static InputOrigin decide(int origin, InputOrigin hook, boolean front) {
        if (origin != IMO_HARDWARE) return InputOrigin.PROGRAM;
        if (hook == InputOrigin.PROGRAM) return InputOrigin.PROGRAM;
        return front ? InputOrigin.DEVICE : InputOrigin.PROGRAM;
    }

    /// The origin id of the message being handled, or -1 when the call fails.
    static int source() {
        try (var a = Arena.ofConfined()) {
            var s = a.allocate(8, 4);
            if ((int) SOURCE.invokeExact(s) == 0) return last = -1;
            last = s.get(JAVA_INT, 4) | s.get(JAVA_INT, 0) << 8;
            return s.get(JAVA_INT, 4);
        } catch (Throwable t) { return last = -1; }
    }

    /// The last answer of GetCurrentInputMessageSource: origin id in the low byte, device type above it. For the trials' log.
    static volatile int last;

    /// The window of `scene` is the foreground window: its handle when GateFrame found it, otherwise a
    /// window of the FX thread.
    static boolean front(Scene scene) {
        try {
            var fg = (MemorySegment) FOREGROUND.invokeExact();
            if (fg.address() == 0) return false;
            if (scene != null && scene.getProperties().get(GateFrame.class) instanceof GateFrame f && f.hwnd != 0) return fg.address() == f.hwnd;
            return (int) THREAD_OF.invokeExact(fg, MemorySegment.NULL) == (int) CURRENT_THREAD.invokeExact();
        } catch (Throwable t) { return false; }
    }

    private WinInput() {}
}

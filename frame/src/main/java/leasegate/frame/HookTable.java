package leasegate.frame;

import javafx.scene.input.KeyCode;

/// What the Windows low-level hooks saw last: per virtual key whether its last key-down was injected,
/// whether the last mouse button press and release were, the last physical input of any kind (for the
/// idle clock) and the tick of the last input of any kind (to notice that Windows dropped the hooks).
/// Written only by the hook thread, in the hook callback, so it must stay this small; read by the FX
/// thread and the watcher. `seq` is written last, so a reader that reads it first sees the arrays as written.
final class HookTable {

    static final int WM_KEYDOWN = 0x100, WM_SYSKEYDOWN = 0x104, WM_MOUSEMOVE = 0x200,
        WM_LBUTTONDOWN = 0x201, WM_LBUTTONUP = 0x202, WM_RBUTTONDOWN = 0x204, WM_RBUTTONUP = 0x205,
        WM_MBUTTONDOWN = 0x207, WM_MBUTTONUP = 0x208, WM_XBUTTONDOWN = 0x20B, WM_XBUTTONUP = 0x20C;
    static final int LLKHF_LOWER_IL_INJECTED = 0x02, LLKHF_INJECTED = 0x10, LLMHF_INJECTED = 0x01, LLMHF_LOWER_IL_INJECTED = 0x02;
    static final byte NONE = 0, CLEAN = 1, INJECTED = 2;

    final byte[] keyDown = new byte[256];
    byte buttonDown, buttonUp;
    volatile long physicalNanos;
    volatile int anyTick;
    volatile long seq;

    void key(int message, int vk, int flags, int tick, long nanos) {
        var injected = (flags & (LLKHF_INJECTED | LLKHF_LOWER_IL_INJECTED)) != 0;
        if ((message == WM_KEYDOWN || message == WM_SYSKEYDOWN) && vk >= 0 && vk < 256) keyDown[vk] = injected ? INJECTED : CLEAN;
        seen(injected, tick, nanos);
    }

    void mouse(int message, int flags, int tick, long nanos) {
        var injected = (flags & (LLMHF_INJECTED | LLMHF_LOWER_IL_INJECTED)) != 0;
        var mark = injected ? INJECTED : CLEAN;
        switch (message) {
            case WM_LBUTTONDOWN, WM_RBUTTONDOWN, WM_MBUTTONDOWN, WM_XBUTTONDOWN -> buttonDown = mark;
            case WM_LBUTTONUP, WM_RBUTTONUP, WM_MBUTTONUP, WM_XBUTTONUP -> buttonUp = mark;
            default -> {}
        }
        seen(injected, tick, nanos);
    }

    void seen(boolean injected, int tick, long nanos) {
        anyTick = tick;
        if (!injected) physicalNanos = nanos;
        seq++;
    }

    /// What the hook saw for the last press of this key: DEVICE, PROGRAM, or UNKNOWN when it saw none.
    InputOrigin keyDown(KeyCode code) {
        var vk = vk(code);
        var s = seq;
        return vk < 0 || s < 0 ? InputOrigin.UNKNOWN : of(keyDown[vk]);
    }

    /// The same for the last mouse button press (`down`) or release, whichever button: a mouse whose
    /// buttons are swapped reports the other one.
    InputOrigin button(boolean down) {
        var s = seq;
        return s < 0 ? InputOrigin.UNKNOWN : of(down ? buttonDown : buttonUp);
    }

    static InputOrigin of(byte b) { return b == CLEAN ? InputOrigin.DEVICE : b == INJECTED ? InputOrigin.PROGRAM : InputOrigin.UNKNOWN; }

    /// JavaFX's key code as a Windows virtual key. Most are the same number; Enter, Delete, Insert and
    /// F13 to F24 are not. -1 for anything else outside 0..255.
    static int vk(KeyCode code) {
        return switch (code) {
            case ENTER -> 0x0D;
            case DELETE -> 0x2E;
            case INSERT -> 0x2D;
            case F13, F14, F15, F16, F17, F18, F19, F20, F21, F22, F23, F24 -> 0x7C + code.ordinal() - KeyCode.F13.ordinal();
            default -> code.getCode() >= 0 && code.getCode() < 256 ? code.getCode() : -1;
        };
    }
}

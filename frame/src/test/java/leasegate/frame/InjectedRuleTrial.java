package leasegate.frame;

import javafx.scene.input.KeyCode;

import static leasegate.frame.HookTable.*;
import static leasegate.frame.InputOrigin.*;

/// PRP 0019: the rule that tells this computer's own keys and clicks from a program's, fed with flagged
/// events as the Windows hooks and GetCurrentInputMessageSource report them, without any window or hook.
/// java -cp <frame classes and test-classes> leasegate.frame.InjectedRuleTrial
public final class InjectedRuleTrial {

    static int failed;

    public static void main(String[] args) {
        hooks();
        rule();
        System.out.println(failed == 0 ? "ALL CHECKS PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    static void hooks() {
        var t = new HookTable();
        check("nothing seen: the hooks know nothing of F2", t.keyDown(KeyCode.F2) == UNKNOWN);
        t.key(WM_KEYDOWN, 0x71, 0, 1000, 5);
        check("a clean F2 key-down is a device's", t.keyDown(KeyCode.F2) == DEVICE && t.physicalNanos == 5 && t.anyTick == 1000);
        t.key(WM_KEYDOWN, 0x71, LLKHF_INJECTED, 1010, 6);
        check("an F2 flagged LLKHF_INJECTED is a program's, and does not count as physical input", t.keyDown(KeyCode.F2) == PROGRAM && t.physicalNanos == 5 && t.anyTick == 1010);
        t.key(WM_KEYDOWN, 0x71, LLKHF_LOWER_IL_INJECTED | LLKHF_INJECTED, 1020, 7);
        check("injected from a lower integrity level: a program's", t.keyDown(KeyCode.F2) == PROGRAM);
        t.key(0x101, 0x71, 0, 1030, 8);
        check("a key-up does not change what the last key-down was, but is physical input", t.keyDown(KeyCode.F2) == PROGRAM && t.physicalNanos == 8);
        t.key(WM_SYSKEYDOWN, 0x0D, 0, 1040, 9);
        check("Enter is VK 0x0D, not JavaFX's 10", t.keyDown(KeyCode.ENTER) == DEVICE && vk(KeyCode.ENTER) == 0x0D);
        check("F13 maps to VK 0x7C, F24 to 0x87", vk(KeyCode.F13) == 0x7C && vk(KeyCode.F24) == 0x87);
        check("Esc and the arrows map to themselves", vk(KeyCode.ESCAPE) == 27 && vk(KeyCode.LEFT) == 0x25 && vk(KeyCode.DOWN) == 0x28);
        t.mouse(WM_LBUTTONDOWN, 0, 1050, 10);
        t.mouse(WM_LBUTTONUP, LLMHF_INJECTED, 1060, 11);
        check("a clean press then an injected release", t.button(true) == DEVICE && t.button(false) == PROGRAM && t.physicalNanos == 10);
        t.mouse(WM_RBUTTONUP, 0, 1070, 12);
        check("the release of any button counts (swapped buttons)", t.button(false) == DEVICE);
        t.mouse(WM_MOUSEMOVE, LLMHF_INJECTED, 1080, 13);
        check("an injected move is not physical input", t.physicalNanos == 12 && t.anyTick == 1080);
        t.mouse(WM_MOUSEMOVE, 0, 1090, 14);
        check("a real move is", t.physicalNanos == 14);
    }

    static void rule() {
        check("hardware, hooks clean, in front: the device's", WinInput.decide(0x1, DEVICE, true) == DEVICE);
        check("hardware, hooks not running, in front: the device's", WinInput.decide(0x1, UNKNOWN, true) == DEVICE);
        check("SendInput / SendKeys (IMO_INJECTED): a program's", WinInput.decide(0x2, DEVICE, true) == PROGRAM);
        check("PostMessage straight to the window (IMO_UNAVAILABLE): a program's", WinInput.decide(0x0, UNKNOWN, true) == PROGRAM);
        check("injected by the system (IMO_SYSTEM): a program's", WinInput.decide(0x4, UNKNOWN, true) == PROGRAM);
        check("the call failed: a program's", WinInput.decide(-1, DEVICE, true) == PROGRAM);
        check("hardware by GetCurrentInputMessageSource but the hook saw it injected (a UIAccess injector): a program's", WinInput.decide(0x1, PROGRAM, true) == PROGRAM);
        check("hardware, but the window was not in front: refused", WinInput.decide(0x1, DEVICE, false) == PROGRAM);
    }

    static void check(String what, boolean ok) {
        if (!ok) failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + what);
    }
}

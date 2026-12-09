package leasegate.ui;

import java.nio.charset.StandardCharsets;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.StackPane;
import javafx.scene.robot.Robot;
import javafx.stage.Stage;

import leasegate.frame.InputOrigin;
import leasegate.frame.PhysicalInput;

import static leasegate.ui.GateWindowsTrial.*;
import static leasegate.ui.KeyProbe.*;

/// PRP 0019 on a real Windows desktop (a CI runner; it takes the focus and moves the pointer): an approval
/// window that F2 alone approves is attacked the ways a local program would -- a robot's F2 (SendInput,
/// this process), SendKeys from another process, WM_KEYDOWN posted straight to the window, a robot's click
/// on Approve, and UI Automation's Invoke on Approve -- and must stay unanswered each time, while each
/// attack is seen to reach the window (it is counted as ignored) and, for UI Automation, is seen to work on
/// a plain button of another window. Then, with the origin pretended to be the device, the same robot F2
/// approves: the wiring a real key takes. A runner has no keyboard or mouse, so a real key cannot be tried
/// here; the rule a real key meets is InjectedRuleTrial's.
/// java -cp <ui test classpath> leasegate.ui.InjectedInputTrial
public final class InjectedInputTrial {

    public static void main(String[] args) throws Exception {
        Platform.startup(() -> {});
        Platform.setImplicitExit(false);
        check("this Windows tells a device's keys from a program's", PhysicalInput.verifiable());
        var decision = new Object[1];
        var w = fx(() -> new ApprovalWindow<>(MouseChoiceTrial.request(), MouseChoiceTrial.gate(), RULES, GIT, d -> decision[0] = d));
        fx(() -> { w.show(); return null; });
        MouseChoiceTrial.armed(w.arming);
        var scene = fx(() -> w.stage.getScene());
        var hwnd = (long) field(w.frame, "hwnd");
        check("the hooks run while the window shows", (boolean) call("leasegate.frame.WinHooks", "running"));
        var approve = MouseChoiceTrial.button(scene, "F2  Approve");

        attack(w, scene, "a robot's F2 (SendInput, this process)", () -> fx(() -> { var r = new Robot(); r.keyPress(KeyCode.F2); r.keyRelease(KeyCode.F2); return null; }));
        System.out.println("      the hooks saw the last F2 as: " + hookF2());
        attack(w, scene, "SendKeys F2 from another process", () -> ps("(New-Object -ComObject WScript.Shell).SendKeys('{F2}')"));
        attack(w, scene, "WM_KEYDOWN F2 posted straight to the window", () -> ps(POST.replace("HWND", Long.toString(hwnd))));
        attack(w, scene, "a robot's click on Approve", () -> fx(() -> {
            var b = approve.localToScreen(approve.getBoundsInLocal());
            var r = new Robot();
            r.mouseMove(b.getCenterX(), b.getCenterY());
            r.mouseClick(MouseButton.PRIMARY);
            return null;
        }));

        var invoked = new boolean[1];
        var control = fx(() -> {
            var s = new Stage();
            var b = new Button("Plain control button");
            b.setOnAction(e -> invoked[0] = true);
            s.setScene(new Scene(new StackPane(b), 300, 80));
            s.setTitle("leasegate control window");
            s.setX(700); s.setY(500);
            s.show();
            return s;
        });
        sleep(800);
        var out = ps(UIA.replace("TITLE", "leasegate control window").replace("BUTTON", "Plain control button"));
        check("control: UI Automation's Invoke presses a plain button here (" + out.strip() + ")", invoked[0]);
        fx(() -> { control.close(); return null; });
        var title = fx(() -> w.stage.getTitle());
        out = ps(UIA.replace("TITLE", title).replace("BUTTON", "F2  Approve"));
        sleep(800);
        check("UI Automation's Invoke on Approve approves nothing (" + out.strip() + ")", !fx(() -> w.decided));
        check("and the window says it was invoked by a program", fx(() -> w.frame.saying() != null && w.frame.saying().contains("invoked by a program")));

        TestInput.pretend(InputOrigin.DEVICE);
        front(w.stage);
        fx(() -> { var r = new Robot(); r.keyPress(KeyCode.F2); r.keyRelease(KeyCode.F2); return null; });
        sleep(800);
        check("the same robot F2, with the origin pretended to be the device, approves (the wiring a real key takes)",
            fx(() -> w.decided) && decision[0] instanceof java.util.Optional<?> o && o.isPresent());
        System.out.println(failures == 0 ? "ALL OK" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    static void attack(ApprovalWindow<?> w, Scene scene, String what, Runnable how) {
        front(w.stage);
        var before = fx(() -> PhysicalInput.ignored(scene));
        how.run();
        sleep(900);
        var after = fx(() -> PhysicalInput.ignored(scene));
        System.out.println("      " + what + ": ignored " + (after - before) + " event(s), last GetCurrentInputMessageSource " + Integer.toHexString((int) field(null, "leasegate.frame.WinInput", "last"))
            + ", window in front " + fx(() -> (boolean) callScene(scene)));
        check(what + " approves nothing", !fx(() -> w.decided));
        check(what + " reached the window and was ignored", after > before);
    }

    static void front(Stage s) {
        fx(() -> { s.toFront(); s.requestFocus(); return null; });
        sleep(400);
    }

    static final String POST = "$s = '[DllImport(\"user32.dll\")] public static extern bool PostMessage(IntPtr h, uint m, IntPtr w, IntPtr l);';"
        + " $u = Add-Type -MemberDefinition $s -Name P -Namespace W -PassThru;"
        + " [void]$u::PostMessage([IntPtr]HWND, 0x100, [IntPtr]0x71, [IntPtr]0x003C0001);"
        + " [void]$u::PostMessage([IntPtr]HWND, 0x101, [IntPtr]0x71, [IntPtr]0xC03C0001); 'posted'";

    static final String UIA = "Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes;"
        + " $A = [System.Windows.Automation.AutomationElement];"
        + " $win = $A::RootElement.FindFirst([System.Windows.Automation.TreeScope]::Children, (New-Object System.Windows.Automation.PropertyCondition($A::NameProperty, 'TITLE')));"
        + " if ($win -eq $null) { 'no window'; exit }"
        + " $b = $win.FindFirst([System.Windows.Automation.TreeScope]::Descendants, (New-Object System.Windows.Automation.PropertyCondition($A::NameProperty, 'BUTTON')));"
        + " if ($b -eq $null) { 'no button'; exit }"
        + " $b.GetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern).Invoke(); 'invoked'";

    /// Runs `script` in Windows PowerShell, another process, and returns what it printed.
    static String ps(String script) {
        try {
            var p = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", script).redirectErrorStream(true).start();
            var out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            p.waitFor();
            return out;
        } catch (Exception e) { return "failed: " + e; }
    }

    static Object hookF2() {
        try {
            var table = field(null, "leasegate.frame.WinHooks", "TABLE");
            var m = table.getClass().getDeclaredMethod("keyDown", KeyCode.class);
            m.setAccessible(true);
            return m.invoke(table, KeyCode.F2);
        } catch (ReflectiveOperationException e) { return e.toString(); }
    }

    static Object callScene(Scene scene) {
        try {
            var m = Class.forName("leasegate.frame.WinInput").getDeclaredMethod("front", Scene.class);
            m.setAccessible(true);
            return m.invoke(null, scene);
        } catch (ReflectiveOperationException e) { return false; }
    }

    static Object call(String cls, String method) {
        if (method == null) return "";
        try {
            var m = Class.forName(cls).getDeclaredMethod(method);
            m.setAccessible(true);
            return m.invoke(null);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    static Object field(Object on, String name) { return field(on, on.getClass().getName(), name); }

    static Object field(Object on, String cls, String name) {
        try {
            var f = Class.forName(cls).getDeclaredField(name);
            f.setAccessible(true);
            return f.get(on);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
}

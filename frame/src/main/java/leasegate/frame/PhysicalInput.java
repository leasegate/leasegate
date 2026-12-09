package leasegate.frame;

import java.time.Instant;
import java.util.function.BiFunction;
import java.util.function.Consumer;

import javafx.event.Event;
import javafx.event.EventDispatcher;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.InputEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;

/// Only a human at this computer answers a guarded window. A key or click that a program sent -- SendKeys,
/// SendInput, a robot, a message posted straight to the window, CGEventPost on a Mac -- never reaches the
/// window's controls, and an action invoked through accessibility automation (a UI Automation Invoke on a
/// button) does nothing: an action counts only inside the dispatch of a key or click that passed. Typing
/// into a text field is the one exception, so a password manager or voice typing can still fill in a
/// passphrase; a field filled that way is marked (SecretField.typedByHand), and a passphrase typed that way
/// still works but does not start presence.
///
/// Windows (8 or later) tells them apart for each key and click (see WinInput, WinHooks); macOS by the
/// process that posted the event (see MacInput). Elsewhere the origin is UNKNOWN: such keys are let through,
/// and `byHand` accepts them unless the gate called `requireVerified(true)`.
public final class PhysicalInput {

    static final String OS = System.getProperty("os.name", "").toLowerCase();
    static final boolean WINDOWS = OS.startsWith("windows"), MAC = OS.contains("mac");
    static final Object GUARD = new Object(), NOW = new Object(), PRESSED = new Object(), IGNORED = new Object();

    /// Where the event being dispatched came from. Replaced only by the trials, through reflection.
    static volatile BiFunction<InputEvent, Scene, InputOrigin> source =
        WINDOWS && WinInput.available() ? WinInput::origin : MAC && MacInput.available() ? (e, s) -> MacInput.origin() : (e, s) -> InputOrigin.UNKNOWN;
    static volatile boolean strict;

    /// Whether this platform tells a key or click of its own devices from one a program sent.
    public static boolean verifiable() { return WINDOWS && WinInput.available() || MAC && MacInput.available(); }

    /// Strict: where the platform cannot tell (`verifiable()` false), a key or click proves nothing, so an
    /// approval asks the passphrase instead and presence never starts. Off by default.
    public static void requireVerified(boolean on) { strict = on; }

    public static boolean requireVerified() { return strict; }

    /// Whether a key or click can prove a human here at all.
    public static boolean canProve() { return verifiable() || !strict; }

    /// From now on, keys and clicks a program sends never reach `scene`'s controls (typing into a text
    /// field excepted, see above). Idempotent. On Windows the hooks run while the window shows.
    public static void guard(Scene scene) {
        var props = scene.getProperties();
        if (props.containsKey(GUARD)) return;
        props.put(GUARD, Boolean.TRUE);
        var original = scene.getEventDispatcher();
        scene.setEventDispatcher((event, tail) -> counted(event) ? dispatch(scene, original, (InputEvent) event, tail) : original.dispatchEvent(event, tail));
        if (WINDOWS) hooksWhileShowing(scene);
    }

    public static boolean guarded(Scene scene) { return scene != null && scene.getProperties().containsKey(GUARD); }

    /// The origin of the key or click being dispatched in `scene` right now, or null when none is: an
    /// action reached some other way (accessibility, a timer, code).
    public static InputOrigin now(Scene scene) { return scene == null ? null : (InputOrigin) scene.getProperties().get(NOW); }

    /// A key or click is being dispatched in `scene` and it is not known to come from a program.
    public static boolean gesture(Scene scene) { var o = now(scene); return o != null && o != InputOrigin.PROGRAM; }

    /// The key or click being dispatched in `scene` comes from this computer's own keyboard or mouse, or,
    /// where the platform cannot tell and the gate did not ask for strictness, from something not known
    /// to be a program.
    public static boolean byHand(Scene scene) { return byHand(now(scene)); }

    static boolean byHand(InputOrigin o) { return o == InputOrigin.DEVICE || o == InputOrigin.UNKNOWN && !strict; }

    /// Whether an action of `node` may run now: always outside a guarded window, and inside one only
    /// within a key or click that is not a program's.
    public static boolean allows(Node node) {
        var scene = node.getScene();
        if (!guarded(scene) || gesture(scene)) return true;
        note(scene, "Ignored: \"" + label(node) + "\" was invoked by a program, not clicked. Click it or press its key yourself.");
        return false;
    }

    /// How many keys and clicks from programs `scene` has ignored.
    public static int ignored(Scene scene) { return scene.getProperties().get(IGNORED) instanceof Integer n ? n : 0; }

    /// Watches this computer for a human: `physical` gets, every two seconds, the time of the last input from
    /// its own keyboard or mouse (null where that cannot be watched), and `away` gets each sign that the human
    /// left (session locked, computer slept). Close to stop. Calls come on a thread of the watcher's.
    public static AutoCloseable watch(Consumer<Instant> physical, Consumer<Away> away) { return InputWatcher.start(physical, away); }

    /// Whether `watch` can see physical input on this platform (Windows, macOS).
    public static boolean watchable() { return WINDOWS && WinInput.available() || MAC && MacInput.available(); }

    static boolean counted(Event e) {
        var t = e.getEventType();
        return t == KeyEvent.KEY_PRESSED || t == KeyEvent.KEY_RELEASED || t == KeyEvent.KEY_TYPED
            || t == MouseEvent.MOUSE_PRESSED || t == MouseEvent.MOUSE_RELEASED || t == MouseEvent.MOUSE_CLICKED;
    }

    static Event dispatch(Scene scene, EventDispatcher original, InputEvent e, javafx.event.EventDispatchChain tail) {
        var props = scene.getProperties();
        var origin = e.getEventType() == KeyEvent.KEY_TYPED && props.get(PRESSED) instanceof InputOrigin pressed ? pressed : source.apply(e, scene);
        if (e.getEventType() == KeyEvent.KEY_PRESSED) props.put(PRESSED, origin);
        if (origin == InputOrigin.PROGRAM && !typing(scene, e)) {
            props.put(IGNORED, ignored(scene) + 1);
            if (e.getEventType() == KeyEvent.KEY_PRESSED || e.getEventType() == MouseEvent.MOUSE_PRESSED) note(scene, refusal(e));
            return null;
        }
        var was = props.get(NOW);
        props.put(NOW, origin);
        try { return original.dispatchEvent(e, tail); }
        finally { if (was == null) props.remove(NOW); else props.put(NOW, was); }
    }

    /// Typing into a text field: a character, or a key that edits or moves the caret. Never a key that acts
    /// in these windows (function keys, Esc, Enter, the arrows).
    static boolean typing(Scene scene, InputEvent e) {
        if (!(e instanceof KeyEvent k) || !(scene.getFocusOwner() instanceof TextInputControl)) return false;
        if (k.getEventType() == KeyEvent.KEY_TYPED) return !k.getCharacter().isEmpty() && k.getCharacter().charAt(0) >= ' ' && k.getCharacter().charAt(0) != 127;
        var c = k.getCode();
        return !(c.isFunctionKey() || c.isArrowKey() || c == KeyCode.ESCAPE || c == KeyCode.ENTER);
    }

    static String refusal(InputEvent e) {
        return e instanceof KeyEvent k
            ? "Ignored: " + FKeys.name(k.getCode()) + " came from a program, or arrived while this window was not in front. Press it yourself on this computer's keyboard."
            : "Ignored: a click came from a program, not from this computer's mouse. Click it yourself.";
    }

    static void note(Scene scene, String text) {
        if (scene.getProperties().get(GateFrame.class) instanceof GateFrame f) f.say(text);
    }

    static String label(Node n) { return n instanceof javafx.scene.control.Labeled l && l.getText() != null ? l.getText() : n.getClass().getSimpleName(); }

    static void hooksWhileShowing(Scene scene) {
        javafx.beans.value.ChangeListener<Boolean> showing = (o, was, now) -> { if (now) WinHooks.acquire(); else WinHooks.release(); };
        scene.windowProperty().addListener((o, was, now) -> {
            if (was != null) { was.showingProperty().removeListener(showing); if (was.isShowing()) WinHooks.release(); }
            if (now != null) { now.showingProperty().addListener(showing); if (now.isShowing()) WinHooks.acquire(); }
        });
        if (scene.getWindow() != null) {
            scene.getWindow().showingProperty().addListener(showing);
            if (scene.getWindow().isShowing()) WinHooks.acquire();
        }
    }

    private PhysicalInput() {}
}

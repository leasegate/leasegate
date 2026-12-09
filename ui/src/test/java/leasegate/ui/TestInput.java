package leasegate.ui;

import java.util.function.BiFunction;

import javafx.scene.Scene;
import javafx.scene.input.InputEvent;

import leasegate.frame.InputOrigin;
import leasegate.frame.PhysicalInput;

/// For the trials only: says where every key and click comes from, in place of the platform's own
/// answer (PhysicalInput's `source`, which a trial reaches through reflection). The trials that test
/// how a window behaves for a human pretend DEVICE; InjectedInputTrial uses the platform's real answer.
final class TestInput {

    static BiFunction<InputEvent, Scene, InputOrigin> real;

    @SuppressWarnings("unchecked")
    static void pretend(InputOrigin origin) {
        try {
            var f = PhysicalInput.class.getDeclaredField("source");
            f.setAccessible(true);
            if (real == null) real = (BiFunction<InputEvent, Scene, InputOrigin>) f.get(null);
            f.set(null, (BiFunction<InputEvent, Scene, InputOrigin>) (e, s) -> origin);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /// Back to the platform's own answer.
    static void platform() {
        try {
            var f = PhysicalInput.class.getDeclaredField("source");
            f.setAccessible(true);
            if (real != null) f.set(null, real);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private TestInput() {}
}

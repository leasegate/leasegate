package leasegate.frame;

/// Where a key or click came from, as far as the platform can tell (see PhysicalInput).
public enum InputOrigin {
    /// This computer's own keyboard, mouse, touchpad, pen or touch screen.
    DEVICE,
    /// A program: injected (SendInput, SendKeys, CGEventPost, a robot), posted straight to the window,
    /// or typed while the window was not in front.
    PROGRAM,
    /// This platform cannot tell the two apart.
    UNKNOWN
}

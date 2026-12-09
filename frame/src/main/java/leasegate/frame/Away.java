package leasegate.frame;

/// A sign that the human has left this computer, as PhysicalInput.watch reports it.
public enum Away {
    /// The session was locked, logged off or disconnected (Windows), or the screen locked (macOS).
    LOCKED,
    /// The computer slept: the clock jumped further than a sleeping thread can explain, or Windows said it is suspending.
    SLEPT
}

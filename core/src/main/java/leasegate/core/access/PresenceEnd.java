package leasegate.core.access;

/// Why a gate no longer counts the human as present (see Presence).
public enum PresenceEnd {
    /// The passphrase has not been typed by hand since the gate started.
    NOT_STARTED,
    /// The presence period, counted from the passphrase, is over.
    PERIOD,
    /// Nobody used this computer's own keyboard or mouse for the idle limit.
    IDLE,
    /// The screen or the session was locked (or disconnected).
    LOCKED,
    /// The computer slept.
    SLEPT,
    /// The gate ended it (its own lock, say).
    ENDED
}

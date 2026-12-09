package leasegate.core.access;

/// What approving a request takes from the human, once a duration is chosen (`LeaseRules.proof`).
/// Every key and click counted here comes from this computer's own keyboard or mouse: a key or click a
/// program sends is never an answer (see leasegate-frame's PhysicalInput).
public enum Proof {

    /// F2 or a click on Approve.
    KEY,

    /// The same, from a human known to be here: someone typed the passphrase with their own keys within
    /// the presence period and has used this computer since (see Presence). When that is not so, the
    /// passphrase is asked instead, and typing it starts presence again.
    PRESENCE,

    /// The passphrase, every time.
    PASSPHRASE
}

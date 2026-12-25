# Spec E: Thread-Safe Background Simulation
Status: DRAFT — highest technical risk.
Near players: physical MC entities (~60-100 cap).
Unloaded: worker thread on immutable Snapshots -> Command Queue back to main thread.
## Open questions
- Snapshot serialization format & cost per town.
- Which systems simulate offline: production only? also citizen needs?
- Command queue backpressure & conflict resolution.

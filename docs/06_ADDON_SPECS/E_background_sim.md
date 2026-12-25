# Spec E: Thread-Safe Background Simulation
Status: DRAFT — highest technical risk.
Near players: physical MC entities (~60-100 cap).
Unloaded: worker thread on immutable Snapshots -> Command Queue back to main thread.

## TIERED CITIZEN MODEL (added 2026-12-25 per DEC-014 — target: thousands of citizens)
- Tier 0 (physical): real MineColonies citizen entities, only near player, hard cap ~60-100.
  Full AI/pathfinding/animation. Materialized on approach, despawned/stored on distance.
- Tier 1 (ghost): loaded chunks but far from player. Citizen = data object (stats, job,
  needs, position, schedule) ticked by lightweight logic — NO entity, NO pathfinding AI.
  Work simulated abstractly (job progress per tick-budget, travel = distance/speed over time).
  Materializes into Tier 0 when player comes within radius (with position/state handoff).
- Tier 2 (background): unloaded colonies. Whole-colony Snapshot -> worker thread ->
  Command Queue (original Spec E design). Production, needs, morale drift, births/deaths.
- Central city at scale: majority of citizens live permanently in Tier 1/2; Tier 0 is a
  "viewport" into the city, not the city itself. Small colonies: mostly Tier 1 when
  nearby-ish, Tier 2 when away.

## Key design consequences
- Materialization/dematerialization handoff must be lossless (inventory, job state, stats).
- Ghost citizens need deterministic-but-cheap movement model (graph/path distance, not A*).
- Worker-thread work must never touch live MC objects (immutable snapshots in, queued commands out).
- Save format: ghost citizens are data (SavedData/JSON), physical ones are entities — need a
  single citizen-id namespace bridging both.

## Measured results (Spike B, 2026-12-25 — see 13_P0_SPIKE_RESULTS.md)
Pure-data benchmark (`spike_b/GhostCitizenBenchmark.java`, JDK 21, no MC objects):
- **Tick:** 10k ghosts = 0.216 ms/tick (0.4% of the 50 ms budget) · 50k = 0.877 ms · linear O(1) per citizen, no A*, no neighbor queries.
- **Memory:** ~393 bytes/ghost → 10k ≈ 3.8 MB, 50k ≈ 18.8 MB, 100k ≈ 37.5 MB.
- **Save:** binary ≈ 176 B/citizen (10k = 12.5 ms), JSON ≈ 411 B/citizen (10k = 20.6 ms, 50k = 73 ms ✗).
  → **Binary/NBT-style format + chunked dirty-flag incremental saves are MANDATORY above ~25k citizens.**
- **Verdict: the data layer is NOT the bottleneck — DEC-014 "thousands of citizens" confirmed safe.**
  Remaining unknowns are MC-integration overhead (attachments/sync) and materialization thrashing →
  re-measure in dev env with real MineColonies colonies before the first scale milestone (new P0 in tracker).

## Open questions
- Snapshot serialization format & cost per town. (Partly answered by Spike B: binary format, ~176 B/citizen.)
- Which systems simulate offline: production only? also citizen needs?
- Command queue backpressure & conflict resolution.
- Ghost movement model — straight-line + schedule (validated cheap in Spike B), or precomputed path graphs for realism?
- Materialization radius & thrashing prevention (hysteresis) — now the #1 residual scale risk (R8).
- Can MineColonies' own citizen system run in a reduced "virtual" mode, or do ghosts
  live entirely in our data layer until materialized? (DEC-013: no mixins — must use API.)
- NEW: MC-integration overhead per ghost (attachment cost, data sync) — measure in dev env.

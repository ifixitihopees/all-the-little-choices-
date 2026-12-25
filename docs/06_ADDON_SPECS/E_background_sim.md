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

## Open questions
- Snapshot serialization format & cost per town.
- Which systems simulate offline: production only? also citizen needs?
- Command queue backpressure & conflict resolution.
- NEW: ghost movement model — straight-line + schedule, or precomputed path graphs?
- NEW: materialization radius & thrashing prevention (hysteresis).
- NEW: can MineColonies' own citizen system run in a reduced "virtual" mode, or do ghosts
  live entirely in our data layer until materialized? (DEC-013: no mixins — must use API.)

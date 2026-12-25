# Risk Register
| ID | Risk | Severity | Mitigation |
|---|---|---|---|
| R1 | ~~Mod availability on 1.21.1 NeoForge~~ RESOLVED 2026-12-25: all verified OK (02_MOD_LIST.md). Residual: Buoyancy Tweaks is beta-stage; keep High Seas/Aero Ship Buoyancy as fallback | LOW-MED | Dev-env test before locking versions |
| R2 | Multithreaded sim race conditions / desync | HIGH | Spec E design review before coding; heavy logging; kill-switch to disable offline sim |
| R3 | 9 eras x 7 levels content volume | HIGH | Generate sub-level templates; prioritize eras 1-4 first |
| R4 | Mesh-based wall geometry breaks builder pathfinding | MED | Ship fallback block approximations; spike early |
| R6 | Loconautics deep-mixins into Create/Sable/Simulated — any update can break the whole rail layer | MED | Pin exact versions in pack; watch upstream releases; test in dev env before updating anything |
| R7 | Strictly-ARR mods (Waterworks, Sable: Physics Compat) — modpack bundling rights unconfirmed | LOW-MED | Check CF distribution rights pages manually; ask authors on Discord if unclear; never re-host jars |
| R5 | Data component interop between Create parts & our metallurgy | MED | Prototype smallest possible loop before building the rest |
| R8 | Thousands-of-citizens scale (DEC-014): even Tier 1 ghost citizens could flood tick/save IO; materialization thrashing near player | HIGH | Tiered model in Spec E v2; prototype ghost tick cost early (measure!); hysteresis on materialize radius; hard caps + profiling gates before each scale milestone |
| R9 | DEC-013 constraint (no mixins/coremods/invasive reflection) may block features that other mods achieve via mixins (e.g., runtime blueprints for procedural buildings) | MED | Public-API spike first (doc 12 P0); if blocked: targeted GPL fork or upstream feature request per DEC-013 escape hatch — never ad-hoc mixins |
| R10 | MineColonies upstream (GPL, large team) changes APIs between versions, breaking our addon | MED | Pin versions (pack = frozen); watch upstream releases; addon tests against pinned MC version only |

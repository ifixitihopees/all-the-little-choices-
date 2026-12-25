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

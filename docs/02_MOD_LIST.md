# Mod List & Compatibility Matrix — VERIFIED 2026-12-25
Status legend: OK = verified on 1.21.1 NeoForge | ? = needs verification | X = known blocker

## Foundation (KEY INSIGHT: "Sable" is the base physics engine mod)
| Mod | Role | Status / Notes |
|---|---|---|
| Sable | Rapier/Rust physics pipeline; "sub-levels" move with physics. BASE for Aeronautics, Waterworks, Loconautics, Buoyancy Tweaks | OK — PolyForm Shield 1.0.0 (noncompete; us = SAFE, see 08_LICENSES.md) |
| Sable: Physics Compat | Compat tags for ~100 mods (floating, friction, bounciness, weight) — DIRECTLY feeds our Spec B | OK — NumberOneRiker |
| Sable Cars | Driveable physics-simulated cars (GeckoLib) | OK — optional flavor |
| Sable Addons hub | sable-addons.com/addons — browse ecosystem | reference |

## Rail & Aeronautics
| Mod | Role | Status / Notes |
|---|---|---|
| Create | Core — needs 6.0 for Loconautics | OK — code MIT, assets ARR (08_LICENSES.md) |
| Create Simulated | HARD DEPENDENCY of Loconautics (1.3); bundled in Create Aeronautics bundle | OK — MIT code / ARR assets |
| Create Aeronautics | Planes, cars, balloons, airships via Sable | OK — ryanhcode, up to 1.3.3 for 1.21.1 |
| Create: Loconautics | MAKES CREATE TRAINS WORK AS SABLE SUB-LEVELS. Needs Create 6.0 + Sable 2.0 + Simulated 1.3. Deep mixins = pin versions | OK — MIT code / ARR art+lang. Source dive DONE -> Spec G |
| Create: Aviate | Wing blocks, engines, propellers for realistic planes (Create + Aeronautics addon) | OK — Hatchette & RankkuKebab |
| Create Aeronautics: Buoyancy Tweaks | Fluid mass in contraptions, hydrogen, gas cells, hoses | OK — jreynolds72 (GitHub; beta-stage) |
| Create: High Seas | Flooding + buoyancy for large Aeronautics ships | OK — alternative/complement to Buoyancy Tweaks |
| Aero Ship Buoyancy | Hull-style buoyancy by Sable mass | OK — lightweight alternative |
| Create Coasters 2.0 | Coaster physics | OK — Modrinth 2.0, 1.21.1 NeoForge |
| Create: Coasters Simulated | Another coaster physics addon | OK — compare vs Coasters 2.0, pick one |
| Aviacoustics | Real engine sound recordings for Aviate | OK — polish |

## Sea
| Mod | Role | Status / Notes |
|---|---|---|
| Waterworks | Nautical expansion for Sable: ships, submarines, water physics | OK — ALL RIGHTS RESERVED, no source; confirm modpack rights (ACTION) |

## Space
| Mod | Role | Status / Notes |
|---|---|---|
| Create: Creating Space | Contraption rockets, planets, cryo propellant | OK — 1.21.1 files exist (1.7.13-1.7.19) |

## Factories & Utility
| Mod | Role | Status / Notes |
|---|---|---|
| Multiblocked2 | Visual multiblock machines | OK — mc1.21.1-21.1.2-neoforge (KilaBash) |
| KubeJS + KubeJS Data Component | Scripting / data components | OK (standard) |
| Structurize | Blueprints for MineColonies | OK — LDT Team |
| Create: Rubberworks | Rubber factory (replaces dried kelp) — airship/tire material | OK — candidate for Era 5+ | 

## Civilization
| Mod | Role | Status / Notes |
|---|---|---|
| MineColonies | Workers/citizens | OK — GPL-3.0, official 1.21.1 line (unofficial 26.1.2 port exists if we ever upgrade) |
| Custom Standalone Addon | Citizen stats, colony segments | OURS |

## OUR custom mods (confirmed needed)
1. Parametric Metallurgy (Spec A)
2. Realistic Properties layer (Spec B) — Sable: Physics Compat may cover much of this; verify before building
3. Colony Segments (Spec C)
4. Citizen Stats & Inheritance (Spec D)
5. Background Sim (Spec E)
6. Building Scaling (Spec F)
7. NEW: MineColonies x Trains compat — citizens riding Create/Loconautics trains (Spec G)

## Open decisions
- [ ] Create Coasters 2.0 vs Create: Coasters Simulated — pick one
- [ ] Buoyancy Tweaks vs High Seas vs Aero Ship Buoyancy — pick or combine (test in dev env)
- [ ] Include Rubberworks? (rubber => airships/tires, fits progression)

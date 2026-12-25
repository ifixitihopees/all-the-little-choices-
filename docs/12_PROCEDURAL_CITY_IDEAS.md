# 12. PROCEDURAL CITY IDEAS (brainstorm 2026-12-25, user-driven)
Status: BRAINSTORM. User wants: procedural buildings, quality-driven effects,
rooms added on, era upgrades/demolition, degradation->collapse, Aviate-style
parametric parts. Builds directly on Spec C (modular segments) + Spec F (structural
integrity) + Spec D (housing quality effects).

## 1. How MineColonies buildings actually work (feasibility ground truth)
- Buildings = AbstractBuilding subclasses (IBuilding interface) with a MODULE system
  (deepwiki: ldtteam/minecolonies "Building System").
- Construction: Builder citizen + Structurize blueprint (NBT schematic) -> block-by-block
  build from a materials palette. Functional buildings MUST be built by a Builder
  (RTS-style, not worldgen).
- Custom buildings today = static schematic prefabs (style packs) or the
  "mycolonies" bring-your-own-building template repo (github.com/centmeteenvin/mycolonies).
=> Procedural variation is NOT native. It must come from OUR addon generating the
   DESIGN (rooms/furniture/modules) and feeding it through the build pipeline.

## 2. Procedural building concept ("no two builds look the same")
- Room-graph generation: a building = graph of ROOM modules (socket-based, Spec C).
  Seeded RNG picks: footprint, room mix, stair/hall layout, roof type, decoration pack.
- Era + culture skins: same room graph -> medieval timber / steam brick / modern steel /
  future arcology variants (GDD 5.G aesthetics).
- Furniture pass: rooms get filled with furniture from a weighted pool (bed quality,
  seating, lighting, heating, storage) — furniture = real blocks/items with
  DATA COMPONENTS carrying quality stats (Spec A parametric approach applies here too).
- Player freedom layer: "design charter" screen — player picks priorities
  (defensive/compact/grand/industrial) that re-weight the room graph; optional
  manual room add-ons (add-on rooms = new sockets on an existing building, Spec C).
- Implementation path (spike order):
  1. Static module set authored as schematics (medieval pack first)
  2. Addon composes modules at build time (seeded) -> hands blueprint to Builder
  3. Furniture placement pass with quality data components
  4. Player-priority weights + add-on room requests

## 3. Quality-dependent effects (ties into Spec D)
- Building quality score = materials tier + workmanship (builder skill XP, Spec D)
  + furniture quality + maintenance state.
- Effects: housing quality -> morale regen, sickness resistance, innovation ceiling,
  birthrate (Spec D drivers). Furniture quality = comfort/bonus multiplier.
- Diegetic display (GDD 5.E): appraisal board at the building; Jade tooltip
  (JadeColonies) shows quality breakdown. No abstract number-cramming UI.
- Repair loop: quality DECAYS (see 5); maintenance = citizen job or player spend.

## 4. Upgrade & demolition through the ages
- Era upgrade = socket swap: replace facade/roof/interior module with era-next variant
  (partial demolition, keep foundation = "renovation" work order).
- Full teardown: demolition work order -> salvage yields a FRACTION of materials
  (realism: 60-80% depending on tool tier & care), rubble must be hauled (Create
  belts/train cargo = satisfying cleanup gameplay).
- City evolution: abandoned buildings become ruins -> eventually cleared or
  retrofitted; city grows organically outward (road graph + zoning weights).

## 5. Degradation & structural collapse (Spec F extension)
- Integrity model: every placed block/module has support state (spans, load paths,
  material fatigue from Spec A/B). Unsupported or overloaded -> integrity decay.
- Decay triggers: weather (wind/rain erosion), neglect (no maintenance), vibration
  (trains passing nearby! Loconautics tie-in), overloading (added floors).
- Collapse staging (realism, not instant pop):
  1. Warning phase: cracking textures, dust particles, groan sounds, Jade warnings
  2. Partial collapse: worst-connected sections fall first (scripted block removal
     with falling-block physics or Sable contraption chunks for big pieces)
  3. Full collapse: catastrophic — casualties among citizens (Spec D mortality),
     inventory dropped as rubble (recoverable at a % loss)
- Performance guardrail: full physics sim only near players (Spec E cap ~60-100
  entities); distant colonies use cheap scripted decay.
- INSURANCE/policy tie: safety budget slider (doc 11 §4) reduces decay rate —
  "little choices" with real consequences.

## 6. Create: Aviate angle (user note: youtube.com/@CreateAviate)
- Aviate = aircraft-focused (configurable wing blocks, engines, propellers,
  fluids: octane-lava fuel, engine cooling). Wiki is bot-blocked; verify details
  from the mod's own docs/CF page before designing around it.
- Direct building use: LIMITED — it's planes, not architecture. But two real hooks:
  a) PARAMETRIC PARTS INSPIRATION: Aviate's configurable wings/props = proof that
     Create-family parts can be stat-driven; same pattern -> our parametric
     building parts (Spec A/B).
  b) CONTRAPTION CONSTRUCTION: Aeronautics-style physics contraptions could erect
     mega-structures (scaffold cranes, moving formwork) as an Era 6-7 play mode;
     also candidate for dramatic collapse spectacle (whole contraption falls).
- Action: watch the channel, note mechanics; test contraption-erected scaffolds
  in the dev world before committing (perf risk: physics-heavy contraptions).

## 7. Moddability audit list (user: "see how easy to modify" the liked mods)
Audit each for: source on GitHub? license (can we fork/patch)? config-driven?
addon API? activity level. Candidates:
- Trade Post (economy/train stations — biggest feature surface, must audit first)
- SupplyLines (demand<->production bridge)
- KubeJS MineColonies Events (our likely glue — check event coverage)
- MC for ComputerCraft (colony data peripherals)
- Spice of MC Life: Carrot (diet model — replace w/ our own food groups?)
- Pathfinding Edition (citizen AI — critical for commuting)
- JadeColonies (diagnostics display)
- Serene Seasons (+ Plus) (seasonal effects on buildings/citizens)
- Create Crafts & Additions (FE grid — Era 6/7 canon)
- Create: Central Kitchen (food industry)
- mycolonies template repo (bring-your-own-building starter)
Output: table appended to 10_MOD_CANDIDATES.md with moddability column.

## 8. Open questions
1. Blueprint pipeline: can Structurize accept runtime-generated schematics, or do we
   bypass it with our own builder-AI integration? (spike needed)
2. Module granularity: room-level sockets (Spec C) vs whole-building variants?
3. Does MineColonies' module system natively support add-on rooms, or do we hack it?
4. Collapse physics: scripted blocks vs Sable contraptions vs hybrid? (perf!)
5. Rubble/salvage economy: how much material loss is "realistic but not punishing"?
6. Multi-building city graphs: road/path planning ownership (MC paths vs Desires Paths mod)?

## Priority sketch
P0: moddability audit of liked mods (unblocks everything)
P0: Structurize runtime-blueprint spike (feasibility gate for ALL of this)
P1: medieval room-module set + seeded composition MVP
P1: quality score -> Spec D effects loop
P2: furniture data components; add-on rooms
P2: degradation model + scripted collapse staging
P3: era renovation/teardown; Aviate contraption construction experiments

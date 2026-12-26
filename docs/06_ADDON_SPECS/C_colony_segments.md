# Spec C: Modular Colony Segments & 9x7 Scaling
Status: DRAFT
Core + Socket-Based Modular Segments via Structurize blueprints + JSON metadata.
Powered segments accept era energy: Create SU -> FE -> High-Density Conduits.
## Open questions
- Socket schema definition (positions, allowed segment types, power interfaces).
- How segments interact with MineColonies building AI/pathfinding.

---

## Addendum 2026-12-26: room-socket granularity + dual-mode composition (DEC-026, D7 CONFIRMED)

**Granularity locked: room-level sockets** (NOT whole-building variants — see doc 15 D7
explanation: ~35 rooms x era skins covers thousands of layouts vs ~270 hand-authored schematics).

**Three composition modes — ALL produce the same output** (room graph -> flattened into ONE
runtime-generated blueprint -> Builder citizen builds it; Spike A pipeline, doc 13):

1. **AUTO — "meet requirements"**: player (or the colony itself) states requirements
   (house N citizens, heating level, workshop, sanitation, defense...) and a seeded room-graph
   generator composes a layout satisfying them. Requirements vocabulary = Spec D needs/quality
   stats + doc 11 policy sliders — the same numbers the morale loop reads.
2. **CHARTER** (doc 12 §2): player picks priority weights (defensive/compact/grand/industrial);
   generator composes; player reviews and can swap individual rooms before building.
3. **MANUAL**: player picks rooms directly from the module catalog and snaps them onto the
   socket grid. **Rooms can be added LATER over time** — solar room, extra bedroom, bigger
   living room — each addition = a new socket connection on the existing graph, executed as a
   renovation work order (doc 12 §4: partial demolition, keep foundation) + Spec F load-path
   check on the new connection.

**Soft-era synergy (DEC-019):** requirements are era-invariant; the MODULES that satisfy them
evolve. "Provide power" is the same socket in Era 2 (steam-driven) and Era 7 (solar + FE);
socket schema stays stable while the catalog is era-gated/era-adaptive to the player's average era.

**New open questions:**
- Requirement-satisfaction approach: constraint-graph solver vs weighted sampling (start weighted,
  upgrade if needed).
- Renovation structural interface: load path through a NEW socket connection (Spec F integration).
- Catalog size per era (how many room modules before variety feels exhausted?).
- Auto mode for EXISTING buildings ("colony needs 2 more bedrooms") vs new builds only at first?

---

## Addendum 2 (2026-12-26): mixed-era energy, vertical sockets, per-room state

### Two parallel connection layers
Structural sockets (walls/floors/roofs — load paths, Spec F) AND utility sockets
(power/heat/water — a separate graph). Rooms snap structurally; utilities connect
independently. A retrofit can rewire utilities WITHOUT touching structure.

### Mixed-era energy = first-class (user question 2026-12-26: steam + electricity together)
- Utility sockets carry an energy TYPE: steam heat, SU, FE, HD conduit...
- Rooms declare accepted types; ONE building may run a MIX (Era-2 steam core + Era-7
  electric additions) — exactly how real buildings are retrofitted.
- Converter rooms (heat exchanger, boiler-turbine, transformer) are the ONLY bridges
  between types; no direct steam->FE flow.
- Shortfalls are per-type: an unfueled boiler kills steam heat even if the FE grid is
  fine — unless a converter path exists.
- Retrofit work order = replace utility segments (cheap) vs structural renovation
  (expensive). Soft-era (DEC-019): old rooms keep old energy until the player rewires.

### Vertical circulation (stairs)
- Sockets are 3D: floor/ceiling as well as wall. Stairs/shafts/elevators = modules with
  vertical sockets; an Era-6+ elevator fills the SAME shaft socket as a stairwell.
- Generator constraint: every room must be REACHABLE (graph connectivity check);
  manual mode gets a validator warning on unreachable rooms (citizen pathfinding —
  Spec G / Pathfinding Edition dependency).
- Storey count bounded by Spec F load paths + bracing modules.

### Per-room semi-separate state (user question 2026-12-26 — YES, room = state unit)
- Each room carries: furniture quality (data components — Spec A pattern applies to
  furniture too), wear/maintenance state, cleanliness, heating source, occupancy.
- Building-level score = AGGREGATE: weighted average + BOTTLENECK rule — the worst room
  caps specific effects (a squalid bedroom hurts that sleeper's morale, not the whole
  building; a rat-infested storage drags overall hygiene).
- Spec D consumption: citizen morale/sickness computed from their ROOM (sleep) and
  workplace — not one building number. JadeColonies tooltip shows the per-room breakdown.
- Maintenance = per-room repair work orders (janitor job); cost scales with furniture tier.
- Perf (Spec E): room state = small fixed struct (quality/wear ints + flags),
  event-driven + low-frequency updates, chunked saves — Spike B precedent (~393 B per
  citizen) says thousands of rooms are affordable.

### Scale ceiling
Room graphs cover houses -> workshops -> small factories. "Absolutely massive"
(rocket assembly halls) = a HIGHER tier: mega-structure assembly -> **Spec H**
(new stub, sequenced Era 6-7).

---

## Addendum 3 (2026-12-26): socket schema v0 + medieval room catalog v0

First concrete Spec C design pass — turns the DEC-026 granularity decision into an
authorable schema + the era-1 module list. Design level; locked when the first
generated building flattens through Spike A.

### Socket schema v0

**Grid & footprints.** Rooms occupy footprints on a 1-block grid. Standard medieval
module = 5x5 exterior (3x3 interior + walls); large modules = 7x5 / 9x7 (the original
Spec C title scale = two room bays). Odd dimensions keep wall sockets on consistent
offsets so neighbors align without fudging.

**Socket kinds** (every room exposes N/E/S/W wall sockets + floor + ceiling):
- `door` — walkable passage; unmatched = entry/exit to outside
- `window` — light share, not walkable; unmatched = exterior light
- `sealed` — structural wall port for workshops/factories (conveyor/chute passes later)
- `utility` — power/heat/water connector; declares `accepts: [steam_heat, su, fe, hd, water, ...]`
  (the addendum-2 energy-type layer — converter rooms are the only type bridges)
- `vertical` — stair/elevator shaft; aligns across storeys (Era-6 elevator fills the
  SAME socket as a medieval stairwell)

**Connection rules.** Rooms connect where sockets meet: door<->door, window<->window,
sealed<->sealed, utility<->utility (same type only). Unmatched sockets become exterior
walls. Composition auto-matches facing sockets; MANUAL mode snaps rooms onto the grid
and the validator reports unmatched pairs.

**Reachability & stability.** Graph must be connected from the entry door (validator;
citizen pathfinding = Spec G dependency). Storeys bounded by Spec F load paths +
bracing modules; freestanding rooms need lateral support (adjacent room or brace).

### Medieval room catalog v0 (12 rooms)

| id | footprint | satisfies (tags) | energy | furniture set (DEC-028 hook) | maint. | notes |
|---|---|---|---|---|---|---|
| `foyer` | 5x5 | entry, shelter | — | bench, coat rack | light | REQUIRED first room; anchors the graph |
| `living_room` | 5x5 | shelter, morale, heat | steam_heat | table, chairs, shelf | medium | hearth = heat SOURCE room; morale hub |
| `bedroom_small` | 5x5 | sleep_2 | steam_heat | bed, wardrobe | medium | furniture quality -> sleeper morale (Spec D) |
| `bedroom_large` | 7x5 | sleep_4 | steam_heat | 2 beds, wardrobe, chest | medium | |
| `kitchen` | 5x5 | food_process, heat | steam_heat | stove, prep table, sink | heavy | cleanliness-sensitive; cuts spoilage |
| `pantry` | 5x5 | food_storage | — | shelves, jars | light | validator hint: near kitchen |
| `storage` | 5x5 | item_storage | — | racks, crates | light | hygiene BOTTLENECK room (DEC-027 example) |
| `workshop` | 5x5 | craft, job | steam_heat (later SU) | workbench, tool rack | heavy | `sealed` machine sockets for Create later |
| `bathroom` | 5x5 | sanitation | steam_heat (hot water) | tub, basin | medium | water socket; bedroom adjacency bonus |
| `latrine` | 3x3 | sanitation (cheap) | — | bench | heavy (cleaning) | era-appropriate cheap variant |
| `stairwell` | 3x3 | vertical | — | — | light | REQUIRED for storeys >= 2 |
| `guard_post` | 5x5 | defense | — | rack, barricade | light | wall-adjacent placement bonus |

Era-adjacent candidates (menu expansion, NOT v0): `well` (water source), `barn`
(animal/farm era), `church` (grand morale). Skins (DEC-026/019) re-texture any room
per era — layout logic unchanged.

**Furniture quality hook (DEC-028):** each furniture set references furniture items
carrying Spec A material-quality data components. Room's starting furniture quality =
weighted mean of its furniture items' qualities; repair cost scales with tier (fine
furniture + heavy-wear room = expensive janitor work orders -> Spec D consumption).

### Dual-mode consumption (AUTO / CHARTER / MANUAL)
All three modes emit the SAME room-graph JSON:
`{rooms: [{id, pos, rot, skin}], connections: [{a, b, socket}], utilities: [...]}`
-> flatten via Spike A into ONE runtime blueprint. Requirement vocabulary = the
`satisfies` tags + Spec D stat numbers (same numbers the morale loop reads).

### Validator rules v0 (composition-time checks)
1. Entry exists (foyer with an exterior door)
2. Graph connected from entry; every `sleep_n` bedroom reachable via doors/stairs
3. sleep_n >= requirement (AUTO/CHARTER) or warn (MANUAL)
4. Heating coverage: every heated room has a utility path to a heat-source room
5. Sanitation adjacency WARNING (bathroom/latrine within 2 rooms of a bedroom)
6. Pantry-kitchen proximity hint
7. Storey load paths (Spec F) + lateral support for freestanding rooms
8. No fully sealed habitation (bedroom/living room needs >= 1 window)

### Open questions resolved / deferred
- RESOLVED: generator approach = weighted sampling first (constraint solver only if needed)
- RESOLVED: era-1 catalog size = 12 rooms (skins multiply variety; revisit when variety exhausts)
- DEFERRED: auto-mode for EXISTING buildings ("colony needs 2 more bedrooms") — new builds first, v1

### Next steps (Spec C build order)
socket schema -> JSON schema file -> graph generator prototype -> flatten a generated
5-room house through Spike A -> in-world builder test. (Hut registration + client assets
done 2026-12-26 — see doc 13 §Custom building milestone.)

---

## Addendum 4 (2026-12-26): player customization layer — multi-slot walls, decor anchors, insulation (DEC-029)

User directive: "make sure the player can add extra couches/chairs to the living room,
add or remove windows, a wall can have multiple things, add an insulation factor — a
really solid base that's easy to add things to." All four are schema-level, not code
features: the room definition gains three systems, and every future addition
(new room/furniture/wall type) is a DATA ENTRY, not Java.

### 1. Wall strips — a wall can hold MANY elements
Addendum 3's one-socket-per-face is upgraded: each wall face is a **strip of slots**
(slot width = 1 grid unit; a 5-wide wall = 5 slots). Each slot holds one element:

| element | slots | notes |
|---|---|---|
| `wall` | 1 | default; thermal coeff from MATERIAL tier (Spec B) |
| `door` | 1-2 | walkable; 2-wide = carriage/gate ready |
| `window` | 1 | light + aesthetics, LOW insulation; type is era-gated data |
| `sealed` | 1 | factory port (conveyor/chute) |
| `arrow_slit` | 1 | defense-era window variant |

- **Add/remove windows = retrofit work orders** (mason/glazier job, materials = glass
  + frame with Spec A quality) — cheap, structural untouched, same philosophy as the
  DEC-027 utility retrofits. Load-bearing changes (widen door, remove wall) still
  route through Spec F load-path checks + bracing.
- Wall strips are part of the room's SAVED state — a renovated window persists.

### 2. Decor anchors — "add extra couches, chairs, or something"
Every room definition carries **anchor points**: floor anchors (grid cells) + wall
anchors (mount points for shelves/paintings/torches). Two furniture layers:
- **Default set** (from the room catalog) — pre-placed at anchors when built.
- **Player extras** — ANY catalog furniture whose `fits` tags match the room's tags
  (`living`, `sleeping`, `workshop`, ...) placed on FREE anchors. Capacity is
  physical: a 3x3 latrine has 2 anchors; you cannot sofa it into a lounge.
- Furniture items are REAL ITEMS (DEC-028 furniture-maker industry produces them):
  craft/buy a couch -> place it in the room (consumes the item) -> comfort rises.
  The industry chain literally feeds the home.
- New room status fields (extends Addendum 2's per-room state):
  `comfort` (sum of placed items' comfort values, quality-weighted) and
  `aesthetics` (quality x count-within-capacity x cleanliness).
  Spec D morale reads: f(comfort, cleanliness, lighting, heating, crowding).
- Decor items can carry modifiers: curtains (+insulation night), shutters
  (+insulation when closed), rugs (+comfort, -cleanliness speed), plants (+aesthetics).

### 3. Insulation factor — thermal realism with teeth
Per-room `insulation` is DERIVED, not hand-set:
- Each wall element has a **U-value** (thermal transmittance) = element type x material
  tier — Spec B's material properties (thermal conductivity data component) are the
  source numbers; placeholders tuned in dev world per the D8 real-simulation rule.
- `room_heat_loss = sum(element U x area) x deltaT x volume_factor`
- Interior adjacency: a wall shared with a HEATED room gets effective U x ~0.3
  (heat sharing) — compact layouts are genuinely warmer; corner rooms bleed.
- Windows are the tradeoff knob: more glass = more light + aesthetics, more heat loss.
  Era-gated window data: shuttered/oiled-cloth (medieval, mediocre) -> glass panes
  (rich) -> double glazing (far era). Shutters/curtains as decor items give the
  player mid-game insulation tuning without rebuilding.
- **Fuel consequence (Addendum 2 energy layer):** heat-source rooms burn fuel
  proportional to their heating zone's total loss; poor insulation = bigger boiler
  demand per winter. Serene Seasons integration (DEC-020): winter deltaT spikes make
  insulation the difference between a cozy hall and a frozen bedroom — bottleneck
  rule (DEC-027) means ONE poorly insulated room tanks that sleeper's morale.
- Retrofits: interior insulation lining / window upgrades = work orders (era-gated
  materials), matching the cheap-retrofit philosophy.

### 4. Extensibility rule — solid base, easy to add to
- **Everything is data**: rooms, furniture, wall elements, window types, insulation
  materials = JSON catalog entries with `era_min/era_max` (soft-era gating is DATA,
  DEC-019 — not separate schemas).
- **Additive-only schema versioning**: `schema_version: 1`; new fields are optional
  with defaults; old saves/composites keep loading.
- **Positional, never hardcoded**: anchors/slots are coordinates in the room data —
  a modpack addon can add a room type or furniture family without touching atlc_core.
- New content checklist = (1) JSON catalog entry, (2) blueprint/skin, (3) done.
  Java only for genuinely new MECHANICS.

### Example shape — living_room (illustrative, not final data)
```json
{
  "schema_version": 1,
  "id": "living_room",
  "era": {"min": 1},
  "footprint": [5, 5],
  "tags": ["habitation", "living"],
  "satisfies": ["shelter", "morale", "heat"],
  "walls": {
    "north": [{"slot": 1, "element": "window", "window_type": "pane"},
              {"slot": 3, "element": "window", "window_type": "pane"}],
    "south": [{"slot": 2, "element": "door"}],
    "east":  [{"slot": 0, "element": "wall"}],
    "west":  [{"slot": 4, "element": "utility", "accepts": ["steam_heat"]}]
  },
  "anchors": {
    "floor": [{"pos": [1, 1], "default": "table"}, {"pos": [3, 1], "default": "chair"}],
    "wall":  [{"mount": "north", "slot": 2, "default": "shelf"}]
  },
  "furniture_pool": ["sofa", "armchair", "rug", "bookshelf", "painting", "candles"],
  "insulation": {"derived": "from_walls"}
}
```
(omitted slots default to `wall`; windows on north wall = 2 light sources on ONE wall —
the "a wall can have multiple" case, by construction.)

### Validator additions (extends Addendum 3 rules 1-8)
9. Anchor capacity: placed furniture count <= free anchors (no overlap)
10. Slot capacity: elements fit the wall strip (door needs its width, etc.)
11. Heating coverage (rule 4 upgraded) computes loss WITH insulation — a draughty
    room may fail coverage even next to a hearth (it needs more heat output)

### Cross-references
Spec B (material thermal conductivity = U-value source) · DEC-020 Serene Seasons
(winter deltaT) · DEC-027 (per-room state + cheap retrofits) · DEC-028 (furniture
items are the industry's output) · Spec D (morale formula consumes comfort) ·
Spec F (structural wall changes).

---

## Addendum 5 (2026-12-26): advanced geometry — face grids, thick walls, volumes, roofs, supports (DEC-030)

User question batch: different flooring/rug types · 3-block-wide windows · multiple-
block-thick walls · window over window · "bad insulation but super thick is okish" ·
irregular shapes (not just rectangles / same height) · angled rooms · taller/shorter
sections · volume vs heat output · open concept · internal beam vs pillars by span +
material quality/quality · roof pitch angles · house sections at different heights.

### 1. Face grids replace 1D strips (multi-span everything)
A wall face is a **2D slot grid** (width x height in blocks; height = room height).
Elements occupy rectangles in block units:

| element | size (w x h) | notes |
|---|---|---|
| door | 1x2 | MC-standard; 2x2 = grand/carriage |
| window | 1x1, 2x1, **3x1** | wide = panoramic; era-gated glass data |
| tall window | 1x2, 2x3 | clerestory / hall windows |
| stacked windows | two 1x1 rows | "window on top of window" = just two slots, different rows |
| sealed / arrow_slit | 1x1 | as Addendum 4 |

- **Wide openings need lintels (Spec F):** a 3-wide window/door removes load-bearing
  wall -> generator/validator requires a lintel beam above the opening (material +
  Spec A quality sets max unsupported span). No floating walls, ever.
- Openings are still saved state; add/remove = retrofit work orders (as DEC-029).

### 2. Layered wall assemblies — thickness + series resistance
Walls are **assemblies of 1-3+ block-thick layers**, each layer = material (Spec B
conductivity k) + thickness t:
- `R_layer = t / k`; `R_total = sum(R_layers)`; `U = 1 / R_total` — real series
  physics. **"Bad insulation but super thick" IS okish** — thick cob/earth (low R
  per block) at 2-3 blocks can beat thin modern-ish assembly. Exactly the user's
  intuition, as math.
- Example (placeholder, D8-tuned): stone 1blk (k~1.0) + air cavity + timber 1blk
  -> modest R; same stone at 2blk + straw-bale inner -> strong R. Castle keeps =
  thick walls + small windows = cold-but-defensible; merchant halls = thin + glassy
  = warm-but-fragile. Real tradeoffs, no single best.
- Wall thickness affects: insulation, footprint accounting (thick outer walls eat
  interior or expand footprint — room data chooses), Spec F load (thicker = stronger
  + heavier), and cost/material tonnage.

### 3. Flooring + coverings (two layers)
- **Floor element** (permanent, per room or per cell): dirt, clay, wood planks,
  stone, brick, parquet... -> aesthetics + insulation (stone floor = cold feet,
  wood = warm; ground-floor-on-earth vs upper-floor-over-cellar differ).
- **Coverings** (movable decor): rugs/carpets/tapestries on floor/wall anchors —
  +comfort, +small insulation, -cleanliness speed. Rugs are the DEC-028 furniture
  industry's soft-goods line.
- Between storeys: ONE physical slab, two logical faces (floor of room above =
  ceiling of room below) — insulation counts the slab once.

### 4. Irregular massing — yes; angled VOLUMES — honest constraint
- **Irregular outlines: YES.** The room graph is a placement graph, not a rectangle:
  L/T/cross/U layouts fall out of room positions; sections can be **different
  heights** (per-room `height`: 3/4/5/6 blocks — great hall + single-storey wing);
  **projections** attach to walls (bay window = 1-deep bump with its own window
  slots + floor + skirt roof; porches, stoops).
- **Angled room volumes: NO for v1 — and here's why honestly:** voxel rooms are
  axis-aligned boxes; rotating a room volume 45° breaks socket alignment, load
  paths, and blueprint flattening for marginal gain. Angled APPEARANCE is still
  fully available at block level: stair-block walls, pitched roofs, diagonal
  silhouettes in the blueprint (the pipeline places arbitrary block patterns).
  True diagonal grids = future open question, not worth the schema risk now.

### 5. Volume vs heat output — computable, and it matters
- `room_volume = interior_area x height` (computable from room data).
- `heat_demand = U_envelope x envelope_area x deltaT + ventilation_losses`
  (per-season via DEC-020; tall rooms have HIGH envelope-to-volume ratio =
  cathedral halls are genuinely hard to heat; low cozy rooms are cheap to heat).
- Validator rule 12: each heated room's demand <= its zone's heat-source output
  (hearth/stove/furnace kW data) — else "underheated" status (Spec D morale/sickness).
- Loft/attic trick: roof-space headroom converts to usable volume (storage/bedroom
  variant) — attic heat behaves differently (roof surface dominates losses).

### 6. Open concept — supported as a connection type
- Room connections gain `open` (wide arch, no door element) and `wall_removed`
  (structural opening WITH lintel per rule 1).
- Physical space merges; **heating zone merges** (one volume, one demand);
  per-room STATE stays separate (comfort/aesthetics per room, morale reads zone
  temperature). Tavern = open by default; family great-room = charter weight
  `open_concept` (CHARTER mode priority, DEC-026).

### 7. Internal supports — beam vs pillar by span + material (Spec F interface)
- Spec C asks Spec F: "does this span hold?" Spec F answers with the required
  support: `none | beam(m, q) | pillar(m, q) | arch(m, q)` where m = material,
  q = Spec A quality (quality raises max span/strength — parametric structure).
- Beams: free floor space, finite span (oak ~6 blk, iron ~12 blk, steel further);
  pillars: unlimited but OCCUPY a slot (traffic/layout cost — placement conflict
  with doors/windows/anchors, validator rule 13).
- Decorative layer: carved/marble pillars = +aesthetics (status symbol), rough
  pine = functional. Same Spec F math, different skin.

### 8. Roof system — pitch, per-section, attic
- Roofs are **cap modules** (not rooms): bottom-edge sockets attach to room tops;
  `pitch` is DATA (rise/run: flat < shallow < standard < steep < cathedral, or
  numeric degrees); type is era-gated: thatch, wood shingle, slate, tile, metal.
- **Per-section roofs:** each room/section attaches its own roof at ITS height +
  pitch -> stepped massings, cross-gables, intersecting ridges emerge naturally
  ("some of house is x tall, others y" = per-room height + roof attachment, by
  construction).
- Roof material = triple tradeoff: insulation (thick thatch is actually a GOOD
  insulator — real physics), durability/weather (slate wins), FLAMMABILITY
  (thatch burns — fire risk is a realism feature), weight (Spec F load + cost).
- Roof = usually the largest loss surface -> roof insulation is a top-tier upgrade
  path (under-thatch lining, slate-over-felt, etc.).

### Validator additions (extends rules 1-11)
12. Heat demand vs zone output (rule 4 upgraded with volumes + insulation)
13. Span supports: every unsupported span has its beam/pillar/arch (Spec F)
14. Lintels over every opening wider than the wall material's unsupported span
15. Anchor/slot capacity on 2D face grids (extends rule 9-10)

### Dev-tool note: seeing 3D (honest capability statement)
Systematic/structural 3D reasoning (grids, load paths, layered physics, schemas) is
strong; AESTHETIC intuition is weak — generated layouts could be monotonous or
clunky and we couldn't SEE it. Mitigation: validators catch impossibilities,
charter weights + presets force variety, and — proposed next dev tool — a
**blueprint viewer** in tools/panel/ (three.js, renders .blueprint NBT in 3D,
rotate/screenshot) so every generated building can be visually reviewed in the
self-test loop instead of flown blind.

### Addendum 6 (2026-12-26): 1-block shell, merged gable roofs, physical stair skins (DEC-032)

User review of the first rendered buildings: "the walls are a bit thick" +
"see if it can make angled walls and roofs". Three changes:

1. **Shell/thermal decoupling.** `shell_thickness` (building-level, default 1,
   max 2) is what gets voxels; the layered assembly stays as R/U physics data
   (the future builder attaches the stack as block data). Placement spacing
   uses shell → rooms share a 1-block wall instead of 3-block thermal walls
   with air gaps between (measured: all wall runs = 1 across 5 buildings).
2. **Merged roof heightfield.** One roof surface over the union footprint
   (per-room prisms removed): `top(x,z) = max(h_room + 1 + gable(x,z))` over
   covering rooms; gable-end triangles fill with wall material (measured: 0
   air cells in gable zones); ridge/eave/flat = full blocks. Mixed-height
   massings (townhouse h=3..5) get stepped plates + intersecting slopes at
   room junctions (east/west stair facings appear exactly there).
3. **Physical stair skin.** Slope cells become real stair blocks serialized
   as blockstate strings (`minecraft:spruce_stairs[facing=south,half=bottom]`);
   facing = uphill direction (MC semantics: "the direction the full-block side
   faces", wiki-verified). Blueprint palette entries carry NBT `Properties`
   compounds so the real reader reconstructs orientation. MATERIALS maps each
   design roof material to a physical stair analog (thatch→spruce_stairs
   classic MC look, wood_shingle→oak, slate→deepslate_tile, clay_tile→
   terracotta, cut_copper→cut_copper_stairs).
   **Gap:** `atlc:` design materials have no vanilla stair — the DO/Macaw's
   physical mapping (P0 blocker) must supply angled variants for full design
   purity; until then skins use analogs and the roof mass keeps the design
   material (thermal story stays honest).

Also in Addendum 6: steampunk era (Create-inspired copper palette + steel
beams span 10), samples townhouse_medieval + atelier_steampunk, `render_check.py`
vision tool (PNG renders + thickness/roof-profile/gable-air/stair-facing
census), wedge rendering in both viewers (rotated InstancedMesh per facing).
Diagonal room grids remain NO-for-v1 (DEC-030).

### Cross-references
Spec B (k values, material strength) · Spec A (quality raises span/insulation tiers)
· Spec F (lintels, supports, roof load, thickness) · Spec D (underheated status)
· DEC-020 (seasonal deltaT) · DEC-028 (rugs/soft goods) · DEC-029 (retrofits,
anchors).

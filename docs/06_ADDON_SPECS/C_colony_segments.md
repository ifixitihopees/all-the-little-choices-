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

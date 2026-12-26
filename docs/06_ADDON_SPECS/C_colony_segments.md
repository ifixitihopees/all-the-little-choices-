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

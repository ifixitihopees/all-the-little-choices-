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

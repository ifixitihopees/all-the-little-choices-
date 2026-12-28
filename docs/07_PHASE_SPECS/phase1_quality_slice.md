# PHASE 1 SPEC — The Quality Slice (vertical slice #1)

Status: **DONE — 2026-12-27, runtime-proven on a real MC 1.21.1 dev server:
QUALITY SLICE PASS 14/14 (DEC-036).** All four kill criteria verified in-world;
results logged in 04_DECISION_LOG.md DEC-036 + 05_TASK_TRACKER.md. Next slice:
Phase 1b (live-citizen happiness bridge), specced when started.

This is the ONE deep spec for Phase 1. Everything below is plain language first;
code follows the same names.

## What we're building (plain language)

A building is made of rooms. Rooms have stats. Stats add up to a building quality.
Building quality changes how citizens feel. That's the whole slice — but it's the
root of the entire cascade (doc 16 §4). If this chain works, Phases 2-7 have a
foundation. If it doesn't, we learn that in days, not years.

```
room stats -> building quality -> citizen stats -> (Phase 2: colony/nation status)
```

## Kill criteria (from doc 16 §10 — what "done" means)

1. A room's stats visibly change a citizen's stats, in a real running server world.
2. Citizen stats survive a save/load round-trip (DEC-021a folded in).
3. Every material in a composed building maps to a REAL block — no `atlc:` tokens
   turning into AIR (the old P0 blocker, resolved by design: doc 16 §8).
4. Adding a new room type or material requires ZERO code changes — data only.
   Proven by adding one room type + one material via JSON after the fact.

## The four moving parts

### 1. Data catalogs (the extensibility contract)

Two JSON catalogs ship in the mod jar and can be overridden by datapacks:

- `data/atlc_core/quality/materials.json` — every material: thermal conductivity
  (k-value, W/m·K), display name, color, era gating, and **physical block** — the
  real registered block id this material becomes in the world (`minecraft:oak_planks`,
  etc.). This is the design→physical mapping, in data, registered once.
- `data/atlc_core/quality/rooms.json` — every room type: id, display name, category
  (residential/workshop/storage/...), base comfort, furniture slots, heat demand,
  era gating, what needs it satisfies.

Rules: `schema_version` on every catalog; new fields optional with defaults
(additive-only, same rule as the Python schemas); unknown ids in a building =
validation error with a readable message, never a crash.

### 2. The quality model (pure Java, no Minecraft imports)

Plain classes, no game code — testable, reusable by the Python tools and future
addons, and the thing Phase 2 (colony/nation status) aggregates:

- `ATLCMaterial` — loaded from catalog: id, k-value, physical block, era.
- `ATLCRoomType` — loaded from catalog: id, comfort, slots, heat demand, era.
- `ATLCRoomInstance` — one room of a type, with its wall assembly (material layers),
  furniture quality (0-100), and computed stats: thermal resistance R (series sum
  t/k per layer), U-value (1/R), comfort score, heat balance vs demand.
- `ATLCBuildingComposition` — a set of room instances; computes the building quality
  index (weighted room qualities + bottleneck rule from DEC-027: one terrible room
  drags the score). CACHED, recomputed only on change (perf budget §7).
- `ATLCQualityMath` — every formula in one place (tuning never means hunting).

### 3. Citizen stats (small core, many inputs — Q1 confirmed)

`ATLCCitizenStats`: morale, housing satisfaction, health, fatigue, job XP, and
skill levels (bricklaying, woodwork registered as data — extensible list). Stats are
plain numbers 0-100 (XP unbounded), stored per citizen.

`ATLCInfluenceEngine`: the cascade in code. Given a citizen's housing (building
quality + room stats they occupy) and work (job quality), it moves stats toward
targets at bounded rates — never instant jumps, so changes are legible over days
(educational pillar: you SEE the cost of a choice accumulate).

Persistence: NBT write/read (Minecraft's own format) so stats survive save/load —
kill criterion 2. Phase 1b attaches these to real MineColonies citizens via the
engine's public happiness API (verified in the 1.21.1 jar: `IHappinessModifier`,
`ICitizenHappinessHandler.addModifier`, NBT-serializable) — housing quality becomes
a happiness modifier the engine itself includes in its happiness calculation.
No mixins, DEC-013-compliant.

### 4. The lab (dev-only verification, same pattern as ATLCGrowthLab)

`ATLCQualityLab` — runs at server start when `qualityLab=true` in config, on a real
server, re-run-safe:

1. Load both catalogs; assert counts > 0.
2. Compose a small building (3-4 rooms) purely from catalog data.
3. Assert every room material resolves to a registered block (kill criterion 3).
4. Build two citizens: one housed well, one housed badly. Run the influence engine
   N days. Assert their stats diverge in the expected direction (kill criterion 1).
5. Write stats to NBT, read back, assert equality (kill criterion 2).
6. Print a PASS/FAIL report like the growth lab's 50-check format.

## What is explicitly NOT in Phase 1

- Colony/nation aggregation (Phase 2)
- Apartments/vertical density, heat deepening, seasons (Phase 3)
- Research/universities (Phase 4)
- Worker training/expansion (Phase 4)
- Room-definition tool (Phase 3)
- Live citizen attachment UI; Phase 1b does the happiness-API hookup, UI later
- Enemies, multiplayer, narrative axes (later phases)

## Extensibility checklist (user directive: "easy to expand upon")

- [ ] New room type = one JSON entry, no code. (Proven in lab step: add a test room
      type at runtime via a catalog override and compose with it.)
- [ ] New material = one JSON entry, no code.
- [ ] New citizen stat = add field to ATLCCitizenStats + one influence rule; the
      NBT save/load and lab report pick it up automatically via reflection-free
      explicit lists (simple, greppable).
- [ ] New building type = a composition of room types; no new classes.
- [ ] Phase 2 reads ATLCBuildingComposition quality indices directly — the aggregate
      is the same object the lab verifies.
- [ ] Python tools can read the same catalogs (shared JSON vocabulary) — the
      generator keeps working as a design tool against real data.

## File layout

```
src/main/java/com/allthechoices/core/quality/
    ATLCCatalogs.java        loads + validates both JSON catalogs (Gson, bundled w/ MC)
    ATLCMaterial.java        material record (id, k, physical block, era)
    ATLCRoomType.java        room type record
    ATLCRoomInstance.java    a room: type + wall assembly + furniture -> stats
    ATLCBuildingComposition.java  rooms -> cached quality index
    ATLCCitizenStats.java    citizen stat block + NBT round-trip
    ATLCInfluenceEngine.java stats movement (the cascade, bounded rates)
    ATLCQualityLab.java      dev-only server-start verification
src/main/resources/data/atlc_core/quality/
    materials.json
    rooms.json
```

Package `quality` is deliberately separate from `building` (existing MineColonies
registration code) — the quality model must stay MC-free so it's testable and
portable; only the lab and the Phase 1b bridge touch Minecraft/MineColonies.
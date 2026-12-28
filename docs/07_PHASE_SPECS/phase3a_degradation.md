# PHASE 3A SPEC — Degradation (poorly built degrades faster)

Status: **DRAFT — awaiting user review (2026-12-27).** No code written yet.
One-deep-spec rule: this is the ONE spec for milestone 3A. The Architect's Table
(DEC-038) gets its own spec AFTER 3A ships (milestone 3B).

Scope source: DEC-041 (degradation requirement, user-directed), DEC-037/DEC-043
(batch quality = the input decay scales from), DEC-027 (per-room state), doc 16 §10
(Phase 3 candidates), doc 12 §5 (degradation brainstorm — model-first, no collapse
scripting yet).

## What we're building (plain language)

Phase 2B proved that **good builds are better**: a master's bricks make better rooms
and happier citizens. Phase 3A is the flip side: **bad builds crumble.** Every room
gets a **condition** (0-100, like a health bar for the building itself). Condition
starts at 100 when the room is finished and wears down day by day — but the rate
depends on how it was built:

- **Apprentice labor + cheap materials** → fast rot. A poorly built shack needs
  constant repair or it becomes a slum.
- **Master work + durable materials (stone, concrete)** → lasts generations.

Worn condition feeds straight back into the cascade we already have: a worn room
scores worse → housing satisfaction drops → colony status drops. And a **repair**
action restores condition, which gives maintenance and workers a real, ongoing job —
cities must be tended, not just built once. This is the "every choice has a cost"
loop at building scale: cut corners at build time and you pay for it every day after.

```
build quality (batch + materials) ──→ decay RATE
condition (0-100, per room) ──→ room quality ──→ citizen housing satisfaction
        ↑                                        ──→ colony status
        └── repair (restores condition)
```

## Grounding (verified in the codebase, not assumed)

- `ATLCRoomInstance` (quality package) already caches stats and invalidates on
  mutation — condition slots in the same way (new cached field, `withCondition()`
  invalidates, `quality()` consumes condition).
- `ATLCQualityMath` is the single formula home (doc 16 rule) — all decay math goes
  there, nothing new invents formulas elsewhere.
- `WallLayer` already carries nullable `Double batchQuality` (Phase 2B) — decay rate
  reads it directly; `avgBatchQuality()` already exists.
- `ATLCMaterial` is pure data parsed from `data/atlc_core/quality/materials.json`
  with an additive-only rule (unknown fields ignored, `schema_version` on catalog) —
  a new optional `durability` field follows the exact same pattern as `era_min` did.
- `ATLCStatusStore` (status package) is the persistent ledger with explicit NBT,
  additive-only schema (currently version 1), dirty-flag batching, and proven
  save/load round-trips (Phase 2A, 22/22) — condition persistence rides this.
- `ATLCInfluenceEngine.DailyInputs` already takes housingQuality — the worn-room →
  citizen link needs NO new engine work, it just receives a lower number.
- Lab pattern to mirror: `item/ATLCBatchLab.java` (report style, fixtures,
  re-run-safe, config-gated `[DEV]`).

## What gets built

### 1. Material durability (data-only, additive)

`materials.json` gains an optional `durability` field per material (0-100, higher =
lasts longer). Missing field = catalog default **50** (fully backward compatible —
every existing material entry keeps working untouched). Starting values (data-tuned,
not code): oak planks ~25 (rots), stone ~65, concrete ~85, insulation board ~60.
`ATLCMaterial` record + `fromJson` gain the field; `ATLCCatalogs` unchanged in shape.

This also sets up the user's stated ambition (era materials = better insulating AND
longer-lasting: wood → brick → concrete) without building it now — it's data.

### 2. Condition on the room (pure model)

`ATLCRoomInstance` gains a mutable `condition` (0-100, default 100 = brand new):

- `withCondition(double)` — setter, invalidates cached stats.
- `quality()` now applies `ATLCQualityMath.roomQualityWithCondition(base, condition)`
  — a worn room of identical design scores worse than a new one. Formula lives in
  `ATLCQualityMath` only (proposal: neutral 100, linear-ish penalty scaled so a
  0-condition room loses a substantial but not fatal chunk of quality — exact curve
  tuned at build time against the kill criteria).
- `repairTo(double condition, Double repairBatchQuality)` — restores condition;
  records that the repair's own batch quality matters (a master repair lasts longer
  than a slap-shod patch — modeled as a smaller future wear multiplier or bonus,
  decided at build time; the API accepts it either way).
- Backward compat: a room constructed the Phase 1/2 way simply starts at 100.

### 3. The wear engine (pure, daily — never per-tick)

New pure class `quality/ATLCWearEngine`:

- `advanceDay(ATLCRoomInstance room, ATLCCatalogs catalogs)` and
  `advanceDays(room, catalogs, int days)` — decrements condition.
- Decay rate (formula in `ATLCQualityMath`): `wearPerDay = BASE_WEAR *
  (1 - resilience/100)` where `resilience` blends the room's build quality
  (batch/workmanship, already in room quality) with the average material durability
  of its wall layers (thickness-weighted). `BASE_WEAR` tuned at build time so the
  kill-criterion separations below are comfortably met.
- Optional `exposure` multiplier input (default 1.0) — the hook seasons (DEC-020)
  and weather will plug into later. **Not built out in 3A**, just wired so adding
  seasons is data/config, not surgery.

### 4. Persistence (ledger, additive schema bump)

`ATLCStatusStore` gains a `rooms` section: room id (string) → condition + build
snapshot (avg batch quality, durability snapshot, day last decayed). `SCHEMA_VERSION`
1 → 2, **additive-only**: an old save with no `rooms` section loads with every room
at condition 100 (new-build default); condition data simply wasn't tracked yet.
Room-id convention: lab fixtures use readable ids (`ATLC-Wear-Apprentice-1`); the
binding to real MineColonies building blocks is a later milestone (noted, not built).

Perf rule honored: decay advances on a daily cadence via the existing
event-driven recompute pattern — zero cost when nothing changed, one cheap pass
when a day ticks. No per-tick anything (doc 16 §7).

### 5. Dev lab: `ATLCWearLab` ("WEAR LAB")

New config flag `wearLab` (default true, `[DEV]`), mirroring `ATLCBatchLab`. Runs at
ServerStartedEvent, config-gated, vanilla-NeoForge (no MineColonies guard needed —
pure model + store). Report line: `WEAR LAB: PASS (n/n)`.

## Kill criteria (all five must be green, with real numbers in the report)

| # | Proves | Test | Target |
|---|--------|------|--------|
| 1 | **Quality → decay rate** | Apprentice-batch oak room vs master-batch room, same design, run N days | Clear separation, Δ ≥ 25 condition points (exact N tuned so both survive the run) |
| 2 | **Materials matter** | Same batch quality, oak room vs stone/concrete room, same days | Durable material measurably higher condition (Δ ≥ 15) |
| 3 | **Condition → people** | Worn room's quality drops → housing satisfaction drops → colony quality-of-life drops, via the EXISTING influence engine + status cascade | Monotonic: worn < new, at every rung |
| 4 | **Persistence + backward compat** | Condition survives store NBT round-trip exactly; a schema-v1 save with no rooms section loads with condition 100 | Exact equality; no crash on old saves |
| 5 | **Legibility** | Describe string says why it's decaying and how fast | e.g. `"Worn 42/100: apprentice batch + oak (~0.18/day) — repair recommended"` |

**Regression, same run:** QUALITY SLICE 14/14 + BRIDGE 11/11 + STATUS 22/22 +
BATCH QUALITY 9/9 must all stay green.

## Explicitly OUT of scope (so we don't rush — each has its own future home)

- **Seasons / weather effects** (DEC-020) — exposure multiplier is the hook only.
- **Visual wear** — no cracked textures or block-state changes; condition is a stat
  for now. (Fits the "nothing visual yet" reality; visuals come as a later pass.)
- **Collapse / rubble** (doc 12 §5) — condition floors at 0; no scripted collapse.
- **Repair labor economy** — the API accepts repair batch quality, but the actual
  "worker shows up with materials and fixes it" gameplay is the Architect's Table
  (3B) and beyond.
- **Real MineColonies building binding** — rooms in the ledger are keyed by string
  id; wiring to actual engine buildings is a later milestone.
- **Heat deepening** (per-floor zones) — untouched this milestone.

## Honest timeline note

3A is model-sized like 2A/2B were: spec → build → lab run → verify → commit.
Expect roughly **one build session + one verify/fix session** (2A and 2B each took
about that, with the 4-minute fresh-world boot as fixed overhead). The Architect's
Table (3B) is genuinely bigger — engine automation recon first, then its own spec —
and should NOT be estimated from 3A's pace. We are not rushing; each phase proves
one loop end-to-end before the next one starts.

## File layout (new + edited)

```
src/main/java/com/allthechoices/core/quality/
    ATLCWearEngine.java          NEW — daily decay (pure)
    ATLCRoomInstance.java        EDIT — condition field, repairTo, quality() consumes it
    ATLCQualityMath.java         EDIT — wear formula + roomQualityWithCondition (single home)
    ATLCMaterial.java            EDIT — optional durability field
    item/ATLCWearLab.java        NEW — dev lab, 5 kill criteria
src/main/java/com/allthechoices/core/status/
    ATLCStatusStore.java         EDIT — rooms section, schemaVersion 2 (additive)
src/main/java/com/allthechoices/core/Config.java   EDIT — wearLab flag
src/main/resources/data/atlc_core/quality/materials.json  EDIT — durability values
docs/04_DECISION_LOG.md          — DEC-044 on execution
docs/05_TASK_TRACKER.md          — status updates
```
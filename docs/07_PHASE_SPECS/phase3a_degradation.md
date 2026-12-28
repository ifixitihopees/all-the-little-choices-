# PHASE 3A SPEC — Degradation (poorly built degrades faster)

Status: **DRAFT v2 — awaiting user review (2026-12-27).** No code written yet.
REVISED same day per user: "3a degradation should be visual to some extent, like you
have one well built wall while the other falls apart" → **wear is now VISIBLE**:
tiered wall blocks + generated textures + a Wear Yard demo (section 6, kill
criterion 6). One-deep-spec rule: this is the ONE spec for milestone 3A. The
Architect's Table (DEC-038) gets its own spec AFTER 3A ships (milestone 3B).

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

**And you can SEE it (revision v2/v3).** The Wear Yard spawns two walls side by
side — an apprentice-built oak wall and a master-built stone wall — pre-aged 60
in-game days: the oak is visibly weathered with cracks appearing while the stone
stands pristine, and the oak keeps creeping worse day by day (slow crumble, per
user). Step it forward with a dev command to watch it fall apart. First look at
real, visible consequences of a choice.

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
ServerStartedEvent, config-gated. Report line: `WEAR LAB: PASS (n/n)`.

### 6. Visual wear — tiered wall blocks + the Wear Yard (revision v2, user-directed)

**The block.** One new custom block `atlc:wear_wall` with two blockstate properties:
`material` (oak / stone / concrete — the demo set, data-extensible later) and
`condition_tier` (0-4: pristine → weathered → worn → crumbling → ruined, derived
from the room's condition value). Built as base cube + a hair-larger overlay cube
with a crack texture whose opacity/density grows per tier — the standard
damage-block technique, pure blockstate/model JSON, no engine hacks (DEC-013 safe).

**The textures — generated, not hand-drawn.** New `tools/generator/wear_textures.py`
(PIL 13.0 verified available; follows the `render_check.py` vision-check precedent):
3 stylized 16×16 base textures (oak planks, stone, concrete — our own pixel art, GPL)
+ 4 transparent crack overlays (seeded RNG, deterministic). Written to
`src/main/resources/assets/atlc/textures/block/wear/`; wired into `run_all.sh` with
validity checks (size, alpha, unmapped = failure — same discipline as the blueprint
generator). Blockstate + model JSONs generated by the same script (15 states,
models shared per tier where sensible).

**The Wear Yard (the funny part) — SLOW CRUMBLE (revision v3, user-directed).**
On ServerStartedEvent (config-gated; works on the headless dev server AND the
singleplayer integrated server — to be confirmed on client), the yard builder places
two 5×3 walls near spawn, seeded with the wear engine's own condition values after
a simulated age (default **60 days**, config `wearYardAgeDays` — lowered from 150 so
the decay reads as slow and gradual, not instantly ruined): apprentice oak starts
visibly weathered (~tier 2, cracks appearing, wall still standing) and master stone
starts ~tier 0 (pristine). Every in-game day the yard re-syncs blockstates to live
condition — the oak creeps a tier worse over weeks; seeded-random chunks pop out
only at the worst tiers (3+), so the walls stay recognisable walls as they age.
Deterministic seed = reproducible decay. Which wall is which is self-evident
(oak vs stone) and stated in the startup report. The full "falls apart" state is
still proven in the LAB (kill criterion 6 ages the oak to tier 4 programmatically);
the yard's default look is the slow burn the user asked for.

**The dev command.** `/atlc_wear_age <days>` ages the yard on demand (RegisterCommandsEvent,
/dev-gated by the same config flag) so the player can WATCH the oak degrade step by
step — small steps (`/atlc_wear_age 10`) show the slow burn; a big step (`/atlc_wear_age
100`) jumps to the full crumble for comparison.

**How the user sees it.** First real visible content of the project: launch the dev
client (`client` run config verified present in build.gradle), open a world with
`wearLab=true`, walk to spawn. RISK noted: first client launch downloads MC assets
and needs a display — if that's rough, fallback is the log-asserted blockstates
(kill criterion 6 proves the swap programmatically) + a screenshot pass later.
**This is also the stepping stone to real-building wear**: the tiered-block system
built here is what later milestones bind to actual MineColonies buildings.

**Build-language clarification (user question, recorded so it's never ambiguous):**
the shipped mod is **pure Java** — Python (`wear_textures.py`) is a DEVELOPMENT-TIME
brush only: it generates the PNG textures + blockstate/model JSONs, which are
committed as plain data files and shipped inside the mod jar. Players never need
Python; the game never runs it. Same precedent as the blueprint generator (DEC-033)
and `render_check.py`.

**Grounding additions (verified 2026-12-27):** `client` run config exists in
build.gradle; PIL 13.0.0 on Python 3.14; `tools/generator/run_all.sh` suite pattern
exists for generated assets. **To verify at execution:** ServerStartedEvent fires on
the integrated (singleplayer) server; 1.21.1 blockstate property limits (two enum
properties = fine); model overlay rendering.

## Kill criteria (all five must be green, with real numbers in the report)

| # | Proves | Test | Target |
|---|--------|------|--------|
| 1 | **Quality → decay rate** | Apprentice-batch oak room vs master-batch room, same design, run N days | Clear separation, Δ ≥ 25 condition points (exact N tuned so both survive the run) |
| 2 | **Materials matter** | Same batch quality, oak room vs stone/concrete room, same days | Durable material measurably higher condition (Δ ≥ 15) |
| 3 | **Condition → people** | Worn room's quality drops → housing satisfaction drops → colony quality-of-life drops, via the EXISTING influence engine + status cascade | Monotonic: worn < new, at every rung |
| 4 | **Persistence + backward compat** | Condition survives store NBT round-trip exactly; a schema-v1 save with no rooms section loads with condition 100 | Exact equality; no crash on old saves |
| 5 | **Legibility** | Describe string says why it's decaying and how fast | e.g. `"Worn 42/100: apprentice batch + oak (~0.18/day) — repair recommended"` |
| 6 | **Visual wear is REAL** | Yard walls' blockstate `condition_tier` matches the wear engine's condition (asserted in log); lab ages the oak to tier 4 → seeded-random blocks missing; stone wall stays tier 0-1; at the DEFAULT yard age (60d) the oak is visibly weathered but standing (tier 2) | Every swapped blockstate asserted equal to expected tier; blocks-missing count deterministic across runs; slow-burn default state asserted |
| 6b | **The user can SEE it** | Dev client opens a world, yard at spawn, `/atlc_wear_age` crumbles the oak live | Visual confirmation from user (the whole point) |

**Regression, same run:** QUALITY SLICE 14/14 + BRIDGE 11/11 + STATUS 22/22 +
BATCH QUALITY 9/9 must all stay green.

## Explicitly OUT of scope (so we don't rush — each has its own future home)

- **Seasons / weather effects** (DEC-020) — exposure multiplier is the hook only.
- **Real-building visual wear** — 3A builds the tiered-block SYSTEM + demo yard;
  binding wear visuals to actual MineColonies buildings is a later milestone.
- **Collapse / rubble** (doc 12 §5) — condition floors at 0; blocks pop out in the
  yard for comedy, but no scripted structural collapse.
- **Repair labor economy** — the API accepts repair batch quality, but the actual
  "worker shows up with materials and fixes it" gameplay is the Architect's Table
  (3B) and beyond.
- **Real MineColonies building binding** — rooms in the ledger are keyed by string
  id; wiring to actual engine buildings is a later milestone.
- **Heat deepening** (per-floor zones) — untouched this milestone.

## Honest timeline note

3A is model-sized like 2A/2B were, plus a visual layer: spec → build → lab run →
verify → commit. Expect roughly **two build sessions + one verify/fix session**
(the texture generator + blockstates/models + yard + command is more surface than
2B; the 4-minute fresh-world boot is fixed overhead, and the first dev-client
launch may add an asset download). The Architect's Table (3B) is genuinely bigger —
engine automation recon first, then its own spec — and should NOT be estimated from
3A's pace. We are not rushing; each phase proves one loop end-to-end before the
next one starts.

## File layout (new + edited)

```
src/main/java/com/allthechoices/core/quality/
    ATLCWearEngine.java          NEW — daily decay (pure)
    ATLCRoomInstance.java        EDIT — condition field, repairTo, quality() consumes it
    ATLCQualityMath.java         EDIT — wear formula + roomQualityWithCondition (single home)
    ATLCMaterial.java            EDIT — optional durability field
    item/ATLCWearLab.java        NEW — dev lab, kill criteria 1-6
src/main/java/com/allthechoices/core/building/
    ATLCWearWall.java            NEW — tiered wall block (material + condition_tier props)
    ATLCWearYard.java            NEW — spawns/ages the demo walls (MC side)
    ATLCBlocks.java              EDIT — register wear_wall block + item
src/main/java/com/allthechoices/core/ (ATLCCore.java)
    ATLCWearCommand.java         NEW — /atlc_wear_age <days>, config-gated
src/main/java/com/allthechoices/core/status/
    ATLCStatusStore.java         EDIT — rooms section, schemaVersion 2 (additive)
src/main/java/com/allthechoices/core/Config.java   EDIT — wearLab, wearYardAgeDays flags
src/main/resources/data/atlc_core/quality/materials.json  EDIT — durability values
src/main/resources/assets/atlc/textures/block/wear/*.png  NEW — generated (PIL)
src/main/resources/assets/atlc/blockstates/wear_wall.json NEW — generated
src/main/resources/assets/atlc/models/block/wear_wall/*.json NEW — generated
tools/generator/wear_textures.py NEW — texture + blockstate/model generator
 tools/generator/run_all.sh       EDIT — wire in wear texture suite
 docs/04_DECISION_LOG.md          — DEC-044 on execution
 docs/05_TASK_TRACKER.md          — status updates
```
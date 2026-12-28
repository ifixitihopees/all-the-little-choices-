# PHASE 2 SPEC — Status + Skills (the ladder goes up, the loop closes)

Status: **PHASE 2 COMPLETE — 2026-12-27.** Milestone 2A runtime-proven: **STATUS LAB PASS
22/22** (DEC-042); Milestone 2B runtime-proven: **BATCH QUALITY LAB PASS 9/9** (DEC-043).
2A built the colony/nation status cascade + persistent ledger (`status` pure metrics/store +
`colony` SavedData wrapper + event-driven collector + re-attach-on-load). 2B built material
batch quality — the labor→materials→housing→citizens loop (skill→batch→room→citizen, batch
riding on an ItemStack data component, era gate, legible describe). Both green on a fresh
world with regression **QUALITY 14/14 + BRIDGE 11/11 + STATUS 22/22** in the same run. This
was the ONE deep spec for Phase 2; **next = Phase 3** (doc 16 §10: Architect's Table / batch
production, per-room condition/degradation, seasons, heat deepening).

Scope source: doc 16 §10 ("Phase 2 — Status + skills: colony status aggregation,
nation status metrics, builder skill tracks, research-gated materials") + DEC-037
(material batch quality = first-class Phase 2 piece) + DEC-039 carry-overs (modifier
weight tuning, re-attach-on-load).

## What we're building (plain language)

Phase 1 + 1b proved the bottom rungs of the cascade: rooms → building → citizen →
the game's own happiness number. Phase 2 does two things:

**UP (Milestone 2A) — the ladder goes up.** Citizens' stats roll up into a COLONY
STATUS (how well are these people living?), and colonies roll up into a NATION
STATUS (how strong is the whole country?). Two colonies with the same people but
different housing must produce different colony numbers; colonies with different
numbers must produce different nation numbers. This also completes the bridge from
Phase 1b: a citizen's saved stats must survive a server restart, and their housing
effect must be re-attached automatically (the engine forgets it — we remember).

**DOWN (Milestone 2B) — the loop closes.** Right now a brick is a brick: the catalog
says what it IS, but every stack is equally good. Phase 2b gives produced materials
a BATCH QUALITY (0-100) driven by the worker's skill, their tools, the workshop they
work in, and the era's technology. A master bricklayer's bricks make better walls
than an apprentice's — same material, different batch — and better walls make
happier citizens. That is the whole loop the project is named for: **every little
choice, from a worker's practice to a citizen's mood.** Builder skill tracks
(bricklaying, woodwork — the ids already exist in the Phase 1 catalog) become real:
they rise with practice and they change what the world gets built from.

```
UP:   citizen stats ──→ colony status ──→ nation status ──→ (gates advancement, Phase 4)
DOWN: worker skill + tools + workshop + era ──→ batch quality ──→ room quality ──→ citizen stats
```

## Grounding (verified this session, not assumed)

Public API facts confirmed by javap against the cached 1.1.1457-1.21.1-snapshot jar:

- **Colony enumeration:** `IServerColonySaveData.getOrComputeSaveData(level).getColonies()` — proven in BridgeLab.
- **Citizen enumeration:** `colony.getCitizenManager().getCitizens()` → `List<ICitizenData>` — proven in BridgeLab.
- **Family links exist in the engine (free for generational stats):**
  `ICitizenData.getChildren() / getSiblings() / getParents() / getPartner() /
  isRelatedTo() / doesLiveWith() / setIsChild() / onDeath()`. Households are
  trackable without new engine work.
- **Citizen ↔ building links:** `getHomeBuilding() / getWorkBuilding()`.
- **Colony-level persistence hooks:** `IColony.getColonyTag()` (NBT) + `markDirty()`;
  colony save data round-trips through `IServerColonySaveData`.
- **Happiness handler:** `addModifier / resetModifier / getModifier / getModifiers /
  processDailyHappiness / read / write` (DEC-039). `ICitizenManager.injectModifier(...)`
  also exists for colony-wide injection.
- **Building/citizen "events"** (`BuildingBuiltEvent`, `CitizenBornEvent`, …) are the
  engine's internal colony-story event system (ResourceLocation event ids), NOT a
  public subscribe bus → our status recompute must be driven by OUR change
  notifications + a dirty flag, not by waiting for engine events.
- **Phase 1 assets ready for this phase:** `ATLCCitizenStats` already carries skill xp
  (ids `atlc:bricklaying` / `atlc:woodwork` registered) + `skillLevel = floor(sqrt(xp/50))`
  + educationLevel + NBT round-trip. Material catalog already carries `era_min` per
  material (data foundation for era gating). `ATLCQualityMath` is the single formula
  home. `ATLCInfluenceEngine.DailyInputs` is an additive input record.

**Runtime-verify list (exact signatures at execution time, per the no-guessing rule):**
NeoForge persistent-storage API for our own store (SavedData — confirm exact class/method
names in the 1.21.1 NeoForge jar); whether writes to `getColonyTag()` persist across
save cycles (if yes, colony status can ride the colony's own save; if no, our store
is authoritative); `ICitizen.getID()` for keying the citizen store.

## Milestone 2A — The Ladder Goes Up (status cascade + bridge completion)

### What gets built

**New pure package `com.allthechoices.core.status` (no Minecraft imports, like `quality`):**

1. **`ATLCColonyStatus`** — one per colony. Metrics (0-100 unless noted):
   - `qualityOfLife` — blend of member housing satisfaction + health + morale.
   - `productivity` — from job xp + skill levels of members.
   - `population` (count), `households` (count — family links, engine gives it free).
   - `buildingQuality` — average registered ATLC composition quality where the colony
     has any (Phase 2: lab-registered; real placed-building mapping deepens Phase 3).
   - Aggregation = population-weighted averages of `ATLCCitizenStats`. NBT write/read
     (same explicit pattern as citizen stats). Adding a metric = one field + one line
     (extensibility rule holds).
2. **`ATLCNationStatus`** — one per world (single nation v1, doc 16 §9.2). Metrics:
   - `standardOfLiving` (avg colony qualityOfLife), `industry` (avg productivity),
     `knowledge` (avg education — stays ~0 until schools exist; shape now, input later),
     `infrastructure` (colony building quality aggregate + colony count),
     `reach` (colony count; other-planet colonies later).
   - Population-weighted across colonies. NBT write/read.
3. **`ATLCStatusStore`** — our persistent store (NeoForge persistent data; runtime-verify
   exact API). Holds: colony status by colony id, nation status, and **citizen stats by
   (colony, citizen id)** — the citizen-stats store is what makes 2A's re-attach
   requirement possible. Batched dirty-flag writes (never per-tick). Cleanup pass for
   dead citizens' entries.

**Bridge completion (`bridge` package + a small MC-touching collector):**

4. **Re-attach on load (DEC-039 carry-over):** on server start, walk colonies
   (save-data enumeration, proven), load each citizen's stats from the store, and
   re-attach `ATLCHousingHappinessModifier` from the persistent stats. The engine
   drops our modifier on load (its `VALID_HAPPINESS_MODIFIERS` is not extensible);
   our store is the source of truth. The lab proves this with a simulated restart.
5. **Weight tuning (DEC-039 carry-over, Q1 ANSWERED 2026-12-27 → DEC-040):** the
   engine pre-populates ~10 default modifiers (weights 1-4) that dilute our housing
   modifier at weight 1.0. **User direction:** housing is a strong, **always-present**
   voice but **never as essential as food** (the engine's food modifier is w3), and its
   importance is **season-dependent** (more in winter, less in summer). Design:
   - Base housing weight **2.0** — below food (w3), above the quiet defaults (school /
     mysticalsite w1). A meaningful voice, clearly under food.
   - Modifier **always attached** (never removed) — "always close": housing is always a
     live concern for every citizen.
   - **Season multiplier** on the weight: baseline **1.0** in Phase 2 (seasons don't
     exist yet), rising in winter / falling in summer. The multiplier keeps housing
     **below food even at its winter peak** (food is always the more essential need).
     Real seasons wire this up in Phase 3 (Serene Seasons, DEC-020); exact multipliers
     tuned in the lab / Phase 3.
   - The lab measures the well-vs-poor happiness gap and confirms housing sits **below
     food but above the quiet defaults**, always present.
6. **Collector (new `colony` package, MC-touching):** walks colonies + citizens via the
   verified API, feeds stats into the store, recomputes colony/nation status. Driven by
   OUR change notifications (influence-engine advances, citizen join/leave, composition
   registration) + a dirty flag — event-driven, never per-tick (perf budget §7).

**Dev-only lab `ATLCStatusLab`** (config `atlc_core.statusLab`, ServerStartedEvent,
MineColonies guard, re-run-safe via its own colony names): builds 2+ colonies, runs the
full 2A verification, numbered PASS/FAIL report in the QualityLab/BridgeLab style.

### Kill criteria 2A (what "done" means)

1. **Colony divergence:** two colonies, identical citizens, different housing quality
   → colony `qualityOfLife` diverges in the expected direction (well-housed higher).
2. **Nation divergence:** two colonies with different colony status → nation
   `standardOfLiving` diverges; `reach` tracks colony count.
3. **Persistence + re-attach:** colony status, nation status, and citizen stats survive
   NBT round-trip; **after a simulated server restart, the housing modifier is
   re-attached from persistent stats and engine happiness matches the pre-restart
   value** (DEC-039 carry-over, proven at system level this time).
4. **Event-driven, not per-tick:** status recompute fires only on change; the lab
   counts recomputes (nothing changes → zero recomputes; a change → bounded recompute).
   Perf budget §7: a recompute at 10k-citizen scale stays ≪ 1 tick.
5. **Weight tuning:** the housing modifier produces a measurable, non-dominating
   happiness gap (gap ≥ target, happiness stays under the cap, housing is a strong
   voice among the engine's defaults).

## Milestone 2B — Closing the Loop (batch quality + builder skills)

### What gets built

1. **Batch quality model (`quality` package, pure):**
   `ATLCBatchQuality` 0-100 = weighted blend of **worker skill level** (bricklaying /
   woodwork — existing skill ids), **tool quality** (0-100), **facility/workshop
   quality** (0-100), **era tech** (0-100). Formula lives in `ATLCQualityMath` (single
   home). Proposed weights (tunable, one place): skill 40% + tools 25% + facility 20%
   + era 15%. **The catalog defines what a material IS; the batch carries how good THIS
   stack is** (DEC-037 rule 1) — two stacks of "bricks" can differ.
2. **Batch on the stack:** batch quality attaches to the produced ItemStack as a data
   component (Spec A style, NeoForge data components). The lab verifies a component
   survives ItemStack NBT round-trip. **Actual production integration (a crafter/table
   producing batches) is Phase 3 — the Architect's Table, DEC-038** — Phase 2b proves
   the model and the consumption side, not the factory floor.
3. **Room quality consumes batch quality:** wall layers can carry a batch quality; room
   quality adjusts (master bricks → better room score than apprentice bricks of the
   same catalog material). **Backward compatible:** no batch data = catalog default
   (Phase 1 behaviour unchanged, all Phase 1 checks still pass).
4. **Builder skill tracks become real:** bricklaying/woodwork xp rises with work
   (influence-engine hook — `jobXpGain` already accrues job xp; skill-specific xp is
   additive), `skillLevel` already derives from xp. Skills demonstrably rise and flow
   into batch quality.
5. **Era-gated materials (research-gated, minimal):** the catalog's `era_min` is checked
   against the nation's era (a single number in Phase 2 — the real research tree is
   Phase 4). A material below its era is rejected (readably, like Phase 1's unknown-id
   failures); at/above it is accepted. **Zero code per new material — data only.**

**Dev-only lab `ATLCBatchLab`** (config `atlc_core.batchLab`): proves the 2b kill
criteria end-to-end, numbered PASS/FAIL report.

### Kill criteria 2B

1. **Skill → batch:** apprentice (low skill) vs master (high skill), same tools /
   facility / era → measurably different batch quality.
2. **Batch → room:** the same room built with master-batch vs apprentice-batch
   materials → different room quality (master higher).
3. **Full loop:** higher room quality → higher citizen housing satisfaction after the
   30-day influence run. **Labor → materials → housing → citizens, in one proof.**
4. **Era gate:** an era-2 material (insulation_board) is rejected at era 1 and accepted
   at era 2 — data-only, no code.
5. **Legibility:** a batch's quality is visible (describe/tooltip-ready string — the
   educational pillar; the in-world inspector rides Phase 3's wall work).

## What is explicitly NOT in Phase 2

- The research tree / universities (Phase 4) — era is a plain number here.
- Real placed-building → composition mapping (deepens Phase 3; Phase 2 uses
  lab-registered compositions + citizen stats, which already carry housing quality).
- The Architect's Table / batch production by crafters (Phase 3, DEC-038) — Phase 2b
  proves the model + consumption, not the factory floor.
- Generational inheritance mechanics (Phase 4) — but colony status tracks households
  now, because the engine gives family links for free (open question Q2).
- Apartments, heat deepening, seasons (Phase 3). Food/work/season influence-engine
  inputs beyond the existing slice.
- Multiplayer hardening (Phase 5) — but the store is server-authoritative data-first,
  so it doesn't block multiplayer.
- UI / tooltips / player-facing anything (legibility strings only).

## Extensibility + perf notes

- **One formula home:** batch quality formula in `ATLCQualityMath`; colony/nation
  aggregation weights in the status classes' constants — tuning never means hunting.
- **Additive-only:** new colony/nation metric = one field + aggregation line + NBT line;
  new skill = new catalog id (already data-driven); new batch input (weather, etc.) =
  additive input to the formula. Schema versions bump additively, never break.
- **Package discipline:** `status` stays MC-free (pure aggregation + NBT, like
  `quality`); MineColonies-touching collection lives in `colony`/`bridge` behind the
  class-presence guard — the mod still boots without MineColonies (kill criterion 4
  pattern, structural).
- **Perf budgets (doc 16 §7):** colony status recompute is event-driven + cached,
  O(citizens + buildings) per recompute, amortized (recomputes are rare); nation
  recompute O(colonies); citizen-stats store writes are batched dirty-flag, never
  per-tick. No feature ships without a stated budget.

## Open questions — RESOLVED 2026-12-27 (user review)

- **Q1 — How loud should housing speak?** ✅ ANSWERED (DEC-040): strong, always-present
  voice, **never as essential as food**, **season-dependent** (winter up, summer down,
  always under food). Design in §2A item 5: base weight 2.0, always attached, season
  multiplier baseline 1.0 → real seasons Phase 3.
- **Q2 — Households now, inheritance later?** ✅ CONFIRMED: colony status tracks
  families/households in 2A (engine tracks them free); inheritance mechanics = Phase 4.
- **Q3 — Single nation per world (v1)?** ✅ CONFIRMED (Organization = political pressure,
  not a simulated rival nation).
- **Q4 — Era is a plain number in Phase 2?** ✅ CONFIRMED (research tree = Phase 4).
- **Q5 — Batch production stays Phase 3?** ✅ CONFIRMED (Architect's Table produces
  batches; 2b proves the quality model + rooms consuming it).

## New requirement recorded 2026-12-27 (user) — degradation

- **DEC-041: poorly built buildings must degrade faster.** Decay rate is a function of
  build quality (batch quality + workmanship/skill + materials); low condition feeds
  back into room quality → citizen housing satisfaction → colony status. The flip side
  of 2B: 2B proves *good builds are better*, degradation proves *bad builds crumble* —
  together, "quality matters at build time AND over time."
- **Approach sketch (for review; full spec written when its turn comes — one deep spec
  at a time):** rooms/buildings carry a **condition** (0-100) that decays per game day;
  the decay rate scales inversely with build quality (cheap materials + apprentice
  labor → fast rot; master work + good batch → lasts generations). Condition feeds room
  quality, so a worn room scores worse than a new one of the same design — which gives
  repair/rebuild a real purpose and closes another "every choice has a cost" loop.
- **Placement recommendation: Phase 3, with per-room state/wear (DEC-027)** — "condition
  over time" is exactly what per-room state is for, and 2B's batch quality is the input
  it needs. A scoped earlier milestone (2C) is possible if you want it sooner; your call
  (see the timeline in chat).

## File layout (proposed)

```
src/main/java/com/allthechoices/core/
    status/                          NEW, pure (no MC)
        ATLCColonyStatus.java        colony metrics + aggregation + NBT
        ATLCNationStatus.java        nation metrics + aggregation + NBT
        ATLCStatusStore.java         persistent store (NeoForge data; runtime-verify API)
    colony/                          NEW, MC-touching (guarded)
        ATLCStatusCollector.java     walk colonies/citizens -> store -> status recompute
        ATLCStatusLab.java           dev-only 2A verification
        ATLCBatchLab.java            dev-only 2B verification
    quality/                         EXTEND (pure)
        ATLCQualityMath.java         + batch quality formula
        ATLCBatchQuality.java        NEW batch model (pure)
        ATLCCitizenStats.java        + skill-xp gain hook (additive)
    bridge/                          EXTEND (MC)
        ATLCHousingHappinessModifier.java   + weight 2.0 (DEC-040, supersedes proposed 3.0) + season-multiplier hook (baseline 1.0)
        ATLCBridgeLab.java                   (unchanged; re-verified)
```

## Execution order

2A first (it completes the cascade + the bridge promise), proven with `ATLCStatusLab`,
then 2B with `ATLCBatchLab`. Each milestone ends with a numbered PASS/FAIL report and
a same-day decision-log entry, per the process rule (DEC-035).
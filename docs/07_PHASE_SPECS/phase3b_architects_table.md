# PHASE 3B SPEC — The Architect's Table (visible block-shaping labor)

Status: **DRAFT v1 — awaiting user review (2026-12-27).** No code written yet.
One-deep-spec rule: this is the ONE spec for milestone 3B. The repair labor economy
and the layered-wall physical binding get their own homes (section 8) unless the
user opts them in here (section 3, decision D3).

Scope source: DEC-038 (the Table direction, user-directed), DEC-037 §1-3 (batch
quality + layered walls + visible labor), DEC-044 (repair API ready for 3B),
doc 16 §5/§5a/§10 (the plan), doc 17 (Phase 3B recon — static + runtime, 14/14).

## What we're building (plain language)

Phase 2B proved good labor makes good materials. Phase 3A proved bad builds crumble.
**Phase 3B is where you SEE the labor happen.**

Right now, if a citizen in your colony makes a decorative panel or a shingle, it
happens invisibly: the worker walks to their building, something crafts, and a block
appears in the stockpile. The recon (doc 17) confirmed this is how MineColonies'
built-in Domum Ornamentum automation works — and confirmed the gap the user pointed
at: **there is no table, no shaping, no moment where you watch a worker make the
thing.** The physical "Architect's Cutter" block exists but only a player ever
touches it; the colony's workers never see it.

The Architect's Table is a new building where a citizen **works at a visible table,
shaping blocks over time** — you can watch them work, see the piece take shape, and
tell whether it's an apprentice's or a master's work by the quality of what comes
out. It produces the shaped-block stock (panels, shingles, frames, posts, doors —
the Domum Ornamentum pieces) that layered walls and nice buildings are made of, and
each piece carries a **batch quality** number (Phase 2B's system) set by the worker's
skill and tools.

```
worker skill + tools + era ──→ batch quality (rides on the output stack)
        ↓
citizen shapes blocks AT A VISIBLE TABLE over time (progression, not instant)
        ↓
shaped stock (panels/shingles/frames) ──→ layered-wall construction (later)
        ↓
better materials ──→ better rooms ──→ happier citizens (the cascade, Phase 1/2)
```

The user's words (DEC-038): *"a table where you can see the worker shaping the
blocks"* and *"you SEE the labor that makes the wall."* That is the whole point —
the native system is efficient but invisible; this makes labor a thing you watch.

## Grounding (verified, not assumed)

**From the Phase 3B recon (doc 17, runtime-proven 14/14 this session):**
- The cutter machinery is **live**: 80 cutter recipes load, all resolve to
  Domum Ornamentum outputs; the sawmill's automation module instantiates, accepts a
  real recipe, and gates materials correctly (oak planks yes, cobblestone no).
- The recipes are **plain data** (`data/domum_ornamentum/recipe/*.json`) — our own
  shaped-stock recipes could be datapack JSON with zero code (doc 17 §4).
- Native automation is **off-screen**: no engine class touches the physical cutter
  block. The visible-labor gap is real. This is what the Table fills.

**From the codebase + today's jar verification (2026-12-27):**
- **Custom buildings can carry crafting modules** — `BuildingEntry.Builder` has
  `addBuildingModuleProducer(...)` (javap-verified). Our proven building pattern
  (`ATLCBuildings` / `ATLCPrototypeHut`, DEC-034) is the registration template.
- **Jobs are registerable via public API** — `IJobRegistry.getInstance()` (api);
  each native worker building has a job id (`SAWMILL_ID`, `STONEMASON_ID`, …).
- **The native crafter plumbing is in `core`, not `api`** — `AbstractJobCrafter`,
  the worker AI classes (`EntityAIWorkSawmill`), and `AbstractCraftingBuildingModule
  $Domum` all live in `com.minecolonies.core.*`. This is the one real tension with
  DEC-013 (public API only) — see decision D2.
- **Batch quality is ready** — Phase 2B's `ATLCBatchQuality` + the `batch_quality`
  ItemStack data component (DEC-043), with the skill/tools/facility/era formula.
- **The repair API is ready** — `ATLCRoomInstance.repairTo(condition,
  repairBatchQuality)` (DEC-044), explicitly left for 3B's labor economy.
- **Lab pattern to mirror** — `compat/ATLCDOReconLab.java` (just written),
  `building/ATLCGrowthLab.java` (colony creation + building placement, headless).

## The design decisions (flagged for the user — section 3)

### D1. Keep the player's cutter, or replace it?  → RECOMMEND: keep both
DEC-038 left this open pending the recon. The recon (doc 17 §5.4) proved the two
paths are fully independent: the citizen automation and the player's physical
Architect's Cutter share recipe data but nothing else. **Keeping both is cheap and
loses nothing** — players who like the instant cutter keep it; the colony's visible
labor lives at the Table. (Replacing the cutter GUI with the Table's interface is a
later polish option, not a 3B requirement.)

### D2. How the Table crafts — the one real architecture decision  → RECOMMEND: stage it, decide at build time
This is the only genuinely hard call, and it's a DEC-013 tension, so it's flagged
explicitly rather than buried:

- **Option A — wrap the native crafter.** Reuse the engine's crafter job + AI +
  crafting-module plumbing (subclass the `core` classes). Least new code for the
  plumbing; but it couples us to `com.minecolonies.core.*` (version-fragile, and a
  gray area under DEC-013's "public API only").
- **Option B — build the crafter ourselves (api-clean).** A custom `IJob` + our own
  server-side work logic that reads the DO cutter recipes **as data** (proven easy —
  doc 17), consumes inputs from the colony stockpile, and produces outputs through
  public request/stockpile APIs. More code, but fully DEC-013-clean and — importantly
  — **full control over the visible labor**, which is the entire point of 3B and
  which we have to write ourselves either way.
- **Recommendation:** a short feasibility spike at the start of the build (an hour,
  not a phase) decides A vs B on evidence, defaulting to **B** unless the spike shows
  the api-clean path is blocked. Either way, the visible-labor AI worker is ours.
  This decision is logged in the decision log when made (case-by-case per DEC-013's
  escape-hatch rule if A is chosen).

### D3. Does the repair labor economy land in 3B?  → RECOMMEND: defer to 3C (user's call)
The tracker notes the 3A repair economy ("worker shows up with materials and fixes
condition") lands around here, and DEC-044 left `repairTo()` ready for it. But the
repair loop is a **different job** (maintenance, not production) and 3B is already
the biggest milestone so far. One-deep-spec rule says: **3B = the Table (production +
visible labor + batch quality); the repair economy is a scoped follow-on (3C) unless
the user wants it folded in.** Flagged for an explicit yes/no.

### D4. What does the Table produce?  → RECOMMEND: the native DO recipes first, data-only extras later
The 80 verified cutter recipes ARE the shaped-stock catalog (panels, shingles,
frames, posts, doors, gates…). Ship the Table against those first (zero content
work, proven data), and add our own shaped-stock recipes as datapack JSON later if
the user wants specific pieces (doc 17 §4 proved this is data-only). This keeps 3B
about the **building + labor + quality**, not about authoring a content catalog.

## What gets built (staged — each stage proves one thing)

### Stage 1 — The building + the crafting capability (headless-provable)
- **The block + hut:** `atlc:architects_table` block + `AbstractBlockHut` subclass
  (the proven `ATLCPrototypeHut` pattern) + a `BuildingEntry`
  (`atlc_core:atlc_architects_table`) via `ATLCBuildings`, carrying the crafting
  module/job producer (D2's choice).
- **The crafter:** per D2 — either a wrapped native module or an api-clean custom
  job that reads the DO cutter recipes and produces outputs. Inputs come from the
  colony stockpile (the worker "shows up with materials"); outputs are the shaped
  blocks.
- **Proof:** a lab (`ATLCArchitectsTableLab`, config-gated `[DEV]`) on the dev
  server — building registers, the crafter recognizes cutter recipes, a work cycle
  consumes inputs and produces outputs (kill criteria 1-2).

### Stage 2 — The visible labor (the "see it" stage)
- **Work-at-the-table behavior:** the citizen's job AI drives them to the table and
  works over time — progression, not an instant transform. The table shows
  work-in-progress (a progression state / blockstate the lab can assert and the
  client can render).
- **Legibility:** a describe/tooltip line says what the Table is making and the
  batch quality of the current/last output (Phase 2B's `describe()` pattern).
- **Proof:** headless asserts the progression state advances (kill criterion 4);
  the dev client shows the worker shaping blocks (kill criterion 6 — the user
  confirms, same as 3A's "you can SEE it").

### Stage 3 — Batch quality on the output (closes the labor→materials loop)
- The Table's output stacks carry the `batch_quality` data component, computed by
  `ATLCBatchQuality` from the worker's skill + tools + facility + era (DEC-043).
  An apprentice's panels vs a master's is a visible quality difference in the
  finished wall (the DEC-037 §1 promise, now at a real production point).
- **Proof:** apprentice vs master worker → different output batch quality (kill
  criterion 3).

### Stage 4 (optional, D3) — The repair labor economy
Only if the user opts in: a repair request loop where a worker shows up with
materials and calls `repairTo()` on a worn room, with the repair's own batch quality
matterings (a master repair lasts longer). Otherwise this is 3C.

## Kill criteria (all must be green, with real numbers in the report)

| # | Proves | Test | Target |
|---|--------|------|--------|
| 1 | **The building + crafter exist** | Lab: `atlc_architects_table` BuildingEntry registers; its crafter recognizes `ARCHITECTS_CUTTER` recipes; material gate works (planks yes / cobble no, mirroring the recon) | Registered + recognizes ≥1 recipe + gate correct |
| 2 | **A work cycle actually produces** | Lab: drive a work cycle — inputs consumed from stockpile, shaped-block outputs produced | Outputs appear; inputs consumed; count legible |
| 3 | **Batch quality rides the output** | Apprentice-worker output vs master-worker output, same recipe | Apprentice batch < master batch, clear separation (exact Δ tuned at build) |
| 4 | **Visible progression is real** | Lab: the table's work-progress state advances over the cycle (assertable value, not instant) | Progression monotonically increases; output only at completion |
| 5 | **Legibility** | Describe/tooltip says what's being made + the batch quality | e.g. `"Shaping fancy_door — Masterwork batch (quality 83/100)"` |
| 6 | **The user can SEE it** | Dev client: worker at the table shaping blocks over time; progression visible | Visual confirmation from the user (the whole point) |
| 7 | **Boots without MineColonies** | Mod loads with MC absent (the DEC-013 structural guard, like every MC-touching lab) | No crash; lab skipped with a readable warn |

**Regression, same run:** the existing labs must stay green — WEAR 10/10 +
QUALITY 14/14 + BATCH 9/9 (+ DO RECON 14/14, which this builds on).

## Explicitly OUT of scope (so we don't rush — each has its own future home)

- **The repair labor economy** (D3) — deferred to 3C unless the user opts in;
  `repairTo()` is already waiting for it.
- **Layered physical walls** (DEC-037 §2) — the Table produces the *components*;
  binding them into actual layered walls (DO framed blocks / two-block shell /
  custom block) is the next milestone. 3B is the production point, not the wall.
- **Real-building wear binding** — 3A's tiered-wall system stays demo-only; binding
  to real buildings is later.
- **Replacing / re-skinning the player's cutter GUI** (D1) — keep both; re-skin is
  later polish.
- **Authoring a new content catalog** (D4) — ship against the native DO recipes;
  custom shaped-stock recipes are data-only and come later if wanted.
- **Apartments / vertical density, heat deepening, room-definition tool** — the
  other Phase 3 candidates (doc 16 §10); the Table is 3B's one thing.

## Honest timeline note

3B is genuinely the biggest milestone so far — bigger than 3A, because the
**visible-labor AI worker is new engine-facing work** (the native crafter plumbing
is reusable-ish, but "watch a citizen shape blocks at a table" is ours to build and
prove on a client). Expect roughly **three build sessions + one verify/fix
session**, plus the D2 feasibility spike up front. The 4-minute server boot is fixed
overhead per run; the dev-client launch (kill criterion 6) may add an asset
download, same as 3A. We are not rushing: each stage proves one thing before the
next, and the D2/D3 decisions get made on evidence, not guesses.

## File layout (new + edited)

```
src/main/java/com/allthechoices/core/building/
    ATLCArchitectsTable.java        NEW — the hut block (AbstractBlockHut subclass)
    ATLCBuildings.java              EDIT — register atlc_architects_table entry (+ module producer)
    ATLCBlocks.java                 EDIT — register the table block + item
    (D2 path decides) crafter class  NEW — wrapped native module OR api-clean custom job
    (D2 path decides) worker AI class NEW — the visible-labor behavior (Stage 2)
src/main/java/com/allthechoices/core/compat/
    ATLCArchitectsTableLab.java     NEW — dev lab, kill criteria 1-5 + 7 (mirrors ATLCDOReconLab)
src/main/java/com/allthechoices/core/ (ATLCCore.java)
    listener + config gating         EDIT — tableLab flag, class-presence guarded
src/main/java/com/allthechoices/core/Config.java   EDIT — tableLab flag
src/main/resources/assets/atlc/...  NEW — table blockstate/model/textures (client; Stage 2)
docs/04_DECISION_LOG.md             — D1-D4 outcomes + DEC-013 case note if D2 picks A
docs/05_TASK_TRACKER.md             — status updates
docs/00_MASTER_INDEX.md             — current-state line
```

## Open questions for the user (answer in plain language)

1. **D1** — keep the player's Architect's Cutter alongside the Table? (recommend: yes)
2. **D2** — okay to run a one-hour feasibility spike to choose the crafting path,
   defaulting to the api-clean route? (recommend: yes)
3. **D3** — is the repair economy ("worker shows up and fixes worn buildings") part
   of 3B, or the next milestone? (recommend: next milestone — keeps 3B focused)
4. **D4** — ship the Table making the existing Domum Ornamentum pieces first, and
   add custom pieces later as data? (recommend: yes)
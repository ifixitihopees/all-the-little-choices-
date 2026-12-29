# PHASE 3B SPEC — The Architect's Table (visible block-shaping labor)

Status: **DRAFT v2 — user decisions locked 2026-12-27 (DEC-045); build starting now.**
One flagged interpretation remains for the user to correct (section 3, "Layered blocks")
— everything else is locked and the build proceeds on it.

Scope source: DEC-038 (the Table direction), DEC-037 §1-3 (batch quality + layered
walls + visible labor), DEC-044 (repair API ready, deferred to 3C), DEC-045 (this
revision's locked decisions), doc 16 §5/§5a/§10 (the plan), doc 17 (Phase 3B recon
— static + runtime, 14/14).

## User directives (2026-12-27 — verbatim, decoded)

> "i would much rather spend far more time getting a more complex system than less
> time getting something quic up, so lets keep both for one go stragt to building
> that system ie- rewriting i supose domin ortum or whatever its called, and all
> multi layerd blocks so you roof shingles are made up of shingles framing and
> insulation with all of thoes you have many many choices 3 no thats deffently the
> next step, lets at least try to use thoes,in myu limited time playing with them
> they are buggy so a rewrtie might not or might hurt badly"

Decoded, decision by decision (section 3 has the full record):

- **Working principle: ambition over speed.** The user explicitly prefers spending
  *far more time* on a more complex, fully-built system than less time on something
  quick. This overrides the usual "smallest thing that proves it" caution — but
  scope still gets stated clearly, never sprawled silently.
- **D1 — keep both the player's cutter AND the Table.** LOCKED.
- **D2 — skip the feasibility spike; go straight to building the ambitious
  system.** "go stragt to building that system ie- rewriting i supose domin
  ortum or whatever its called" — the user is loose with terminology ("I suppose",
  "or whatever its called"), so this is decoded as: **rebuild the automation
  system** (the Table + our own crafter), the api-clean route (Option B below),
  with no spike in front of it. Recorded as user direction; DEC-013 rationale holds.
- **D3 — the repair labor economy is NOT in 3B; it's "deffently the next step"**
  → next milestone (3C). LOCKED. `repairTo()` stays ready and waiting.
- **D4 — try the existing Domum Ornamentum blocks/recipes as the catalog FIRST**
  ("lets at least try to use thoes"), **BUT** the user found DO blocks buggy in
  their own play and a wholesale rewrite "might not or might hurt badly" →
  **reuse-then-replace-PER-PIECE**, never a wholesale rewrite of DO's blocks.
  An early in-world DO block sanity check joins the build (Stage 0) because of
  the bug report.
- **Layered blocks — NEW SCOPE SIGNAL.** "and all multi layerd blocks so you
  roof shingles are made up of shingles framing and insulation with all of
  thoes you have many many choices" → the Table must produce the **layered-wall
  components** (shingles, framing, insulation), per DEC-037 §2. See the flagged
  interpretation below.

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
shaped stock (panels/shingles/frames/insulation) ──→ layered-wall construction (next milestone)
        ↓
better materials ──→ better rooms ──→ happier citizens (the cascade, Phase 1/2)
```

The user's words (DEC-038): *"a table where you can see the worker shaping the
blocks"* and *"you SEE the labor that makes the wall."* That is the whole point —
the native system is efficient but invisible; this makes labor a thing you watch.

## Grounding (verified, not assumed)

**From the Phase 3B recon (doc 17, runtime-proven 14/14 on 2026-12-27):**
- The cutter machinery is **live**: 80 cutter recipes load, all resolve to
  Domum Ornamentum outputs; the sawmill's automation module instantiates, accepts a
  real recipe, and gates materials correctly (oak planks yes, cobblestone no).
- The recipes are **plain data** (`data/domum_ornamentum/recipe/*.json`) — our own
  shaped-stock recipes could be datapack JSON with zero code (doc 17 §4).
- Native automation is **off-screen**: no engine class touches the physical cutter
  block. The visible-labor gap is real. This is what the Table fills.

**From the codebase + jar verification (2026-12-27):**
- **Custom buildings can carry crafting modules** — `BuildingEntry.Builder` has
  `addBuildingModuleProducer(...)` (javap-verified). Our proven building pattern
  (`ATLCBuildings` / `ATLCPrototypeHut`, DEC-034) is the registration template.
- **Jobs are registerable via public API** — `IJobRegistry.getInstance()` (api);
  each native worker building has a job id (`SAWMILL_ID`, `STONEMASON_ID`, …).
- **The native crafter plumbing is in `core`, not `api`** — `AbstractJobCrafter`,
  the worker AI classes (`EntityAIWorkSawmill`), and `AbstractCraftingBuildingModule
  $Domum` all live in `com.minecolonies.core.*`. Per D2 (locked) we do NOT go there:
  the Table's crafter is built api-clean (Option B), which is also the route that
  gives us full control of the visible labor — the entire point of 3B.
- **Batch quality is ready** — Phase 2B's `ATLCBatchQuality` + the `batch_quality`
  ItemStack data component (DEC-043), with the skill/tools/facility/era formula.
- **The repair API is ready** — `ATLCRoomInstance.repairTo(condition,
  repairBatchQuality)` (DEC-044), explicitly left for 3C's labor economy (D3 locked).
- **Lab pattern to mirror** — `compat/ATLCDOReconLab.java`, `building/ATLCGrowthLab.java`
  (colony creation + building placement, headless).

## The decisions — record (section 3)

### D1. Keep the player's cutter, or replace it? → **LOCKED: keep both**
The recon (doc 17 §5.4) proved the two paths are fully independent: the citizen
automation and the player's physical Architect's Cutter share recipe data but
nothing else. User: *"lets keep both."* Players who like the instant cutter keep it;
the colony's visible labor lives at the Table. Re-skinning the cutter GUI as the
Table's player interface stays a later polish option, not a 3B requirement.

### D2. How the Table crafts → **LOCKED: build directly, api-clean custom crafter (Option B), no spike**
User: *"go stragt to building that system."* No feasibility spike — the decision is
made on evidence we already have:

- **Option A (rejected by this decision) — wrap the native crafter.** Subclass the
  `core` classes (`AbstractJobCrafter`, worker AI, `AbstractCraftingBuildingModule
  $Domum`). Least new plumbing code, but couples us to `com.minecolonies.core.*` —
  version-fragile and a gray area under DEC-013 (public API only).
- **Option B (LOCKED) — build the crafter ourselves (api-clean).** A custom `IJob` +
  our own server-side work logic that reads the DO cutter recipes **as data**
  (proven easy — doc 17), consumes inputs from the colony stockpile, and produces
  outputs through public request/stockpile APIs. More code, but fully DEC-013-clean
  and — importantly — **full control over the visible labor**, which we have to
  write ourselves either way.

Note on the "rewriting domum ornamentum" phrasing: the user's intent (decoded) is
to rebuild the **automation system** — the Table and its crafter — not to rewrite
Domum Ornamentum's blocks (see D4's caution). If the user meant something broader,
they'll say so; the build proceeds on this reading.

### D3. Does the repair labor economy land in 3B? → **LOCKED: NO — next milestone (3C)**
User: *"no thats deffently the next step."* 3B = the Table (production + visible
labor + batch quality). The repair loop (worker shows up with materials and fixes
condition via `repairTo()`) is a scoped follow-on, 3C. It gets its own spec.

### D4. What does the Table produce? → **LOCKED: try the existing DO recipes/blocks first — per-piece replacement only, no wholesale rewrite**
User: *"lets at least try to use thoes, in my limited time playing with them they
are buggy so a rewrtie might not or might hurt badly."* Two halves, both honored:

1. **Try first:** ship the Table against the 80 verified DO cutter recipes (the
   shaped-stock catalog — panels, shingles, frames, posts, doors, gates). Zero
   content authoring; proven data.
2. **Bug caution:** the user has personally found DO blocks buggy in play. So:
   - **Stage 0** adds a quick in-world sanity check of the DO blocks we're about to
     build on (registry presence, placeable, valid blockstates, item forms) before
     any of the build depends on them.
   - **Reuse-then-replace-per-piece:** if a specific DO piece proves buggy, we
     replace THAT piece with our own shaped-block version (datapack JSON recipe —
     doc 17 §4 proved this is data-only). We do **not** wholesale-rewrite DO's
     blocks; the user's warning ("might hurt badly") stands.

### Layered blocks — flagged interpretation (the one open item for the user)
User: *"and all multi layerd blocks so you roof shingles are made up of shingles
framing and insulation with all of thoes you have many many choices."*

**Interpretation adopted for the build:** 3B's Table **produces the layered-wall
components** — shingles, framing, insulation pieces (DEC-037 §2's layers) — as part
of its catalog and batch-quality output. The **physical multi-layer wall/roof
ASSEMBLY** (actually binding shingles + framing + insulation into a layered wall in
the world; DEC-037 §2 options a/b/c) is the **next milestone**, not 3B. Rationale:
the user said "go straight to building," so rather than stop and ask, the build
starts on this reading and produces the components the assembly milestone will
consume; Stage 4 below makes the component coverage explicit and honest (including
any layer DO can't supply). **If the user meant the full physical assembly belongs
in 3B, they say so and the spec grows — ambition over speed says we can take it.**

## What gets built (staged — each stage proves one thing)

### Stage 0 — DO block sanity check (quick; answers the bug report before we depend on DO)
- Small headless lab addition (or extension of the recon lab): the DO blocks the
  Table will produce are registered, have item forms, valid blockstates, and
  survive place/break without errors in the dev world.
- **Proof:** sanity report in the log (e.g. "DO block sanity: 12/12 blocks OK");
  any buggy piece gets flagged NOW, so Stage 4's per-piece replacement list starts
  from evidence, not guesses.
- **RESULT 2026-12-27: `ATLCDOBlockSanityLab` — DO BLOCK SANITY: PASS (44/44).**
  12 DO block families collected (timber frames total=10, pillars total=3):
  all registered under `domum_ornamentum`, all have registered item forms, all
  default blockstates valid; 7-family in-world place/read-back/restore round-trip
  all green (shingle, timber frame, panel, post, pillar, fancy door, dynamic
  timber frame). **Cutter-output catalog: 42 unique outputs, 42/42 resolve to
  registered DO blocks, 0 gaps** — the whole D4 catalog is clean server-side, so
  Stage 4's per-piece replacement list starts empty. Caveat (honest): server-side
  only — the user's reported bugs may be client rendering, which needs the dev
  client (kill criterion 6). Lab: `compat/ATLCDOBlockSanityLab.java`, config
  `doBlockSanityLab`.

### Stage 1 — The building + the api-clean crafter (headless-provable)
- **The block + hut:** `atlc:architects_table` block + `AbstractBlockHut` subclass
  (the proven `ATLCPrototypeHut` pattern) + a `BuildingEntry`
  (`atlc_core:atlc_architects_table`) via `ATLCBuildings`, carrying the crafter
  (D2's Option B: our own job, not the native `core` module).
- **The crafter (api-clean):** a custom job + server-side work logic that reads the
  DO cutter recipes **as data**, consumes inputs from the colony stockpile ("the
  worker shows up with materials"), and produces outputs through public APIs.
- **Proof:** a lab (`ATLCArchitectsTableLab`, config-gated `[DEV]`) on the dev
  server — building registers, the crafter recognizes cutter recipes, a work cycle
  consumes inputs and produces outputs (kill criteria 1-2).
- **RESULT 2026-12-27: `ATLCArchitectsTableLab` — ARCHITECTS TABLE STAGE 1: PASS
  (17/17), first run, zero errors.** Regression same run: BATCH 9/9 + DO RECON
  14/14 + DO SANITY 44/44 + QUALITY 14/14 + WEAR 10/10.
  - **Stage 1 API recon (javap vs shipped jar) — the architecture, evidence-locked:**
    the engine ticks worker AI via the INTERFACE call `getColonyJob().getWorkerAI().tick()`
    and every core-class cast in `EntityCitizen` is `instanceof`-guarded → a purely
    api custom job+AI **is** ticked safely (D2 Option B / DEC-013 confirmed viable);
    `AbstractJob` (core) forces a core AI base via its generics — so we implement
    `IJob` directly (~40 methods, mostly trivial state holders).
  - **Crash-found gotcha:** `JobEntry.Builder.createJobEntry()` requireNonNull's ALL
    THREE fields — jobProducer + registryName + **jobViewProducer**. Fixed with
    `DefaultJobView::new` (the same core-view pattern the proven BuildingEntries use
    for `DefaultBuildingInstance`/`EmptyView`).
  - **Registry facts:** JOBS = NeoForge `NewRegistryEvent` registry (`DeferredRegister`
    pattern applies, like BUILDINGS — `ATLCJobs`); translation key auto-derives
    (`com.atlc_core.job.atlc_architects_table`); `IJobRegistry.getInstance()` static api.
  - **Recipe data fact (Stage 2 design input):** `IGenericRecipe.getInputs()` = list of
    OR-slots — each slot is a list of ALTERNATIVE stacks (fancy_door_creeper takes
    cream_stone_bricks OR many other blocks). Work logic matches per-slot alternatives.
  - **Built:** `ATLCArchitectsTableWorkLogic` (recipe-as-data match/consume/produce —
    the crafter core, stockpile-agnostic: caller supplies inputs), `ATLCArchitectsTableJob`
    (direct `IJob` impl), `ATLCArchitectsTableAI` (api `ITickingStateAI` +
    `TickRateStateMachine`, entity-free, tick-counted), `ATLCArchitectsTableModule`
    (minimal api `IBuildingModule`, server-only null-view producer),
    `ATLCArchitectsTableHut` + block/item + BuildingEntry (crafter module producer
    wired on the entry), `ATLCJobs`.
  - **Kill criteria:** 1 registration green (entry/block/item/module-producer +
    startup `TABLE VERIFY: entry=true block=true job=true module=true`); 2a 80 cutter
    recipes visible to the work logic + a recipe's own inputs match; 2b work cycle
    consumes inputs → produces `fancy_door x2` (+ negative case: empty inputs → no run);
    **2c BONUS chain (beyond spec):** real data-only citizen → engine `setJob` → custom
    AI generated → 20 entity-free ticks → job NBT round-trip (actions + nameTag survive).
  - Lab colony `ATLC-ArchitectsTable-Lab` at 700,700 (reuse-on-rerun, distinct from
    growth/bridge labs). Stockpile/request-system wiring deliberately deferred —
    Stage 1 simulates "the worker shows up with materials" via supplied input lists.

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
- **RESULT 2026-12-28: server-side PROVEN + USER VISUALLY CONFIRMED — kill
  criterion 6 GREEN.** Server-side: the citizen walks to the table, shapes blocks
  over time (progress 25→50→75→complete, AI ticks advancing), and the batch
  completes: `in-world verify: batch complete — Idle — last batch:
  domum_ornamentum:fancy_doorx2 (batches=1, AI ticks=64)`. Telemetry confirms the
  engine AI is genuinely ticking (`entityTickCount` climbs past the old ~220
  freeze point, `citizenAIState=WORKING`, `chunkTickable=true`). **Visual labor
  (dev client, same day):** `ATLCArchitectsTableAI` now shows the labor three
  ways — (1) a temp work-in-progress block above the table (oak planks <34% →
  oak stairs <67% → the recipe's real output block ≥67%, ownership-tracked so
  player builds are never clobbered, ~2s "you made this" hold after completion),
  (2) vanilla arm-swing animation every 8 ticks (`LivingEntity.swing`, broadcasts
  to clients, no new assets), (3) progress-tiered particles + brew/completion
  sounds. User confirmed in-client: "ok it works!!!" — the worker visibly shapes
  the piece. 1.21.1 API gotcha found during build: `ParticleTypes.BLOCK` is a
  `ParticleType<BlockParticleOption>` which does NOT extend `ParticleOptions` →
  needs the `BlockParticleOption` wrapper for `sendParticles`.

**Root cause found + fixed (THE big one — vanilla-source-proven, NOT chunk ticketing):**
The long-standing citizen freeze (worker stopped shaping mid-batch, frozen at
`entityTickCount≈220` with every MineColonies AI gate green) was traced to
`ServerLevel.tickChildren`: the whole entity loop + `tickBlockEntities()` sits
behind `if (flag1 || this.emptyTime++ < 300)`, where `flag1 = !players.isEmpty() ||
ForcedChunkManager.hasForcedChunks(this)`. On a playerless headless server with no
NeoForge forced chunks, `flag1` is always false → `emptyTime` climbs → **at 300 the
entity loop stops permanently.** The citizen spawned ~80 ticks in, ticked ~220
 times, then froze when emptyTime hit 300. **The fix:** call
`ServerLevel.resetEmptyTime()` (public) every server tick from ATLCCore's
ServerTickEvent.Post listener — `pendingLevel.resetEmptyTime()` in
`tickPendingSpawn()` and `vlevel.resetEmptyTime()` at the top of the in-world verify
block — so emptyTime never reaches 300 during the proof. Belt-and-suspenders kept
as harmless robustness: an immune entity-tick ticket (`TicketType.create
("atlc:entity_tick", ...)`, timeout 0, unknown to MineColonies' own cleanup) +
re-assertion of the worker's current chunk every 20 ticks.

**Gotcha for the modpack (see DEC-047):** any playerless dedicated server stops
 ticking ALL entities after 300 empty ticks unless something keeps `flag1` true
 (players, or NeoForge forced chunks). Future colony work on headless servers needs
 this considered — forced chunks via ForcedChunkManager, or resetEmptyTime
 discipline. The chunk-ticket theory that was chased first was a dead end: the
 chunk was tickable all along (`chunkTickable=true`); the ticket work is kept only
 as harmless robustness.

### Stage 3 — Batch quality on the output (closes the labor→materials loop)
- The Table's output stacks carry the `batch_quality` data component, computed by
  `ATLCBatchQuality` from the worker's skill + tools + facility + era (DEC-043).
  An apprentice's panels vs a master's is a visible quality difference in the
  finished wall (the DEC-037 §1 promise, now at a real production point).
- **Proof:** apprentice vs master worker → different output batch quality (kill
  criterion 3).
- **RESULT 2026-12-28 — GREEN (DEC-051).** `computeBatch()` in the crafter module:
  skill = worker woodwork level from the stats ledger (`worker.getColony()`;
  tools/facility/era neutral 50 until wired); +10 woodwork xp per batch (stats
  auto-created on first shift); batch stamped on outputs at completion; tier in
  `describe()` mid-batch. **Apprentice=34.0 vs master=70.0, Δ36.0 — DEC-043's
  prediction held exactly**; untracked batch = honest default 30.0; labor grows
  skill (10 batches → xp 110→210); mid-batch describe = `"Shaping
  domum_ornamentum:fancy_door — Fine batch (quality 70/100) — 5%"`.

### Stage 4 — The layered-component catalog pass (the DEC-037 §2 hook)
- Map the Table's producible catalog onto DEC-037 §2's layers — **framing**
  (DO framed blocks), **shingles/roof pieces** (DO shingles), **insulation** — and
  produce whatever DO already supplies; for any layer DO doesn't supply, record an
  honest gap + the data-only plan (our own shaped-stock recipe, per D4's
  per-piece rule).
- This is what makes 3B the **production point** the next milestone's physical
  layered-wall assembly consumes — the user's "roof shingles are made up of
  shingles, framing, and insulation" made real as producible stock.
- **Proof:** a committed coverage map (component → recipe → produced? → gap plan)
  in the docs; kill criterion 8.
- **RESULT 2026-12-28 — GREEN (DEC-051).** Map committed at
  `docs/18_PHASE3B_COMPONENT_COVERAGE.md`, runtime-verified: OPENINGS=27,
  WALL_INTERIOR_FINISH=19, FRAMING_STRUCTURE=16, LIGHTING=7, MASONRY_STOCK=4,
  SHINGLES_ROOF=4, VANILLA_SHAPE_STOCK=3, **INSULATION=0 (honest gap + data-only
  era-gated plan in doc 18)** — 80 recipes / 42 unique items / unclassified=0
  (kill-8d tripwire fails loudly on any unclassified DO output). Classifier
  discovery: LIGHTING = `endsWith("_light")` (NOT `contains("light")` —
  `light_brick*` are colored bricks, not fixtures).

### (Deferred — 3C, D3 locked)
The repair labor economy: a repair request loop where a worker shows up with
materials and calls `repairTo()` on a worn room, with the repair's own batch
quality mattering (a master repair lasts longer). Gets its own spec next milestone.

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
| 8 | **Layered-component coverage is honest** | Stage 4 coverage map: framing + shingle/roof pieces producible from DO; insulation produced OR a documented gap with a data-only plan | Map committed; no silent holes |

**Stage 0 check (not a kill criterion, a go/no-go input):** DO block sanity report
— if a piece the build depends on is buggy in-world, it moves to the per-piece
replacement list before Stage 1 wires around it.

**Regression, same run:** the existing labs must stay green — WEAR 10/10 +
QUALITY 14/14 + BATCH 9/9 (+ DO RECON 14/14, which this builds on).

## Explicitly OUT of scope (so we don't rush — each has its own future home)

- **The repair labor economy** (D3 locked) — next milestone (3C); `repairTo()` is
  already waiting for it.
- **Physical multi-layer wall/roof ASSEMBLY** (DEC-037 §2 options a/b/c) — next
  milestone, per the flagged interpretation above; 3B produces the components.
  If the user pulls assembly into 3B, the spec grows here.
- **Real-building wear binding** — 3A's tiered-wall system stays demo-only; binding
  to real buildings is later.
- **Replacing / re-skinning the player's cutter GUI** (D1 locked: keep both) —
  re-skin is later polish.
- **Wholesale rewrite of Domum Ornamentum's blocks** (D4 locked: no) — per-piece
  replacement only, driven by Stage 0 evidence.
- **Authoring a whole new content catalog** (D4 locked: try DO first) — custom
  shaped-stock recipes are data-only and appear only where DO falls short.
- **Apartments / vertical density, heat deepening, room-definition tool** — the
  other Phase 3 candidates (doc 16 §10); the Table is 3B's one thing.

## Honest timeline note

With the user's ambition-over-speed directive and the added Stage 0 + Stage 4, 3B is
now **bigger than drafted in v1** — bigger than 3A, because the **visible-labor AI
worker and the api-clean crafter are new engine-facing work** ("watch a citizen
shape blocks at a table" is ours to build and prove on a client). Honest estimate:
**four to five build sessions + one verify/fix session**, plus Stage 0 up front.
The 4-minute server boot is fixed overhead per run; the dev-client launch (kill
criterion 6) may add an asset download, same as 3A. We are not rushing: each stage
proves one thing before the next, and the one open interpretation (layered
components vs assembly) is stated, not buried.

## File layout (new + edited)

```
src/main/java/com/allthechoices/core/building/
    ATLCArchitectsTable.java        NEW — the hut block (AbstractBlockHut subclass)
    ATLCBuildings.java              EDIT — register atlc_architects_table entry (+ crafter hookup)
    ATLCBlocks.java                 EDIT — register the table block + item
    crafter (api-clean, D2 Option B) NEW — custom job + work logic reading cutter recipes as data
    worker AI class                  NEW — the visible-labor behavior (Stage 2)
src/main/java/com/allthechoices/core/compat/
    ATLCArchitectsTableLab.java     NEW — dev lab, kill criteria 1-5 + 7-8 (mirrors ATLCDOReconLab)
    (Stage 0 may extend ATLCDOReconLab or add a small sanity lab)
src/main/java/com/allthechoices/core/ (ATLCCore.java)
    listener + config gating         EDIT — tableLab flag, class-presence guarded
src/main/java/com/allthechoices/core/Config.java   EDIT — tableLab flag
src/main/resources/assets/atlc/...  NEW — table blockstate/model/textures (client; Stage 2)
docs/04_DECISION_LOG.md             — DEC-045 (this revision's locked decisions)
docs/05_TASK_TRACKER.md             — status updates
docs/00_MASTER_INDEX.md             — current-state line
```

## The one open item for the user (everything else is locked)

**Layered blocks — components vs assembly.** This build has the Table *produce*
the layered components (shingles, framing, insulation) in 3B, with the *physical*
multi-layer wall assembly as the next milestone. If you meant the full physical
layered wall belongs in 3B itself, say so — ambition over speed says we take the
bigger scope, and the spec grows to match. Otherwise the build proceeds as written.
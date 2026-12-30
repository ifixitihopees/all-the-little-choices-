# PHASE 3D SPEC — Physical Layered Wall Assembly

**Status: v4 — DEC-053 LOCKED 2026-12-28 (D1 = (a') ATLC's OWN composite wall block + BE layer stack). STAGE 0 DONE (DO composite block does not exist → true multi-block fallback proven) · STAGE 0b DONE + PUSHED (composite wall block + BE layer stack runtime-proven through the builder pipeline + full save/load — RUN 1 PASS 10/10, RUN 2 PASS 4/4, BEs auto-minted 16/16 via EntityBlock path) · STAGE 1 DONE + PROVEN (expandable wall-reader framework: composite BE reader primary + voxel-scan fallback; RUN 1 PASS 12/12, RUN 2 save/load PASS 4/4; R/U bit-exact vs data model). Stage 2 COMPLETE + PROVEN (authored multi-layer assemblies placed via the blueprint pipeline, R/U bit-exact vs data model). **DEC-055 WALL-SEGMENT FOUNDATION DONE + PROVEN 2026-12-29 (5d4a5b1):** player-chosen frame→insulation→cladding from ANY catalog block; role-capable `WallLayer` + pure-data `ATLCWallSegment` spec + materials.json 24 entries; `ATLCWallSegmentLab` WALL SEGMENT PASS 11/11 on dedicated server (never halts). NEXT = Stage 3 (batch-quality ledger D2-i) + Architect's-Table segment item + material-aware rendering.**
Phase 3B produced the components at a visible table (STAGE 1-4 PASS 31/31,
DEC-051); this milestone makes the wall itself physically layered in the world —
the thing DEC-037 §2 has been pointing at since day one and doc 18 just mapped.

Ordering note: DEC-045 locked the repair economy as "3C"; the user chose to run
this milestone first (2026-12-28: "work on the physical layered wall assembly").
3C stays queued and unchanged — it binds room *condition* to repair labor, and
this milestone gives it real walls to bind to.

## The goal, in the user's words

"roof shingles are made up of shingles, framing, and insulation" (DEC-045) and
"add a wall block… that wall has an exterior insulation and interior part…
seeing the bricklayer laying bricks" (DEC-037). Concretely: **a wall in the
world is physically several layers of real blocks — structural framing outside
or inside, an insulation core, an interior finish, an exterior finish — you can
watch it get assembled layer by layer, and the game reads its physics and
quality off the real blocks that are actually there.**

**D1 outcome note (DEC-052):** the user chose the DO composite-block form — a
wall segment is ONE composite block whose components are the real layer blocks,
so "assembled layer by layer" becomes "assembled segment by segment, each
segment carrying its layers inside", plus the new hard requirement that **each
layer can degrade differently** (per-layer condition, not one block-wide wear
value). Everything below reflects that.

The full loop this closes (every piece already proven in isolation):

```
Architect's Table (3B)          Generator (data)         Builder (proven)
produces components      →     wall_assembly JSON   →   places blueprint
framing/panels/shingles/        layers + thickness +       block by block
insulation (doc 18)             k-values                    in the world
                                              ↓
Citizens feel it (Phase 1b/2)  ←  Room model (Phase 1)  ←  WALL READER (new)
housing satisfaction, status       WallLayer R=Σt/k          scans real blocks,
from real housing quality          + batch workmanship       rebuilds the layers
```

## Grounding (verified in the codebase + docs, not assumed)

- **The data side already exists.** `ATLCRoomInstance.WallLayer` (materialId,
  thickness, nullable batchQuality) + `thermalResistance()`/`uValue()` in
  `ATLCQualityMath` (R=Σt/k, U=1/R) + `wall_assembly.schema.json` (1-5 layers,
  each 1-3 blocks thick, `structural` flag, computed R/U). Phase 1b/2/2B all
  consume this. **The physical side is the missing half.**
- **The generator already emits wall assemblies** (`wall_assemblies` in every
  building JSON) — but today's medieval samples are single-layer
  (`atlc:wattle_and_daub` t=1). Multi-layer is schema-supported, not yet
  authored/placed. DEC-032 already decoupled `shell_thickness` from thermal
  assemblies, and stair-skin sloped roofs are proven in-world (DEC-034 ladder).
- **Blueprint → world placement is proven 50/50** (Growing Croft T1→T5,
  DEC-034: world==blueprint on all 4971 cells, zero orphans, via
  `WorkOrderBuilding`+`StructurePlacer`). Multi-thickness walls are new voxel
  territory but the same pipeline.
- **The components are catalogued and producible** (doc 18): FRAMING_STRUCTURE
  (16 recipes), WALL_INTERIOR_FINISH (19), MASONRY_STOCK (4), SHINGLES_ROOF (4),
  OPENINGS (27) — all producible at the Table with batch quality riding the
  stack (Stage 3, Δ36.0 master-vs-apprentice). **INSULATION = 0, the one honest
  gap** — doc 18's data-only era-2 plan folds into this milestone's Stage 4.
- **Every material already maps to a real block** (`materials.json`
  `physical_block`, 12/12 resolve, DEC-036) — the reader's block→material
  direction is the inverse of a proven mapping.
- **Batch quality machinery is done** (DEC-043/051): component stacks carry
  `batch_quality`; rooms consume it as workmanship (±15). What's missing is
  remembering which batch went into which *placed* layer.

## The one big decision — D1: how a wall physically exists

| Option | What it is | Pros | Cons |
|---|---|---|---|
| **(a) DO composite block** | One Domum Ornamentum framed/composite block per wall segment | Free real textures; zero new blocks; DO blocks proven sane (Stage 0, 44/44) | One block = whole wall: layers invisible, no per-layer physics or batch; "data in a different costume" — the anti-pattern this milestone exists to escape |
| **(b) TRUE MULTI-BLOCK (recommended)** | Wall = a stack of real blocks, one+ per layer: e.g. [brick exterior][wool insulation][panel interior][framing posts at corners]. Builder places them from a layered blueprint; a new **wall reader** scans the voxels and rebuilds the layer stack | You SEE the wall get assembled layer by layer (the lived-in pillar); physics/quality read off real blocks; reuses the generator's existing layer data + the proven 50/50 placement pipeline; doc 18 components are exactly these blocks | Walls are 2-4 blocks thick (footprint cost — real tradeoff, matches DEC-032's decoupling); needs the new reader; batch-quality ledger needed (D2) |
| **(c) Custom layered-wall block** | One custom `atlc:layered_wall` block per segment, layer stack stored in its block entity | Most data control per wall; inspector trivial | Custom model/textures per layer combo; block entity per wall block; visible labor shrinks to "place one segment block"; most work — DEC-037 already flagged it "only if needed" |

**Recommendation: (b), with (c)'s inspector as a later add-on if wanted.**
(b) is the only option where the labor is visible and the physics is real; it
rides entirely on proven machinery (generator data, blueprint pipeline,
materials catalog, R/U math). (a) and (c) both hide the layers — the exact
thing the user keeps asking to see.

Flagged for user: if thick walls bother you in tight builds, (b) can ship a
"thin mode" later (framing+finish only, insulation optional) — the reader and
ledger handle any layer count (schema allows 1-5).

**DECIDED 2026-12-28 (DEC-052): (a) DO composite block** — user: "for d1 lets
do the do composit block, the block will still show, but make sure each part
can degrade diffrently somehow?". Consequences carried through this spec v2:
- Wall = one DO composite segment per wall cell; layers are real blocks stored
  as components inside the composite (exact DO registration/block-entity/
  component storage to be confirmed in Stage 0 against the local
  DO 1.0.223-snapshot jar).
- **Per-layer degradation is a HARD REQUIREMENT:** every layer degrades/
damages independently (feeds 3C's condition binding later). Mechanism to be
  nailed in Stage 0 — candidates: ledger per-layer integrity + component swap
  to a weathered variant, or DO's own per-component state if the spike finds one.
- The wall reader reads composite components (the voxel-column scan stays as
  the fallback shape if the spike fails).
- Footprint returns to 1 block per wall stack — the user accepts layers living
  inside the segment; visibility is preserved via segment-by-segment placement,
  per-layer degradation, and the Stage 4 inspector.
- **Go/no-go:** if the composite cannot hold/read layers, cannot survive the
  blueprint pipeline, or cannot support per-layer degradation, stop and revisit
  D1 with (b) true multi-block armed with the spike's findings.

## Other decisions

- **D2 — where a placed layer's batch quality lives.** Blocks can't carry item
  data components without a block entity. Options: (i) **a wall ledger** — a
  small saved-data record (wallId/position → per-layer material + thickness +
  batch), written when the wall is assembled, read by the inspector and the room
  model (RECOMMENDED — same shape as the status ledger, DEC-042, proven
  persistence); (ii) block entity per wall block (heavy, rejected for v1);
  (iii) skip per-layer batch in v1, room-level average only (weakens the
  master-vs-apprentice proof — not recommended).
  **DECIDED (i) — user delegated ("im not entiler sure up to you");
  recommendation stands. The ledger also carries per-layer integrity for D1's
  degradation requirement and stays block-agnostic (composite or multi-block).**
- **D3 — who assembles the wall.** (i) **native MineColonies builder placing the
  layered blueprint** (RECOMMENDED — proven pipeline, already visible
  block-by-block; layer order falls out of the blueprint's voxel order);
  (ii) a custom "wall-layer AI" that places strictly layer-by-layer with its own
  work states (more ceremonial, new AI work — later polish, same as the table's
  visible-labor AI was after its machinery proved).
  **DECIDED (i) + CONSTRAINT — user: "lets make sure later factorys and create
  areontic contraptions can also make them". Assembly ops stay data-driven and
  agent-agnostic (blueprint→placement→ledger-write callable by any actor): the
  citizen builder is the first agent; factory machines / Create contraptions
  ride the same path in a later milestone (their agent side is out of scope
  here; constraint recorded in Out of scope).**
- **D4 — first-proof scope.** (i) **lab-proven demo wall + a showcase yard**
  next to the Wear Yard: one wall per archetype (medieval single-layer,
  insulated multi-layer, master-vs-apprentice pair), each scanned + reported
  (RECOMMENDED — proves everything in isolation, user can walk around and see
  it, same pattern as 3A's Wear Yard); (ii) retrofit a full generator building
  immediately (bigger payoff, bigger blast radius — next milestone after the
  yard is green). **DECIDED (i) — user: "and yes to d4".**

## Wall composition — DEC-054 (LOCKED 2026-12-29; design depth added, Stage 2 unaffected)

**4 roles** (rename of DEC-052/053's "frame" → **structure/core** — the
load-bearing part isn't always a frame: logs/steel/concrete/stone all qualify):
**structure/core · insulation · exterior cladding · interior finish.** 3 of 4 are
already producible via the Architect's Table (doc 18: FRAMING_STRUCTURE=16,
WALL_INTERIOR_FINISH=19, MASONRY_STOCK=4; INSULATION=0 = the era-2 gap Stage 4
closes).

**3 axes** — every wall gets three independent scores, set by how it was built:

1. **Thermal R/U** — layer stack, insulation-dominated (existing math, R=Σt/k).
2. **Structural support/span** — structure type + pillars/buttresses + corners +
   fills + foundation → stress → degradation/collapse risk (ties into 3A wear
   tiers + the 3C repair economy).
3. **Durability** — per-layer weathering at per-role rates: structure slow /
   catastrophic; insulation near-never but permanent R-loss when wet; exterior
   fast / visible; interior slowest / cosmetic. This role-maps DEC-052's
   per-layer-degradation hard requirement.

**Hand-placement = wall-segment ITEM (Option A, confirmed).** Craft/assemble a
segment at the Architect's Table from the 4 role-components; the item carries the
full layer stack + per-layer batch quality (DEC-043 data-component machinery);
placing it stamps the composite block with what went in. Machine-drivable per D3.
Per-layer surgery (repairing individual layers later) = a natural extension, not
a rebuild.

**Construction-method menu** (no single best — era/climate/labor/budget decide):
log cabin (whole logs, notch+peg, **chinking = the cabin's insulation/air-seal**)
· rough frame + daub/wattle infill (cheap, era-1, drafty) · milled frame +
insulation (sawmill; milled-vs-rough-hewn tradeoff) · stone/rubble + core ·
cinder block + grout pour · **ICF pour** (foam forms + poured concrete core +
siding/veneer exterior + drywall interior — user: ICF "should probly still have
siding") · modern frame + board (best R/U).

**Pouring mechanic** (DEC-053 follow-on, concretized): era-gated mix→pour→cure,
Create-compatible; covers ICF cores, cinder-block grout, daub infill, and the
foundation/footing tie-in.

**Timber size = bounded catalog classes** (light/standard/heavy + whole-log; NOT
true variable dimensions — blockstate explosion), each with structural capacity +
material cost + a sliver of thermal.

**Pillars/buttresses = protruding EXTRA blocks** (the envelope stays 1 block per
DEC-053): they add structural support (span reduction, radius ~3-4 blocks) +
thermal mass, with an optional small thermal-bridge penalty.

**Interior walls = role tag** (exterior/envelope vs interior/partition vs party):
no R/U contribution, but their finish feeds room quality and they act as span
reducers.

**Windows = opening cells:** the generator carves spans; a window block = frame +
glazing; era-gated glazing progression (shutter → casement → plate → double →
low-E); shutters/curtains = night R-restoring treatments; batch quality rides
glazing+frame. A "window between two blocks" is the window IS the cell between
wall segments.

**Committed-LATER (logged, NOT blocking Stage 2):**

- (a) **Joinery sub-system** — steel: weld (fast/strong/permanent, era-gated
  gear+skill) vs bolt (slower/serviceable) vs rivet; logs: notch/peg/chink.
  Feeds the structural axis + visible labor (DEC-037) + D3 machine fabrication
  (factory makes the members, the builder joins them on site).
- (b) **Skeleton-first exposed-frame construction mode** — posts/beams first,
  panels infill between (user: "frame first and then the walls... go in between
  the frame") vs panel mode (Stage 2 uses panel mode); same 4-role data.
- (c) **Thin interior partitions** — pane-style sub-block variant,
  voxel-grid-constrained; later shape-variant work.
- (d) **Comfort arc** — era-gated late-game (existing "heat deepening / per-floor
  zones" roadmap slot): per-room temperature sim + sound transfer (interior-wall
  acoustic = mass + decoupling; matters with Create machines / dense colonies).
  The wall system builds the INPUTS now; the simulation comes later.

**Voxel-grid honesty:** envelope = 1 block; thermal thickness = data;
protrusions = extras; mesh-deformation is the wrong tool for blocks → reserved
for the entity side (vehicle realism arc, now in the tracker backlog).

**Stage 2 is unaffected** — the generator authors real multi-layer assemblies
and the blueprint pipeline places composite segments with stamped BE stacks; the
composition above is design depth that rides the same data model (the reader
proves R/U == data model bit-exact either way).

## Stages (each proves one thing before the next)

### Stage 0 — composite-block spike (go/no-go input; re-scoped by DEC-052 D1) — **DONE 2026-12-28, fallback fired**
Recon the DO composite block from the local 1.0.223-snapshot jar (exact
registration, block entity, component storage, save/load shape, any
per-component state), then place a test wall segment whose composite components
are a 3-layer stack (brick/wool/panel) through the proven blueprint→
`StructurePlacer` pipeline on a fresh world; read it back; confirm no
drift/orphans/connection-flag weirdness (DEC-034's glass-pane lesson: world
owns connection state, design owns identity) and that the segment survives
save/load with its components intact. Also answer the D1 degradation question:
which mechanism gives per-layer degradation (ledger integrity + component swap
vs native per-component state). **Proof:** world==blueprint on the test
segment, round-trip lossless including components, degradation mechanism
identified + feasible. **If the composite fails any of these, stop and revisit
D1 with (b) true multi-block armed with the findings — that is the cheap place
to find out.**

**RESULT: the composite block does not exist — fallback fired.** The local
1.0.223-snapshot jar has zero composite classes or lang entries, and the
GitHub changelogs 1.0.223 → 1.0.237 never add one. Per the pre-armed clause
above, Stage 0 pivoted to arming option (b) with hard evidence:
`ATLCThickWallSpikeLab` (commits 1912eae + 4e65842) synthesizes a 12×5×5
layered blueprint (3-thick insulated brick|wool|planks + air gap + 1-thick
medieval planks = 240 non-air cells), round-trips it through a real structure
pack losslessly (300/300 cells), places it through the SAME
blueprint→`StructurePlacer` pipeline the builder AI uses, and proves
persistence across a full server stop/restart:
- **RUN 1 (fresh world): PASS 10/10** — world == blueprint 240/240 non-air
cells, 0 orphans, layer order brick|wool|planks|gap|planks verified outside→
inside, graceful halt saved all levels.
- **RUN 2 (save/load, fresh JVM): PASS 3/3** — 240/240 cells read back off
disk, layer order intact, pack chain check OK.

**Engine bug found + fixed (bytecode-proven against structurize-1.0.837):**
`StructurePlacer.executeStructureStep` unconditionally calls
`iterator.setProgressPos(progress)` and `AbstractBlueprintIterator.NULL_POS =
(-1,-1,-1)`; the iterator seeds its first cell only when progressPos ==
NULL_POS. Starting placement at `BlockPos.ZERO` therefore skips cell
(0,0,0) entirely (Run 1 v1 failed 8/10 with exactly that one missing cell).
**Rule: any StructurePlacer driver must start progress at (-1,-1,-1).**
`ATLCGrowthLab.placeTier` passes ZERO — the same latent bug, masked because
house bbox corners are air; fix separately with user awareness. Secondary
fix: footprint/pad bounds must derive from `getPrimaryBlockOffset()`
(anchorLocal), not `SIZE/2` integer division (off-by-one for odd sizes).

**D1 REVISITED + LOCKED 2026-12-28 (DEC-053): (a') ATLC's OWN composite wall block.** Stage 0 proved the DO composite block does not exist in any 1.21.1 DO release (1.0.223 jar: zero composite classes/lang entries; changelogs →1.0.237 never add one), and the user rejected pure (b) true multi-block as the primary system: "true multi blokc walls would start looking silly obv" — physically 2-3 blocks thick, eats floor space, echoes the DEC-032 "walls are a bit thick" villa complaint. **Decision: one `atlc:composite_wall` block per wall cell + a BlockEntity holding the layer stack** (per layer: material id, thickness, integrity, batch quality); renders as ONE clean face (outer-layer texture); physically 1 block thick, thermally multi-layer via the existing `ATLCQualityMath` (R=Σt/k); **per-layer degradation NATIVE** (per-layer integrity at per-layer decay rates — DEC-052's hard requirement met at the block level, with the D2 ledger keeping per-layer integrity/batch for room quality, block-agnostic). Pure multi-block KEPT for large-build decoration (ungated) + as the wall reader's fallback scan shape. DO fork rejected (GPL maintenance; nothing to extend; DO stays material catalog per doc 18).

**Committed follow-ons (DEC-053):** (1) custom angles + slopes — shape-variant blockstates (flat/corner/slope/angled) + models, building on DEC-032 stair-skins + generator slope work — AFTER the core composite loop (Stage 0b→1→2) is green; (2) concrete-pouring mechanic — backlog mini-spec: era-gated physical process (mix→pour→cure), Create-compatible, natural tie-in = a foundation/footing layer in the wall assembly (medieval stone footings → modern-era poured concrete), belongs with the 3C repair economy / Phase 5 industry arc; (3) deco-for-large-builds stays free/ungated; (4) custom animations PARKED, unscheduled.

**Stage 0b spike — DONE 2026-12-28: PROVEN, both runs green.** the DO composite block is gone, so the new primary needed its own feasibility proof before Stage 1. **Goal:** a custom `atlc:composite_wall` block + a BlockEntity carrying a layer stack must survive (a) placement through the proven blueprint→`StructurePlacer` pipeline and (b) a full server save/load, with the layer NBT intact. Plan: `ATLCCompositeWall` (plain vanilla-only Block — mirrors `ATLCWearBlocks` registration, NOT MineColonies-gated) + `ATLCCompositeWallBE` (extends BlockEntity; `saveAdditional`/`loadAdditional` write/read a layers list: material string, thickness int, integrity float) + `ATLCCompositeWallSpikeLab` (synthesize a small 4×4×1 = 16-cell composite-wall blueprint, place via StructurePlacer starting at NULL_POS, write a marker, graceful halt; then two fresh-JVM reloads verify the BE layer NBT survived). Config gate `COMPOSITE_WALL_SPIKE_LAB` mirrors `THICK_WALL_SPIKE_LAB`. **Proof:** 16/16 cells placed world==blueprint, every placed block has a BE, the layer stack round-trips through save/load lossless. This confirms the plain-custom-BE wiring + whether the placer's setBlock path auto-mints the BE — the foundation Stage 1's wall reader will read from.

**RESULT 2026-12-28: STAGE 0b PROVEN — both runs green.** Built `ATLCCompositeWall` (plain vanilla-only `Block implements EntityBlock`, `Properties.of().strength(2.0f,6.0f).sound(SoundType.STONE).noLootTable()`, zero blockstate props → plain `equals` is exact, no DEC-034 connection drift), `ATLCCompositeWallBE` (nested `record Layer(String material, int thickness, float integrity, float batchQuality)` with `save()`/`load(CompoundTag)`; `saveAdditional`/`loadAdditional` write/read a `ListTag "layers"`; `setLayers()` calls `setChanged()` → chunk dirty), `ATLCCompositeBlocks` (DeferredRegister blocks/items/BE-types; `COMPOSITE_WALL_TYPE` via `BlockEntityType.Builder.of`), `ATLCCompositeWallSpikeLab` (4×4×1 = 16-cell composite-wall blueprint, deterministic layers brick×4 @i1.0 @q0.95 / wool×2 @i0.66 @q0.8 / planks×3 @i0.33 @q0.55, placer progress starts NULL_POS). Compiled clean first try; runtime-verified on fresh worlds:
- **RUN 1 (place, fresh world): PASS 10/10** — pack written; round-trip lossless (size/palette/all 16 cells); world==blueprint 16/16; 0 orphans; **BE probe: auto-minted=16, explicit-minted=0, stamped=16/16 — THE ANSWER: the placer's `LevelChunk.setBlockState` EntityBlock path auto-mints BEs (`hasBlockEntity()` → `newBlockEntity` → `addAndRegisterBlockEntity`), no explicit mint needed**; marker written; graceful halt → clean exit.
- **RUN 2 (save/load, fresh JVM): PASS 4/4** — world==blueprint 16/16; 0 orphans; **16/16 cells have a composite-wall BE after reload (0 wrong-type); 16/16 BE layer stacks match the deterministic stack EXACTLY field-by-field (`Float.floatToIntBits`)**. → **DEC-053 D1 (a') is physically persistent: the 16-cell composite wall AND its BE layer stacks survive a full server stop (save) + restart (load).**

Bytecode facts locked (do not re-investigate): `ChunkSerializer` save path iterates ALL `getBlockEntitiesPos()` (no `isChanged` filter) — every BE in the chunk map is saved; `EntityBlock` is an INTERFACE in 1.21.1 (`BaseEntityBlock` demands `MapCodec` → implement the interface directly on a plain Block); `setChanged()` → `Level.blockEntityChanged` → `LevelChunk.setUnsaved(true)`.

**NEXT = Stage 2 (physical layered blueprint via generator — end-to-end generator→world→reader).**

### Stage 1 — the wall reader (world → data)
New pure-ish scanner: given a placed wall segment (composite components per
Stage 0; voxel-column scan as the fallback shape), classify each layer block via
the materials catalog's `physical_block` → material id, reconstruct the ordered
layer stack (outside→inside, honoring the `structural` flag), compute R/U with
the EXISTING `ATLCQualityMath` formulas. **Proof (kill 1):**
reconstruction lossless vs the source `wall_assembly` JSON on all sample walls
(material, thickness, order); **computed R/U == the data model's R/U exactly**
(the generator's `computed` block becomes a cross-check, not a second truth).

**Stage 1 — DONE 2026-12-29: PROVEN, both runs green.** Built as an EXPANDABLE
framework (user's explicit ask), new package `com.allthechoices.core.wall`
(vanilla + ATLC only, zero MineColonies/Structurize imports):

- `ATLCWallRead` — result record: shape id, ordered layer stack (outside→inside),
  PARALLEL per-layer integrity list (EMPTY = reader has no integrity concept —
  the additive hook Stage 3/4 per-layer degradation will feed), totalThickness,
  resistance, uValue, materialIds(), describe().
- `ATLCWallShapeReader` — THE expandability seam: `id()`,
  `supports(ServerLevel, BlockPos)`, `read(ServerLevel, BlockPos, Direction inward)`.
- `ATLCBlockMaterialIndex` — catalog `physical_block` → material id map
  (`BuiltInRegistries.BLOCK.getKey(block).toString()`); unmappable blocks stop scans.
- `CompositeWallShapeReader` (primary, id `composite`) — reads
  `ATLCCompositeWallBE.getLayers()` at the anchor (ignores `inward`); empty layers
  → empty Optional (unstamped cell ≠ readable wall); integrity from BE layers;
  R via `ATLCQualityMath.wallResistance`.
- `VoxelScanWallShapeReader` (fallback, id `voxel_scan`) — clean two-pass walk
  (`pos.offset(inward.getStepX/Y/Z())`), groups same-material runs, stops at
  air/fluid/unmappable, MAX_SCAN_DEPTH=64; integrity empty (degradation hook
  unused); skips composite-wall blocks in `supports`.
- `ATLCWallReaderRegistry` — `withDefaults(catalogs)` = [composite, voxel_scan],
  first-supports-wins; additive `withReader()`; `readerIds()`; `index()`.
- `ATLCWallReaderLab` — config `WALL_READER_LAB` (`wallReaderLab`, default true);
  direct placement (no blueprint/StructurePlacer), site (1100,1100) r16, marker
  `atlc_wall_reader_run1.marker` in world dir.

**RUN 1 (place, fresh world): PASS 12/12** — composite walls A (bricks×2 /
insulation_board×3 / oak_planks×2, R=93.0546…), B (stone_bricks×3/oak_planks×1),
C (mud_bricks×2) read with R/U deltas EXACTLY `0.000e+00` vs the data model
(bit-exact, |Δ|<1e-9 tolerance); voxel reader reconstructed Wall A's exact
7-layer stack from loose bricks×2/white_wool×3/oak_planks×2 read with
`Direction.SOUTH`; readerIds=[composite, voxel_scan]; index bricks→atlc:bricks,
white_wool→atlc:insulation_board, stone→unmapped (scan correctly stopped);
data-only extension proof run LAST (addMaterial atlc:lab_expandable→
minecraft:andesite + fresh index: andesite maps, indexSize 12→13) → graceful halt.
**RUN 2 (save/load, fresh JVM): PASS 4/4** — all 4 walls re-read from disk with
exact layers + R/U; read-only, no halt. → **The wall reader framework is proven
and expandable; Stage 2 (generator writes physical layered walls, reader scans
them back — end-to-end generator→world→reader) is next.**

### Stage 2 — physical layered blueprint (data → world)
Author real multi-layer wall assemblies (insulated eras: framing + insulation +
interior finish + exterior, from doc 18 components + catalog blocks); extend
the generator output so an insulated sample building's walls are physically
multi-thickness; place via the proven pipeline. **Proof (kill 2):** a placed
building's walls scan back to their authored layer stacks (Stage 1 reader,
end-to-end generator→world→reader); layer order correct in-world (cell dump /
inspector); each placed segment's components == the authored layer stack.

**Stage 2 — DONE 2026-12-29: PROVEN, both runs green (kill 2: generator→world→reader).** Closes the FULL loop Stage 0b/1 opened: an AUTHORED multi-layer wall assembly is synthesized into a structure pack, placed through the SAME blueprint→`StructurePlacer` pipeline the builder AI uses, each cell's BE layer stack stamped, then scanned back by the Stage 1 reader to its authored assembly exactly. Built:

- `data/atlc_core/wall_assemblies/stage2_sample.json` — the committed PHYSICAL-AUTHORING mirror of the Python generator's `wall_assemblies` output (same shape, but CATALOG material ids so the runtime reader resolves them; the generator emits `minecraft:`/`atlc:` design ids that are NOT all in the catalog). 3 assemblies carrying DEC-054 roles, layer order OUTSIDE→INSIDE: `modern_insulated` (gray_concrete×1 structure | insulation_board×2 insulation | gypsum_board×1 interior_finish, R=54.8367), `renaissance_brick` (bricks×2 structure | oak_planks×1 interior_finish lath-plaster stand-in, R=10.3623), `medieval_mud` (mud_bricks×2 structure, R=2.67). The `computed` block is a CROSS-CHECK ONLY (logged, never trusted); its R/U INCLUDE the Java surface films so they match the reader's math (the generator's `computed` excludes films by convention — documented in the JSON `_comment`).
- `compat/ATLCWallAssemblyLab` — config `WALL_ASSEMBLY_LAB` (`wallAssemblyLab`, default **FALSE** on purpose: a new halting lab must not auto-enable on a stale toml; the toml is source of truth). Three 4×3 segments (2-block air gaps), each segment = one composite-wall block whose BE holds that segment's authored layer stack. Run 1: load resource+catalogs → synthesize blueprint (`segmentOf(x)` mapping) → write pack → discover → read-back → verify round-trip → flatten dry site (1200,1200) → `CreativeStructureHandler`+`StructurePlacer` (progress starts NULL_POS) → verify world/no-orphans → stamp per-segment BE layers (integrity 1.0, batch 1.0) → **verifyKill2** per segment via `ATLCWallReaderRegistry.read(..., Direction.SOUTH)` → marker + halt if dedicated. Run 2: marker → reference blueprint → load region → verify world/no-orphans → verify layers survived (field-by-field) → verifyKill2 again → reportReload, no halt.

Compiled after one import fix (`CompositeWallShapeReader` wasn't imported into the `compat` package); runtime-verified on fresh worlds:
- **RUN 1 (place, fresh world): PASS 25/25** — pack written; round-trip lossless (size 16×3×1, palette [air, composite], all 48 cells); world==blueprint 36/36 non-air cells; 0 orphans; BE probe auto-minted=36 explicit=0 stamped=36/36; **KILL2 for all 3 segments** — shape==composite, layers==authored (material+thickness+order), totalThickness==Σ, integrity parallel 1.0/layer, and **R/U == `ATLCRoomInstance` data model EXACTLY (|Δ|<1e-9 → ΔR=0.0 ΔU=0.0)**; computed cross-check logged (loose); marker `1200,1200,91`; graceful halt → clean save ("All dimensions are saved").
- **RUN 2 (save/load, fresh JVM): PASS 19/19** — world==blueprint 36/36; 0 orphans; **36/36 cells have a composite-wall BE after reload (0 wrong-type); 36/36 BE layer stacks match the authored stacks EXACTLY field-by-field**; KILL2 re-verified for all 3 segments with R/U Δ=0.0; read-only, no halt (process killed after the PASS banner). → **The three authored wall segments AND their BE layer stacks survive a full server stop (save) + restart (load), and the Stage 1 reader still scans each segment back to its authored assembly exactly — kill 2 (generator→world→reader) is PROVEN.**

**NEXT = Stage 3 (the batch-quality ledger, D2-i — master vs apprentice walls diverge in reconstructed room quality).**

### Stage 3 — the batch-quality ledger (D2-i)
Assemble two identical walls, one from master-batch components (table output,
batch stamped), one from apprentice; the ledger records per-layer batch at
assembly; the reconstructed rooms carry the batches → workmanship → room
quality diverges. **Proof (kill 3):** master wall's reconstructed room outscores
apprentice's (the DEC-037 §1 promise, now at a real build, not a simulated
room); ledger survives save/load (DEC-042 machinery); walls with no ledger
entry behave exactly like Phase 1 (null batch = backward-compat, DEC-043
pattern); ledger carries per-layer integrity fields (D1 degradation feed,
shown in Stage 4's inspector).

### Stage 4 — inspector + close the insulation gap
Legibility (educational pillar): a dev command + tooltip-style report showing a
wall's layers, thickness, R/U, per-layer batch tiers, per-layer degradation
state (D1), and (once 3C lands) condition — "look what I built" made readable. Plus doc 18's commitment: the
data-only architect's-cutter insulation recipe (era-gated to 2, mirroring
`atlc:insulation_board`: k=0.04, white_wool stand-in, durability 60), so the
insulation layer is Table-producible like everything else. **Proof (kill 4):**
inspector output legible on both demo walls; insulation recipe crafts at the
Table at era 2 and is rejected at era 1 (DEC-043's era-gate pattern).

## Kill criteria (all must be green, with real numbers in the report)

| # | Proves | Test | Target |
|---|--------|------|--------|
| 1 | **The world is the source of truth** | Reader rebuilds layer stacks from placed segments (composite components; voxel fallback); R/U via existing math | Lossless on sample walls; R/U == data model exactly |
| 2 | **Layered walls build in the real world** | Multi-layer composite segments placed via proven pipeline | world==blueprint; component order == authored layers |
| 3 | **Quality rides real layers** | Master vs apprentice assembled walls, ledger + reconstruction | Master room outscores apprentice; null-batch walls = Phase 1 unchanged |
| 4 | **It's legible + complete** | Inspector on both walls; insulation producible | Layers/R-U/batch readable; insulation crafts era 2, rejected era 1 |
| 5 | **The user can SEE it** | Showcase yard in dev client; walk around, inspect | User confirmation (kill-criterion-6 pattern from 3B) |
| 6 | **Composite walls are safe + degradable** | Stage 0 spike + save/load + degradation hook | No orphans/drift; round-trip lossless incl. components; per-layer degradation mechanism proven feasible |
| 7 | **Boots without MineColonies** | Structural guard like every MC-touching lab | No crash; lab skipped with readable warn |
| 8 | **No regressions** | Same-run lab sweep | QUALITY/BRIDGE/STATUS/BATCH/WEAR/TABLE banners all green |

## Explicitly OUT of scope (each has its own future home)

- **Repair economy binding** (3C) — condition on these real walls; `repairTo()`
  waits. This milestone builds the walls; 3C makes them age and get fixed.
- **Custom wall-layer placement AI** (D3-ii) — native builder first; ceremonial
  layer-by-layer AI is polish after the yard is green.
- **Factory / Create-contraption assembly agents** (D3 constraint) — the
  assembly path stays machine-drivable from day one, but the machine agents
  themselves (belts/contraptions/factory machines placing wall segments) are a
  later milestone.
- **Full colony-building retrofit** (D4-ii) — demo yard first, then retrofit.
- **Roof layering** — shingles are in doc 18 and the schema supports roof
  layers, but this milestone is WALLS; roofs ride the next geometry pass.
- **Apartments / vertical sockets / heat deepening** — the rest of Phase 3's
  housing-depth agenda (doc 16 §10), separate specs.
- **Jade dependency** — inspector is a dev command + simple tooltip first; a
  Jade addon can wrap it later if the user wants hovering everywhere.
- **Custom-animation stage** — backlog (user interest 2026-12-28); builder
  placement animation is native, this milestone adds no new animation work.

## Honest timeline

Smaller than 3B in new engine surface (no new building/job/AI — the reader,
ledger, and generator data are the new work, all on proven shapes), but it
touches the world pipeline end-to-end, so the 4-minute boot + fresh-world
discipline applies per run. Estimate: **three to four build sessions + one
verify session**, Stage 0 first (cheap go/no-go on the composite block).

## File layout (new + edited, provisional — refined at build time)

```
src/main/java/com/allthechoices/core/quality/
    ATLCWallReader.java              NEW — segment scan (composite components, voxel fallback) → layer-stack reconstruction
src/main/java/com/allthechoices/core/colony/
    ATLCWallLedger (+SavedData)      NEW — per-wall batch-quality + per-layer-integrity ledger (D2-i), DEC-042 pattern
src/main/java/com/allthechoices/core/compat/
    ATLCWallAssemblyLab.java         NEW — dev lab, kill criteria 1-4+6-8 (MC-guarded)
src/main/java/com/allthechoices/core/ (showcase yard, near Wear Yard)
    ATLCWearLab area / new yard code EDIT — demo walls + inspector command
tools/generator/
    atlc_generator.py                EDIT — author multi-layer assemblies for insulated eras
    (wall data may move data-only: assemblies JSON consumed at build time)
data/atlc_core/recipe/               NEW — insulation architect's-cutter recipe (doc 18 plan, era 2)
docs/18_PHASE3B_COMPONENT_COVERAGE.md  EDIT — insulation gap → built (Stage 4)
docs/04_DECISION_LOG.md              — D1-D4 outcomes + execution entry
docs/05_TASK_TRACKER.md / 00_MASTER_INDEX.md — status
```

## Decisions — LOCKED 2026-12-28 (DEC-052)

1. **D1 — wall physicality: (a) DO composite block**, per-layer degradation a
   hard requirement ("the block will still show, but make sure each part can
   degrade diffrently somehow?"). Stage 0 spike confirms the composite API +
   degradation mechanism; go/no-go fallback to (b) true multi-block.
2. **D2 — batch ledger: (i) saved-data wall ledger** (user delegated — "up to
   you"); now also carries per-layer integrity for degradation.
3. **D3 — assembler: (i) native builder first**, with the machine-drivable
   constraint: factories and Create contraptions must be able to assemble walls
   through the same path later ("lets make sure later factorys and create
   areontic contraptions can also make them").
4. **D4 — first proof: (i) showcase yard** next to the Wear Yard ("and yes to
   d4").

Stage 0 (composite-block spike) starts on the next build session.

# PHASE 3D SPEC — Physical Layered Wall Assembly

**Status: DRAFT v1 (2026-12-28) — awaiting user decisions D1-D4, then build.**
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

## Other decisions

- **D2 — where a placed layer's batch quality lives.** Blocks can't carry item
  data components without a block entity. Options: (i) **a wall ledger** — a
  small saved-data record (wallId/position → per-layer material + thickness +
  batch), written when the wall is assembled, read by the inspector and the room
  model (RECOMMENDED — same shape as the status ledger, DEC-042, proven
  persistence); (ii) block entity per wall block (heavy, rejected for v1);
  (iii) skip per-layer batch in v1, room-level average only (weakens the
  master-vs-apprentice proof — not recommended).
- **D3 — who assembles the wall.** (i) **native MineColonies builder placing the
  layered blueprint** (RECOMMENDED — proven pipeline, already visible
  block-by-block; layer order falls out of the blueprint's voxel order);
  (ii) a custom "wall-layer AI" that places strictly layer-by-layer with its own
  work states (more ceremonial, new AI work — later polish, same as the table's
  visible-labor AI was after its machinery proved).
- **D4 — first-proof scope.** (i) **lab-proven demo wall + a showcase yard**
  next to the Wear Yard: one wall per archetype (medieval single-layer,
  insulated multi-layer, master-vs-apprentice pair), each scanned + reported
  (RECOMMENDED — proves everything in isolation, user can walk around and see
  it, same pattern as 3A's Wear Yard); (ii) retrofit a full generator building
  immediately (bigger payoff, bigger blast radius — next milestone after the
  yard is green).

## Stages (each proves one thing before the next)

### Stage 0 — thick-wall spike (go/no-go input, small)
Place a 3-block-thick test wall (brick/wool/panel) through the proven
blueprint→`StructurePlacer` pipeline on a fresh world; read it back; confirm
no drift/orphans/connection-flag weirdness (DEC-034's glass-pane lesson: world
owns connection state, design owns identity) and that the cells survive
save/load. **Proof:** world==blueprint on the test wall, round-trip lossless.
If thick walls misbehave, this is where we find out cheaply.

### Stage 1 — the wall reader (world → data)
New pure-ish scanner: given a wall run (voxel columns along a face), classify
each block via the materials catalog's `physical_block` → material id, group
into ordered layers (outside→inside, honoring the `structural` flag), compute
R/U with the EXISTING `ATLCQualityMath` formulas. **Proof (kill 1):**
reconstruction lossless vs the source `wall_assembly` JSON on all sample walls
(material, thickness, order); **computed R/U == the data model's R/U exactly**
(the generator's `computed` block becomes a cross-check, not a second truth).

### Stage 2 — physical layered blueprint (data → world)
Author real multi-layer wall assemblies (insulated eras: framing + insulation +
interior finish + exterior, from doc 18 components + catalog blocks); extend
the generator output so an insulated sample building's walls are physically
multi-thickness; place via the proven pipeline. **Proof (kill 2):** a placed
building's walls scan back to their authored layer stacks (Stage 1 reader,
end-to-end generator→world→reader); layer order correct in-world (screenshot /
cell dump); footprint thickness = authored `total_thickness`.

### Stage 3 — the batch-quality ledger (D2-i)
Assemble two identical walls, one from master-batch components (table output,
batch stamped), one from apprentice; the ledger records per-layer batch at
assembly; the reconstructed rooms carry the batches → workmanship → room
quality diverges. **Proof (kill 3):** master wall's reconstructed room outscores
apprentice's (the DEC-037 §1 promise, now at a real build, not a simulated
room); ledger survives save/load (DEC-042 machinery); walls with no ledger
entry behave exactly like Phase 1 (null batch = backward-compat, DEC-043
pattern).

### Stage 4 — inspector + close the insulation gap
Legibility (educational pillar): a dev command + tooltip-style report showing a
wall's layers, thickness, R/U, per-layer batch tiers, and (once 3C lands)
condition — "look what I built" made readable. Plus doc 18's commitment: the
data-only architect's-cutter insulation recipe (era-gated to 2, mirroring
`atlc:insulation_board`: k=0.04, white_wool stand-in, durability 60), so the
insulation layer is Table-producible like everything else. **Proof (kill 4):**
inspector output legible on both demo walls; insulation recipe crafts at the
Table at era 2 and is rejected at era 1 (DEC-043's era-gate pattern).

## Kill criteria (all must be green, with real numbers in the report)

| # | Proves | Test | Target |
|---|--------|------|--------|
| 1 | **The world is the source of truth** | Reader rebuilds layer stacks from placed voxels; R/U via existing math | Lossless on sample walls; R/U == data model exactly |
| 2 | **Layered walls build in the real world** | Multi-layer blueprint placed via proven pipeline | world==blueprint; layer order correct; thickness as authored |
| 3 | **Quality rides real layers** | Master vs apprentice assembled walls, ledger + reconstruction | Master room outscores apprentice; null-batch walls = Phase 1 unchanged |
| 4 | **It's legible + complete** | Inspector on both walls; insulation producible | Layers/R-U/batch readable; insulation crafts era 2, rejected era 1 |
| 5 | **The user can SEE it** | Showcase yard in dev client; walk around, inspect | User confirmation (kill-criterion-6 pattern from 3B) |
| 6 | **Thick walls are safe** | Stage 0 spike + save/load | No orphans/drift; round-trip lossless |
| 7 | **Boots without MineColonies** | Structural guard like every MC-touching lab | No crash; lab skipped with readable warn |
| 8 | **No regressions** | Same-run lab sweep | QUALITY/BRIDGE/STATUS/BATCH/WEAR/TABLE banners all green |

## Explicitly OUT of scope (each has its own future home)

- **Repair economy binding** (3C) — condition on these real walls; `repairTo()`
  waits. This milestone builds the walls; 3C makes them age and get fixed.
- **Custom wall-layer placement AI** (D3-ii) — native builder first; ceremonial
  layer-by-layer AI is polish after the yard is green.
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
verify session**, Stage 0 first (cheap go/no-go on thick walls).

## File layout (new + edited, provisional — refined at build time)

```
src/main/java/com/allthechoices/core/quality/
    ATLCWallReader.java              NEW — pure voxel-scan → layer-stack reconstruction
src/main/java/com/allthechoices/core/colony/
    ATLCWallLedger (+SavedData)      NEW — per-wall batch-quality ledger (D2-i), DEC-042 pattern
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

## The decisions I need from you (everything else is drafted and ready)

1. **D1 — wall physicality:** (b) true multi-block recommended. OK?
2. **D2 — batch ledger:** (i) saved-data wall ledger recommended. OK?
3. **D3 — assembler:** (i) native builder first recommended. OK?
4. **D4 — first proof:** (i) showcase yard recommended. OK?

Say "go with your recommendations" (or pick differently) and Stage 0 starts.

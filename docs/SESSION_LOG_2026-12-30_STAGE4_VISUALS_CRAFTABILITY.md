# Session Log — 2026-12-30 — Phase 3D Stage 4: Layered Wall Visuals + Builder Craftability

**Decision recorded:** DEC-057 (supersedes the visuals half of DEC-053, amends DEC-056)
**Supersedes:** `SESSION_LOG_2026-12-30_STAGE4_SHOWCASE.md`

## What the user asked for

Three complaints in one conversation, all pointing at the same unfinished thing:

> "the command did not work and the walls are still a solid block, i thought we were working on
> the composit wall with the framing insulation and inner and outer clading"
>
> "the walls should be the composit ones in the archetechs cutter the outer and inner sides
> should be diffrent with framing… you go to the cutter and make it, when placed in the world it
> looks like that, untill the corner then you onl;y should see the outside"

Chosen option **1+a**: builders craft at the Architect's Table; edge/corner/top exposure comes
from blockstate variants. Window cut-outs deferred.

## What was actually wrong (four separate defects)

### 1. `cube_all` cannot show layers — this is structural, not a tuning problem
One texture on six faces can never be cladding outside, plaster inside, and strata at the cut.
Worse, `composite_wall.png` was flat grey noise, so from outside the wall read as a solid block —
exactly the user's complaint. **Fix:** per-face element models. `outer` references the *real*
vanilla texture of the outermost material (`minecraft:block/oak_planks`, no new outer textures),
`inner` is plaster, `section` is a generated 16×16 strata (cladding 3px / framing 3px w/ studs /
insulation 5px w/ fibres / framing 3px / interior 2px, 1px dark edge at each boundary) applied to
east/west/up/down.

Rotation is the vanilla directional-block trick: one model per material with `facing=north` baked,
and the blockstate applies `y: 0/90/180/270`. **84 variants from 21 generated models, 22 textures**
(was 16 models for 4 materials). `tools/gen_wall_visuals.py` emits all of it, so adding a catalog
material is one line.

### 2. The exterior enum was hardcoded to 4 materials
`ExteriorMaterial` had `DEFAULT/GRAY_CONCRETE/BRICKS/MUD_BRICKS` and a 3-way switch, so 17 of the
20 catalog wall materials rendered the blank face. Now catalog-driven:
`ATLCCompositeWall.forMaterialId(id)` over a 21-entry map, `DEFAULT` on miss, and
`ATLCCompositeWallBE.getExteriorMaterial()` is two lines.

### 3. "The cutter doesn't work" — root cause found in bytecode, not guessed
The old `ATLCCutterCraftLab` had two methods that unconditionally `return true` and printed
"Recipe format verified". They manufactured a 3/3 PASS. Deleting them and querying the real
holders immediately produced a **failure**, and the failure carried the diagnosis:

```
DO recipe manager holds 81 architects-cutter recipes, 1 of them for minecraft:white_wool
white_wool is NOT visible through the table's crafting type (80 recipes there)
```

`javap -c com.minecolonies.core.recipes.ArchitectsCutterCraftingType` shows `findRecipes` wraps
only recipes whose input block is `instanceof IMateriallyTexturedBlock`, dropping everything else
with no log line. `minecraft:white_wool` isn't one. **Our JSON was correct all along** — the
recipe simply cannot be the builder's route.

**Fix:** an ATLC-native role-stack path in `ATLCArchitectsTableModule`. When the stacks form a
complete wall (structure + at least one skin), `beginWork()` sets `wallSegmentMode` and
`completeWork()` calls `craftWallSegment` instead of `runCycle`.

**Priority matters:** the wall path is checked *first*, because the same stacks also satisfy DO's
`oak_planks → fancy_door` recipe. With the DO lookup first, the lab proved the builder's wall
became a door:

```
✗ Check 4: the table did not pick the wall-segment path — describe()="Shaping domum_ornamentum:fancy_door"
```

A partial stack (single material, no structure) still falls through to DO, so the Stage 3
door/shingle demo is untouched (31/31 still green).

### 4. `craftWallSegment` emitted layers inside-out
DEC-055 defines `ATLCWallSegment` as immutable **outside→inside** and `getExteriorMaterial()`
reads layer[0]. The method emitted structure → insulation → cladding, so every crafted wall fell
through to `DEFAULT` and rendered blank. Roles now come from explicit `INTERIOR_FINISHES` /
`EXTERIOR_CLADDINGS` sets and layers emit in role order. An older lab check even asserted
"layer order preserved (structure first)" — it was testing the wrong invariant.

## Also fixed
- `wall_segment` had **no item model and no lang entry** — it rendered as a missing-texture cube.
  Added both; the icon is the wall's own strata cross-section.
- `ATLCWallShowcaseYard` now logs the render state it wrote per run, so the server says what
  *should* be visible instead of leaving it entirely to eyeballing.

## Proof (fresh world, dedicated server)

| Lab | Result |
|---|---|
| `ATLCCutterCraftLab` | **4/4** |
| `ATLCWallSegmentCraftingLab` | **15/15** |
| `ATLCWallStage4Lab` | **3/3** |
| `ATLCArchitectsTableLab` | **31/31** (no regression) |

The deliverable line:

```
✓ Check 4: the Architect's Table crafts a wall segment — 4 layers, outside->inside =
  atlc:oak_planks -> atlc:cobblestone -> atlc:insulation_board -> atlc:calcite,
  batch quality 30.0
```

Showcase yard render states:

```
Run 'modern insulated'    facing=SOUTH exterior=GRAY_CONCRETE
Run 'renaissance brick'   facing=NORTH exterior=BRICKS
Run 'medieval mud'        facing=SOUTH exterior=MUD_BRICKS
Run 'modern insulated (worn)' facing=NORTH exterior=GRAY_CONCRETE
Run 'corner run'          facing=SOUTH exterior=GRAY_CONCRETE
```

Asset graph validated: 84 variants → 21 models → all ATLC textures resolve; 21 section textures.

## NOT proven — needs the user

Server logs cannot prove anything visually. Kill criterion 5 ("I want to SEE the layers") stays
**open** until the user runs `./gradlew runClient`, walks to the coords the log prints, and
confirms: cladding on one side, plaster on the other, strata at the corner and top.

## Open loose end
`/atlc_inspect_wall` registration is **proven working** in the log, and the yard does build. The
user reported it "did not work" — most likely wrong coordinates or a stale world. Need to ask what
they typed and what the client printed.
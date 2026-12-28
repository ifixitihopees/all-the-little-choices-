# 17 — Phase 3B Recon: Native Domum Ornamentum Cutter Automation

Status: **STATIC RECON COMPLETE (2026-12-27)** — jar-level, verified against the
shipped jars. **RUNTIME CHECK (dev-world) = the next task**, per DEC-038/tracker:
confirm crafters actually use the cutter natively BEFORE the Architect's Table is
designed. Findings below are design inputs for the 3B spec, not decisions.

Method: extracted class files + data from the shipped jars and read their constant
pools (no decompiler needed; this machine has no JDK on PATH — see §Environment):
- `minecolonies-1.1.1457-1.21.1-snapshot.jar`
- `domum-ornamentum-1.0.223-snapshot-main.jar`

## 1. Native automation EXISTS — five worker buildings

MineColonies ships a `DOCraftingModule` inner class for each of:

| Building | Class |
|---|---|
| Sawmill | `BuildingSawmill$DOCraftingModule` |
| Stonemason | `BuildingStonemason$DOCraftingModule` |
| Fletcher | `BuildingFletcher$DOCraftingModule` |
| Glassblower | `BuildingGlassblower$DOCraftingModule` |
| Mechanic | `BuildingMechanic$DOCraftingModule` |

Each extends `AbstractCraftingBuildingModule$Domum`, which declares
`ModCraftingTypes.ARCHITECTS_CUTTER` as the building's crafting type. Each building
adds its OWN ingredient gating on top — verified on the Sawmill: it combines
`CraftingUtils.getIngredientValidatorBasedOnTags(TagConstants.CRAFTING_SAWMILL)`
with a static `ItemTags.PLANKS` check, so sawmill crafters only accept wood/plank
inputs. (The other four gate by their own tags — same pattern, per-class names
verified; exact per-building gates = runtime-check item.)

Client side: `DOCraftingWindow` — the building-window GUI shows cutter recipes.

## 2. The bridge: `ArchitectsCutterCraftingType`

`com.minecolonies.core.recipes.ArchitectsCutterCraftingType` (registered via
`ModCraftingTypesInitializer`) wraps DO's `ModRecipeTypes.ARCHITECTS_CUTTER` as a
MineColonies `RecipeCraftingType`. At runtime it:
1. enumerates `ArchitectsCutterRecipe`s from the `RecipeManager`
   (`getAllRecipesFor`),
2. resolves target blocks via `BuiltInRegistries.BLOCK` +
   `IMateriallyTexturedBlock.getComponents()` + `getValidSkins()` TagKey sets,
3. presents them to the crafter job system as `IGenericRecipe`s (input option
   lists + output).

`DomumOrnamentumUtils` bridges the colony request system
(`IConcreteDeliverable` → requested items) to DO blocks (`IMateriallyTexturedBlock`).
The Domum module's ingredient validator is namespace-aware (constant pool shows a
`domum_ornamentum` namespace check on recipe outputs — exact semantics inferred
from the pool, confirm at runtime).

## 3. OFF-SCREEN — workers never touch the physical cutter

Verified by jar-wide grep: **no MineColonies class references `ArchitectsCutterBlock`**
(the block/container/GUI classes). Colony automation transforms items inside the
crafter's workflow; the physical Architect's Cutter (`ArchitectsCutterBlock` +
`ArchitectsCutterContainer` + `ArchitectsCutterScreen`) is the **player fast-path
only**. This matches DEC-038's assumption and is the gap the Architect's Table fills
(visible, in-world labor — the native path is invisible).

## 4. Recipes are DATA — 136 shipped

DO ships 136 recipe JSONs under `data/domum_ornamentum/recipe/`. Two shapes:
- **Cutter type** (the interesting one):
  `{"type": "domum_ornamentum:architects_cutter", "block": "domum_ornamentum:shingle_flat", "count": 4}`
  — shingles (flat/slab), frames, block pillars, bricks/brick-extras, floating
  carpets, fancy doors/lights, gates, vanilla-compat trapdoors/doors…
- **Plain vanilla recipes** producing DO blocks (e.g. `brown_stone_bricks` =
  terracotta×2 + stone_bricks×2, shapeless) — craftable anywhere, crafter-usable
  via the normal recipe path.

`ArchitectsCutterRecipeInput` is a record wrapping a `Container` (the cutter GUI's
slots) implementing vanilla `RecipeInput`. Compat tags let other mods' blocks join
(doc 00 research) — **our own shaped-stock recipes could be datapack JSON, zero code.**

## 5. What this means for the Architect's Table (3B design inputs)

1. **Extend, don't rebuild**: the table can reuse `ARCHITECTS_CUTTER` recipes and
   mirror the Domum module pattern on our own `BuildingEntry` (pattern runtime-proven,
   DEC-034). No engine work needed to consume cutter recipes.
2. **The visible-labor gap is REAL**: native automation is off-screen — no worker-at-a-
   table, no progression, no skill signal. DEC-038's core value (citizen visibly shapes
   blocks over time; worker skill → batch quality) is NOT covered by the native system.
   This is the strongest confirmation yet that the table is worth building.
3. **Batch quality rides clean**: native cutter outputs are plain `ItemStack`s with no
   quality data — our DEC-037/2B batch data component can attach to the table's output
   without touching DO or the native path.
4. **Player fast-path decision stays open**: replace the cutter GUI vs keep it beside
   the table = spec decision (DEC-038 left it open pending exactly this recon; recon
   says the two paths are fully independent, so "keep both" is cheap).

## 6. Runtime check plan (NEXT TASK — dev-world, before any 3B design)

The static recon proves the machinery exists; the tracker requires in-world
confirmation. Plan (mirrors the proven lab pattern — `ATLCWearLab`/`ATLCBatchLab`):
1. **Registration + recipe load** (small dev lab, config-gated, ServerStartedEvent):
   assert `ModCraftingTypes.ARCHITECTS_CUTTER` is registered; count loaded
   `ArchitectsCutterRecipe`s from the `RecipeManager` (expect ~136 files minus
   non-cutter-type entries); assert a Sawmill `DOCraftingModule` resolves cutter
   recipes through the plank gate.
2. **Crafter proof** (stronger, if the lab pattern allows): programmatic colony +
   sawmill (`ATLCGrowthLab` colony creation = the working reference), assign a
   worker, observe a DO item actually produced in-world.
3. Feed results into the 3B spec: extend-vs-replace decision, table mechanics,
   batch-quality hook placement.

## Environment notes (verified 2026-12-27, corrects 09_DEV_WORKFLOW.md)

- JDK 21 (Corretto 21.0.13.1) is at `~/.local/opt/amazon-corretto-21.0.13.1.2-linux-x64`
  (NOT the old workspace-root path in doc 09). Not on default PATH — export JAVA_HOME.
- Gradle wrapper jar was missing (not committed, per README) — restored with the
  README's curl command. **curl works now** (doc 09 says blocked — stale).
- `./gradlew compileJava` (online): BUILD SUCCESSFUL on the committed Phase 3A tree.
- **Do NOT use `--offline`**: it fails at `cacheVersionExecutableClient1.21.1`
  (client.jar not in the project-local cache). Network is available; build online.
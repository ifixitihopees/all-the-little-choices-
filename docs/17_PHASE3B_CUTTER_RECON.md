# 17 — Phase 3B Recon: Native Domum Ornamentum Cutter Automation

Status: **RUNTIME-VERIFIED (2026-12-27)** — static jar recon + live dev-server lab
(`ATLCDOReconLab`, DO RECON: PASS 14/14). The native Domum Ornamentum cutter
automation is proven live BEFORE the Architect's Table is designed (DEC-038).
Findings below are design inputs for the 3B spec, not decisions.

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
`domum_ornamentum` namespace check on recipe outputs) — **runtime-confirmed**:
the sawmill validator accepts oak planks and rejects cobblestone (§7 KILL 4e/4f).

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

## 6. Runtime check plan — DONE (see §7)

The static recon proved the machinery exists; the tracker required in-world
confirmation. Executed 2026-12-27 as a config-gated dev lab
(`src/main/java/com/allthechoices/core/compat/ATLCDOReconLab.java`, toggle
`doReconLab` in `atlc_core-common.toml`, runs at ServerStartedEvent behind the
MineColonies + domum_ornamentum class-presence guards, DEC-013).

## 7. Runtime results — DO RECON: PASS (14/14) (2026-12-27)

Ran on the existing dev world (`runs/server/`), all reads + in-memory module
instantiation, no world writes, re-run-safe. Log: `runs/server/logs/latest.log`,
tag `[ATLC DO Recon]`.

| # | Check | Result |
|---|---|---|
| KILL 1 | `ARCHITECTS_CUTTER` type in the CRAFTING_TYPES registry | PASS — key `minecolonies:architects_cutter` |
| KILL 2 | cutter recipes loaded by the server's RecipeManager | PASS — **80** recipes |
| KILL 3 | `ArchitectsCutterCraftingType.findRecipes()` discovers them | PASS — 80 found, **80 DO-namespace outputs** (samples: `fancy_door_creeper → fancy_door`, `panel_full → panel`, `post_turned → post`) |
| KILL 4a | sawmill entry has the DO crafting producer | PASS — `sawmill_do_craft` among `[sawmill_work, sawmill_craft, sawmill_do_craft, craft_settings, craft_task_view, stats_module]` |
| KILL 4b | `produceModuleWithoutBuilding("sawmill_do_craft")` instantiates | PASS — `BuildingSawmill$DOCraftingModule` |
| KILL 4c | module supports the cutter crafting type | PASS — 1 supported type |
| KILL 4d | `isRecipeCompatible(sampleCutterRecipe)` | PASS — accepts `domum_ornamentum:fancy_door_creeper` |
| KILL 4e/4f | ingredient validator gates materials | PASS — oak planks=true, cobblestone=false |
| KILL 5 | all five buildings have entry + DO producer | PASS — sawmill/stonemason/fletcher/glassblower/mechanic × `*_do_craft` |

**Numbers that correct the static recon:**
- 136 shipped recipe JSONs → **80 are cutter-type** (the rest are plain vanilla
  recipes producing DO blocks, §4). The 80 all resolve to DO-namespace outputs.
- The lab also proved the module system is live end-to-end in memory: a real
  `DOCraftingModule` instance accepts a real cutter recipe.

**Two gotchas found at runtime (feed the 3B spec + any future lab):**
1. **Registry key ≠ id**: the CRAFTING_TYPES registry is namespaced
   `minecolonies` and entries are registered under the type id's **path** —
   `minecolonies:architects_cutter`, not the full `ARCHITECTS_CUTTER_ID`
   (`domum_ornamentum:architects_cutter`). Look up by path, or scan.
2. **Module producer keys are lowercase**: `sawmill_do_craft`, not the field name
   `SAWMILL_DO_CRAFT`. `BuildingEntry.produceModuleWithoutBuilding(key)` looks up
   `ModuleProducer.ALL_MODULES` by that exact lowercase string — the uppercase
   field name returns null and NPEs inside the engine method.

**Not attempted (honest scope note):** the full end-to-end citizen-crafting sim
(colony + worker + request system + AI timing → a DO item physically produced in
the world). The deterministic machinery proof above covers the runtime half; if
the user wants the in-world sim as a design input, it's a separate (bigger) lab
built on the `ATLCGrowthLab` colony-creation reference.

**Regression check in the same log:** WEAR LAB PASS (10/10), QUALITY SLICE PASS
(14/14), BATCH QUALITY PASS (9/9), BUILDING VERIFY PASS, GROWTH VERIFY all-true;
BRIDGE/STATUS labs self-skipped (their lab colonies already exist — re-run-safe).

## Environment notes (verified 2026-12-27, corrects 09_DEV_WORKFLOW.md)

- JDK 21 (Corretto 21.0.13.1) is at `~/.local/opt/amazon-corretto-21.0.13.1.2-linux-x64`
  (NOT the old workspace-root path in doc 09). Not on default PATH — export JAVA_HOME.
- Gradle wrapper jar was missing (not committed, per README) — restored with the
  README's curl command. **curl works now** (doc 09 says blocked — stale).
- `./gradlew compileJava` (online): BUILD SUCCESSFUL on the committed Phase 3A tree.
- **Do NOT use `--offline`**: it fails at `cacheVersionExecutableClient1.21.1`
  (client.jar not in the project-local cache). Network is available; build online.
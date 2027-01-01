# Common Gotchas & Solutions

This document captures technical pitfalls discovered during development, organized by category. Check here before debugging anything new.

## MineColonies / Structurize API

### StructurePlacer progress initialization
**Problem:** `StructurePlacer.executeStructureStep` unconditionally calls `setProgressPos(progress)`, but the iterator only seeds from `NULL_POS=(-1,-1,-1)`. Starting at `BlockPos.ZERO` makes it advance (0,0,0)→(1,0,0), so cell (0,0,0) is never visited.

**Solution:** Always start progress at `AbstractBlueprintIterator.NULL_POS`, not `BlockPos.ZERO`.
- Found in: Phase 3D Stage 0 spike (commit 4e65842)
- Reference: Growth Lab `placeTier` also passes ZERO — same latent bug, invisible because house bbox corners are air

### Blueprint size getters return different types
**Problem:** `Blueprint.getSizeX()`/`getSizeZ()` return `int`, but `getSizeY()` returns `short`. Mirror `BlueprintUtil.writeBlueprintToNBT`'s own casts.

**Solution:** Use explicit casts when reading blueprint dimensions:
```java
int x = (int) blueprint.getSizeX();  // already int
int y = (short) blueprint.getSizeY(); // short → int
int z = (int) blueprint.getSizeZ();   // already int
```

### EntityBlock auto-minting
**Good news:** BlockEntities with `EntityBlock` path are auto-minted during placement — no explicit mint call needed. Verified in Phase 3D Stage 0b spike (16/16 BEs auto-minted).

### Playerless server entity tick freeze
**Problem:** `ServerLevel.tickChildren` gates the ENTIRE entity loop behind `if (flag1 || this.emptyTime++ < 300)` where `flag1 = !players.isEmpty() || ForcedChunkManager.hasForcedChunks(this)`. On a playerless headless server with no NeoForge forced chunks, `flag1` is always false → `emptyTime` climbs → at 300 the entity loop STOPS PERMANENTLY.

**Solution:** Call `ServerLevel.resetEmptyTime()` every server tick via `ServerTickEvent.Post` listener (DEC-047). Belt-and-suspenders: immune entity-tick ticket + re-assertion of worker's current chunk every 20 ticks.

**Impact:** MODPACK-WIDE — any playerless dedicated server stops ticking ALL entities after 300 empty ticks unless something keeps flag1 true.

### Sound registration timing
**Problem:** `ModSoundEvents.<clinit>` NPEs if our constructor runs before MineColonies' placeHolder static is assigned (parallel mod loading). A failed `<clinit>` is PERMANENT + contagious → mod-load failure.

**Solution:** Move sound registration to `FMLLoadCompleteEvent` (all mods constructed + registered by then). Don't try to register in your own constructor.
- Found in: Phase 3B Stage 2 (DEC-050)

### JobEntry.Builder requires all three fields
**Problem:** `JobEntry.Builder` requires ALL THREE fields non-null: `jobProducer` + `registryName` + **`jobViewProducer`**. Missing jobViewProducer crashes at registration.

**Solution:** Use `DefaultJobView::new` for the view producer (same core-view pattern as BuildingEntries).
- Found in: Phase 3B Stage 1

### Module producer keys are LOWERCASE
**Problem:** Uppercase field names NPE when looking up module producers. The engine uses lowercase keys internally.

**Solution:** Always use lowercase strings for producer lookups, e.g., `"sawmill_do_craft"` not `"SAWMILL_DO_CRAFT"`.

## Domum Ornamentum

### Composite block doesn't exist
**Problem:** DO 1.0.223 (and up to 1.0.237) has zero composite classes or lang entries. The "composite block" feature was never released for 1.21.1.

**Solution:** Build your own custom block with BlockEntity layer stack (DEC-053). DO stays as material catalog per doc 18.

### Cutter recipe inputs are OR-slots
**Problem:** `IGenericRecipe.getInputs()` returns a list of OR-slots — recipe inputs are alternatives, not AND requirements. E.g., `fancy_door_creeper` takes cream_stone_bricks OR many other blocks.

**Solution:** Match against any input in the slot list, not all inputs simultaneously.

### Classifier rule for LIGHTING
**Problem:** Using `contains("light")` matches `light_brick*` (colored bricks), not just lighting fixtures.

**Solution:** Use `endsWith("_light")` to classify lighting correctly.
- Found in: Phase 3B Stage 4 coverage map (doc 18)

## Registry & Block Registration

### Registries.BLOCK singular key
**Problem:** In 1.21.1, the registry key is `Registries.BLOCK` (singular), not `Registries.BLOCKS`.

**Solution:** Use singular form consistently. Check NeoForge docs for each registry name.

### Hardcoded namespace in getRegistryName
**Problem:** Some MineColonies methods hardcode the `minecolonies` namespace in registry lookups, breaking custom buildings.

**Solution:** Use `getOptional()` lookup pattern instead of direct registry access with hardcoded namespace.

## Particle Types (1.21.1)

### BlockParticleOption wrapper required
**Problem:** `ParticleTypes.BLOCK` is `ParticleType<BlockParticleOption>` which does NOT extend `ParticleOptions` in 1.21.1.

**Solution:** Wrap block states: `new BlockParticleOption(ParticleTypes.BLOCK, state)` before calling `sendParticles`.
- Found in: Phase 3B Stage 2

### SoundEvents that don't exist
**Problem:** Some sound events mentioned in older docs/code don't exist in 1.21.1 (e.g., `UI_CARTOGRAPHY_TABLE_USE`).

**Solution:** Always verify against the real jar before using. Common alternatives:
- `UI_CARTOGRAPHY_TABLE_TAKE_RESULT` (exists)
- `BREWING_STAND_BREW` (exists)
- Check `SoundEvents` class in client.jar for available constants

## Random Number Generation

### java.util.Random consecutive-seed correlation
**Problem:** Using consecutive seeds with `java.util.Random` makes wall jitter uniform + pop-outs all-or-nothing.

**Solution:** Use SplitMix64 seed mixing for better distribution. Add distribution regression tests to catch this.
- Found in: Phase 3A degradation (wear lab)

## Build & Runtime Environment

### Gradle offline mode fails
**Problem:** `--offline` flag fails at `cacheVersionExecutableClient1.21.1` because client.jar isn't in the project-local cache.

**Solution:** Always build online. Network works in sandbox (stale "blocked" note corrected 2026-12-27).

### Run directory is runs/server/ (plural)
**Problem:** The real run directory is `runs/server/` (plural — `runs { }` block in build.gradle), NOT `run/server/`.

**Solution:** Delete `runs/server/world/` for fresh-world tests, not `run/server/world/`.

### Lab config flags location
**Problem:** Need to know where to toggle lab flags for testing.

**Solution:** Config file: `runs/server/config/atlc_core-common.toml`. Set relevant lab flags to `true` before running.

## Blueprint & Structure Packs

### Jar-pack layout convention
**Convention:** `resources/blueprints/<modid>/<packname>/pack.json`

**Loader behavior:** `ServerStructurePackLoader.onServerStarting` calls `findResource("blueprints", modId)` then lists that subdir. Game-dir packs at `<gamedir>/blueprints/<pack>/` auto-register at server start.

**Gotcha:** Lab re-discovery throws "already registered" on 2nd+ runs (handled with warn).

### TE schematic NBT timing
**Problem:** Applying TE schematic NBT after `addNewBuilding` leaves level stuck at 0.

**Solution:** Apply TE schematic NBT BEFORE calling `addNewBuilding`.
- Found in: Phase 3A Growth Lab

### Glass panes are IronBarsBlock
**Problem:** Glass panes use `IronBarsBlock` in this stack → world recomputes connection flags after placement.

**Rule:** Design data owns block identity, the world owns runtime connection state. Labs should accept connection drift as WARN, orphans by block identity only.

## Data Persistence

### SavedData.Factory pattern
**Reference:** Use `SavedData.Factory` + `getDataStorage()` machinery for persistence. Verify with real round-trip tests (save → load → compare exact).

**Phase 2A proof:** Factor equivalence verified (0.6468==0.6468) — re-attach on load rebuilds identical modifier.

### ItemStack data components
**Pattern:** Batch quality rides on ItemStack as vanilla NeoForge data component (`Registries.DATA_COMPONENT_TYPE`). Survives NBT round-trip.

**Reference:** Phase 2B batch quality implementation.

## Performance & Scaling

### Ghost citizen cost model
**Measured:** 10k ghosts = 0.216 ms/tick (0.4% of budget), 50k = 0.877 ms, ~393 B RAM each.

**Bottleneck:** Data layer is NOT the bottleneck. Binary saves ~176 B/citizen (chunked dirty-flag saves mandatory ≥25k).

### Entity tick cost with objects
**Pending:** Re-measure ghost tick cost WITH Minecraft objects/attachments in dev env before first scale milestone.

## API Verification Workflow

**Always verify against real jars before using:**
1. Use `javap` to inspect method signatures
2. Check if class/method exists in the shipped jar version
3. Don't trust documentation or AI-generated code blindly — agent-invented APIs have been found multiple times

**Reference tools:**
- `tools/panel/.gh_token` for GitHub API access
- Client jar at `~/.gradle/caches/modules-2/files-2.1/net.minecraft/client/...`
- MineColonies jar in localRuntime dependencies

---

**Last updated:** 2026-12-30  
**Maintained by:** Check this doc BEFORE debugging anything new. Add entries when you discover gotchas.

---

## Phase 3D Stage 4 gotchas (2026-12-30)

### A lab that unconditionally returns `true` is worse than no lab
`ATLCCutterCraftLab` originally printed *"Recipe file verified: … exists in build/libs/…"* and
*"Recipe format verified: matches DO Architect's Cutter JSON schema"* from two methods that just
`return true`. They checked nothing and manufactured a **3/3 PASS** that was reported as proof.
The moment both stubs were replaced with real runtime lookups, the same lab **failed** and
handed us the actual root cause. **Rule: every `check(...)` must assert something observable.
If you cannot write the assertion, delete the check — do not stub it.**

### MineColonies silently drops cutter recipes whose input is not a DO textured block
`com.minecolonies.core.recipes.ArchitectsCutterCraftingType.findRecipes` (bytecode-verified
2026-12-30) wraps only `ArchitectsCutterRecipe`s whose `getBlockName()` resolves to a block
`instanceof com.ldtteam.domumornamentum.block.IMateriallyTexturedBlock`. Everything else is
**dropped without a log line**. Symptom: DO's recipe manager reports 81 architects-cutter recipes
while `ModCraftingTypes.ARCHITECTS_CUTTER.get().findRecipes(...)` — the path the Architect's Table
uses — reports 80, and your datapack recipe is simply absent. **A data-only cutter recipe can never
be the builder's route.** Use the ATLC role-stack path in `ATLCArchitectsTableModule` instead.
The two holders disagreeing by a small count is the tell — always log BOTH counts.

### `cube_all` can never show wall layers
One texture on six faces cannot be cladding outside, plaster inside, and strata at the cut.
Layered walls need **per-face elements** (`outer`/`inner`/`section`) plus a `facing` property.
Rotate with the blockstate's `y: 0/90/180/270` (vanilla directional-block trick) instead of
hand-writing a model set per facing — 21 generated models cover 84 variants.

### Wall layers are OUTSIDE → INSIDE, always (DEC-055)
`ATLCWallSegment` and `ATLCCompositeWallBE.Layer` both index layer[0] as the **exterior**.
`craftWallSegment` used to emit structure first, so `getExteriorMaterial()` never matched a real
material and every crafted wall rendered the blank default face. Emit in role order
`exterior_finish → structure → insulation → interior_finish`. An older lab check even asserted
"layer order preserved (structure first)" — it was testing the wrong invariant.

### A table stack can match two recipes at once
The wall role stack (planks + cobblestone + wool + calcite) also satisfies DO's
`oak_planks → fancy_door` cutter recipe. If the DO lookup runs first, the builder's wall becomes
a door. **The ATLC wall path is deliberately checked first**; partial stacks still fall through.

### Placing a blockstate-property block by hand does not stamp layers
`COMPOSITE_WALL_ITEM` placement creates an empty BE. Only `ATLCWallSegmentItem.use()` stamps a
layer stack, and only when the stack carries a valid `wall_segment_layers` data component.

### Asset-graph validation is cheap — run it
`tools/`-free one-liner: parse the blockstate, walk every variant's model, resolve each texture
id to `assets/<ns>/textures/<path>.png`. Catches typos that would otherwise show up in-game as
magenta/black. Vanilla `minecraft:` refs will "fail" the filesystem check and should be ignored.

### `private static boolean built` makes a dev demo exist in ONE world only
A static flag is per class-loader, not per server. `ATLCWallShowcaseYard` returned early once it
was set, so in a dev client the yard appeared in the first world of the session and was **absent
from every world after that** — i.e. absent from exactly the fresh-world check the docs tell you
to run. Symptom: the `[ATLC ShowcaseYard] ... built at` line appears once per JVM, no matter how
many worlds you open. Fix: rebuild at every server start (make the builder idempotent — clear
your own footprint first), like `ATLCWearYard`. Never gate a demo behind a static "already done".

### A ground scan that reads the yard's own blocks drifts upward every restart
Scanning "highest solid block" over a footprint that contains your own previous build makes the
yard climb (first restart after the guard was removed landed at `floor Y=79` instead of 76 — one
wall height up). Skip your own block type in the scan (`state.is(COMPOSITE_WALL.get())`), and
skip leaves/logs so a tree can't lift the whole build onto a plinth.

### `Item.use` is NOT the block-click hook — `useOn` is
`ServerPlayerGameMode.useItemOn` calls `ItemStack.useOn(request)`; `Item.use` only runs for an
empty-air click (the client reaches `gameMode.useItem` only after `useItemOn` returns PASS).
A placement handler written in `use()` therefore depends on an accidental fall-through and has to
re-raytrace the target itself. Put placement in `useOn(UseOnContext)` (clicked block + face + hand
for free), factor the world write into a pure helper, and drive that helper from a lab — the
`ATLCWallSegmentItem` handler lived in `use()`, could not be tested, and a lab that claimed to
cover "placement logic" never called it.

### Block-face UV orientation is invisible in a JSON diff — verify it mechanically
`"rotation": 90|180|270` on an element face is applied by `BlockFaceUV.getShiftedIndex`
(`(index + rotation/90) % 4`) over the vertex order in `net.minecraft.client.renderer.FaceInfo`.
Guessing goes wrong: our section strata were horizontal bands, correct on the top face but on the
wrong axis on the east/west cut ends, so the cross-section did not line up at the corner.
`tools/verify_wall_visuals.py` mirrors that math (plus the blockstate `y` rotation) and asserts
which world edge each face's cladding band touches, per variant — run it after any model change;
`--preview` writes a cube-net PNG so you can look at it without a client.

### A block that gains blockstate properties breaks "world == blueprint" comparisons
Both wall labs asserted `worldState.equals(blueprintState)` under a comment saying the composite
wall had *zero* blockstate properties. After DEC-056/057 it carries `exterior` + `facing`, both
derived from the BE / the placement click, so every placed cell "mismatched" the blueprint's
default variant (Stage 2 run 2: 36/36 mismatches, 18/19). Blueprints hold block identity, not
BE-derived render state — use `ATLCCompositeWall.matchesBlueprintState(world, blueprint)`, which
excludes the render properties by name.

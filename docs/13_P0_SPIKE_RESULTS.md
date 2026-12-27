# 13 — P0 SPIKE RESULTS

> Date: 2026-12-25 · Both P0 spikes from `05_TASK_TRACKER.md` executed. Headline: **both PASSED.**
> Procedural buildings are feasible via public API only (DEC-013 intact), and "thousands of citizens" is safe at the data layer (DEC-014 confirmed).

---

## Spike A — Runtime-generated blueprints through Structurize/MineColonies

**Question:** Can we feed procedurally-generated buildings into MineColonies' builder pipeline using **public API only** (DEC-013: no mixins/coremods/invasive reflection)?

**Verdict: YES.** Two viable routes, both built entirely from public constructors/methods. In-game end-to-end verification is the only remaining step.

### Versions traced (source-read, not guessed)
- MineColonies: branch `version/1.21` (tag `v1.21.1-1.1.1457-snapshot`) — `gradle.properties`: `exactMinecraftVersion=1.21.1`, `structurize_version=1.0.837-1.21.1-snapshot`
- Structurize: branch `release/1.21` (tag `v1.21.1-1.0.840-snapshot`)

### The pipeline, traced (file:line)
1. `WorkOrderBuilding.create()` builds a per-level schematic path from `building.getBlueprintPath()` — note it appends the level digit: `.../name` + `<targetLevel>.blueprint` (`core/colony/workorders/WorkOrderBuilding.java:49-81`, path logic at :65-66)
2. `AbstractWorkOrder.loadBlueprint()` → `ColonyUtils.queueBlueprintLoad(world, pack, path, callback)` (`core/colony/workorders/AbstractWorkOrder.java:428-440`)
3. **`ColonyUtils` lives in the API package** `com.minecolonies.api.util` — `queueBlueprintLoad` is public and asyncs `StructurePacks.getBlueprint(pack, path, env, registryAccess)` on the IOPool (`api/util/ColonyUtils.java:49-70`)
4. `AbstractWorkOrder.setBlueprint(Blueprint, Level)` is **public** — a `Blueprint` object can be injected directly (`AbstractWorkOrder.java:561`)

### Structurize-side capabilities (all public)
- `Blueprint` has **public in-memory constructors**: empty `Blueprint(sizeX, sizeY, sizeZ, HolderLookup.Provider)` (`blueprints/v1/Blueprint.java:189`) and full `Blueprint(sizeX, sizeY, sizeZ, paletteSize, List<BlockState> palette, short[][][] structure, CompoundTag[] tileEntities, List<String> requiredMods, provider)` (`:152`) → **build a blueprint entirely in memory**
- `BlueprintUtil.writeBlueprintToNBT(Blueprint)` (`:206`) and `writeToStream(OutputStream, Blueprint)` (`:622`) are **public static** → we can serialize `.blueprint` files at runtime
- `StructurePacks.discoverPackAtPath(Path, immutable, modList, clientPack, owner)` is **public static** (`storage/StructurePacks.java:658`); packs are folders containing `pack.json` + `.blueprint` files
- `ServerStructurePackLoader`/`ClientStructurePackLoader` **auto-discover packs from mod jars** (`immutable=true`, owner = mod name) and local folders (`ServerStructurePackLoader.java:87,101`) → a structure pack shipped inside our mod jar is picked up automatically
- Custom building registration: `BuildingEntry.Builder` (`api/colony/buildings/registry/BuildingEntry.java`) + `DeferredRegister<BuildingEntry>` — the exact pattern vanilla uses in `ModBuildingsInitializer.java:22-40` (`DeferredRegister.create(CommonMinecoloniesAPIImpl.BUILDINGS, MOD_ID)`)
- `TileEntityColonyBuilding.setBlueprintPath(String)` is **public** (`:582`); pack resolution has a graceful `hasPack` check + `pendingBlueprintFuture` fallback (`:700-706`)

### The two routes
- **Route 1 (recommended): pack-based.** Bundle (or generate at runtime) a structure pack — `pack.json` + one `.blueprint` NBT file **per building level** — inside our mod jar (auto-discovered) or on disk (registered via `discoverPackAtPath`). Register custom building types via `BuildingEntry` + `DeferredRegister` pointing at our pack paths. The entire vanilla builder AI/scaffolding/supply pipeline consumes them unchanged. Lowest coupling, survives MC updates best.
- **Route 2 (fallback): in-memory injection.** Construct `Blueprint` via the public constructor, inject through `AbstractWorkOrder.setBlueprint()`. No files needed, but couples to work-order lifecycle timing; use only where Route 1 can't express what we need.

### Caveats / open items (source reading can't answer these — need the dev environment)
1. **End-to-end proof:** custom `BuildingEntry` → placement → builder AI → supply requests with our own pack. (Next P0 in dev env.)
2. **Level-file convention:** `WorkOrderBuilding.create()` appends the level digit to the path, so procedural generation must emit `<name>1.blueprint … <name>N.blueprint` (or we intercept via Route 2).
3. **`pack.json` schema:** `StructurePackMeta` parses it from a `JsonObject` — copy the schema from a vanilla pack rather than guessing.
4. **`requiredMods` gating:** our custom blocks in palettes need correct mod lists so packs warn/skip properly on mismatched installs.
5. **Palette/structure array format:** `short[][][]` = palette indices; verify against `readBlueprintFromNBT` expectations with a tiny round-trip test before scaling generation.

**Impact:** the feasibility gate in `12_PROCEDURAL_CITY_IDEAS.md` §2 **PASSES**. R9 downgraded (see risk register).

---

## Spike B — Ghost-citizen cost model (DEC-014 / Spec E v2)

**Question:** Before promising thousands of citizens: what does the Tier 1/2 data-only simulation actually cost per tick and per save?

**Verdict: The data layer is NOT the bottleneck.** "Thousands" is safe with enormous headroom. The real scale gates are entity/AI/materialization (Tier 0) and MC integration overhead — exactly what the tiered model was designed to isolate.

### Method
`spike_b/GhostCitizenBenchmark.java` (copied to repo at `docs/spikes/GhostCitizenBenchmark.java`) — JDK 21.0.13, `-Xmx2g`. Pure data model approximating a Spec E Tier 1 ghost: id/name/job/level/state, home+work+current position, 4 needs (hunger/energy/morale/hygiene), work progress + XP log, innovation, age, household, inventory usage, 24-slot schedule, 4 traits. Tick = needs decay, morale drift from need stress, state machine (COMMUTING/WORKING/EATING/HOME/SLEEPING/IDLE) with straight-line movement (**no A***, per Spec E), slow aging/death. Saves measured in two formats: binary (NBT-like `DataOutputStream`) and JSON.

### Results
| N ghosts | Tick (ms / full tick) | µs per citizen | Binary save | JSON save |
|---|---|---|---|---|
| 1,000 | 0.033 | 0.033 | 3.95 ms / 172 KB | 6.59 ms / 399 KB |
| 10,000 | **0.216** | 0.022 | 12.47 ms / 1.72 MB | 20.56 ms / 3.93 MB |
| 50,000 | **0.877** | 0.018 | 45.09 ms / 8.65 MB | 73.58 ms / 19.7 MB |

Memory (heap delta): **~393 bytes per ghost** → 10k ≈ 3.8 MB · 50k ≈ 18.8 MB · 100k ≈ 37.5 MB.

### Interpretation
- **Tick:** 10k ghosts = 0.22 ms = **0.4% of the 50 ms server tick budget**; 50k = 1.8%. Cost scales linearly (O(1) per citizen, no neighbor queries — and Spec E already mandates no A* for ghosts). Even 100k data-only citizens would be <2 ms.
- **Save:** binary ≈ 176 B/citizen vs JSON ≈ 411 B (2.3× smaller, ~1.7× faster). 10k binary = 12 ms — fine for periodic saves. 50k = 45 ms → **dirty-flag/incremental chunked saves are mandatory above ~25k** (already the Spec E plan; now it's a hard requirement, not a nicety).
- **Memory is trivial.** 393 B/ghost includes the name string, int[24] schedule, float[4] traits, object headers.
- **Caveat:** this is pure Java — no Minecraft objects. Real ghosts will carry attachments, sync packets, and event overhead. Next step: re-measure **in the dev environment** with actual MineColonies colonies before any scale milestone. But the biggest unknown ("will data-only sims flood the tick?") is now answered: no.

### What remains the real risk (R8 residual)
1. MC-integration overhead per ghost (attachments, data sync) — measure in-engine.
2. Materialization thrashing near the player — hysteresis on materialize radius + hard Tier 0 cap (~60-100) as designed.
3. Save IO at 50k+ — chunked dirty-flag saves in binary format.

---

## Next steps arising
1. ~~**Dev-env prototype (new P0):** Route 1 end-to-end~~ **DONE 2026-12-25 — see §Runtime proof below** (round-trip passed; `BuildingEntry` building is the remaining content piece).
2. **MC-integrated ghost tick measurement** (attachments live) before the first scale milestone.
3. Copy `pack.json` schema from a vanilla structure pack; document it in Spec F (procedural buildings).
4. Decide level-file naming convention for upgrades (`<name><level>.blueprint`).

---

## Runtime proof — 2026-12-25 (dev-env end-to-end, P0 CLOSED)

**Setup:** full MineColonies stack (minecolonies 1.1.1457 / structurize 1.0.837 / blockui / domum-ornamentum / multipiston) moved onto `localRuntime` in build.gradle (same pins, `transitive=false`); `./gradlew runServer` boots a real MC 1.21.1 NeoForge userdev dedicated server. MineColonies + Structurize both load and register their own packs (Colonial, Shire, …) before our lab runs at `ServerStartedEvent`.

**First run — 2 failures, both ours (stack worked):**
1. `atlc_proto` not auto-discovered. Root cause: wrong layout. `ServerStructurePackLoader.onServerStarting` calls `findResource("blueprints", modId)` and lists the returned subdir; MineColonies' own jar ships `blueprints/minecolonies/<pack>/pack.json`. **Convention: `resources/blueprints/<modid>/<packname>/pack.json`.** Fixed by moving the pack to `blueprints/atlc_core/atlc_proto/`.
2. ROUND-TRIP: FAIL on 2 of 5 hand-picked cell checks — arg-order bugs in `checkCell` (takes `(y,z,x)`, calls passed `(x,y,z)`-ish). The read-back values were *correct for the cells actually queried* → serialization was lossless. Fixed by replacing spot checks with a full 125-cell compare against `synthesizeCell`.

**Second run — the proof:**
```
[Structurize IO Worker] Registered structure pack: atlc_proto
[ATLC Blueprint Lab] jar-bundled pack 'atlc_proto' auto-discovered: YES
[ATLC Blueprint Lab] wrote …/runs/server/blueprints/atlc_gen/structures/testhut.blueprint (262 bytes)
[ATLC Blueprint Lab] ROUND-TRIP: PASS — synthesized blueprint survived write -> pack -> read-back (262 bytes)
```

**Additional facts learned:**
- Game-dir packs (`<gamedir>/blueprints/<pack>/`) are auto-registered at server start by the same loader → on 2nd+ runs the lab's `discoverPackAtPath` throws "already registered" (caught, logged as warn; harmless).
- NeoGradle 7 run DSL has no `jvmArgs()` on the run object (build error if used); default heap is fine for the lab.
- Lab is config-gated (`blueprintLab=true`, COMMON config) and guarded by `ModList.isLoaded("structurize")` — safe for production runs without the stack.

---

## §BuildingEntry recon (2026-12-26) — API cheat-sheet for the custom-building milestone

Method: javap decompile of the pinned minecolonies-1.1.1457 jar (no source needed).
All findings verified against the actual jar; nothing here is guesswork.

**The 4 pieces of a minimal custom building:**

1. **Block** — subclass com.minecolonies.api.blocks.AbstractBlockHut (concrete pattern from
   BlockHutSwineHerder = literally 3 methods):

       public class ATLCPrototypeHut extends AbstractBlockHut<ATLCPrototypeHut> {
           public ATLCPrototypeHut() { super(); }            // no-arg ctor is the vanilla pattern
           @Override public String getHutName() { return "atlc_prototype_hut"; }
           @Override public BuildingEntry getBuildingEntry() { return ATLCBuildings.PROTOTYPE_HUT.get(); }
       }

   AbstractBlockHut has NO remaining abstract methods. newBlockEntity() reuses MineColonies'
   own MinecoloniesTileEntities.BUILDING BE type — no custom BlockEntity registration needed.

2. **Building (server)** — reuse com.minecolonies.core.colony.buildings.DefaultBuildingInstance:
   new DefaultBuildingInstance(IColony, BlockPos, String schematicName, int maxLevel).
   Schematic name is a plain string (e.g. "farmer" in MC's own code) — does NOT need to resolve
   at registration; only at build time.

3. **View (client)** — reuse com.minecolonies.core.colony.buildings.views.EmptyView:
   new EmptyView(IColonyView, BlockPos) (no extra methods).

4. **Entry + registration** — BuildingEntry.Builder:
   setRegistryName(ResourceLocation) · setBuildingBlock(AbstractColonyBlock) ·
   setBuildingProducer(BiFunction<IColony,BlockPos,IBuilding>) ·
   setBuildingViewProducer(Supplier<BiFunction<IColonyView,BlockPos,IBuildingView>>) ·
   createBuildingEntry().
   Registry key (public API!): com.minecolonies.apiimp.CommonMinecoloniesAPIImpl.BUILDINGS
   = ResourceKey<Registry<BuildingEntry>> -> DeferredRegister.create(CommonMinecoloniesAPIImpl.BUILDINGS,
   "atlc_core"), registered to the mod event bus in the mod constructor. (MC itself uses
   ModBuildingsInitializer.DEFERRED_REGISTER, also public, but own-register keeps our namespace.)

**Circular block<->entry dependency is SAFE:** getBuildingEntry() is called ONLY at runtime
(newBlockEntity, setPlacedBy), never during registration (verified in bytecode). DeferredHolder
lazy .get() breaks the cycle. Registry order is also on our side: custom registries (BUILDINGS)
fire AFTER vanilla (BLOCKS/ITEMS), so the entry's supplier can safely call ATLCBlocks.PROTOTYPE_HUT.get().

**Gotchas:**
- Headless runServer does NOT load blockstate/model JSON — a custom block can boot without
  assets; client rendering would need blockstates/ + models/ (follow-up task).
- Mod-absent safety: wrap the building registration in a class-presence guard
  (Class.forName("com.minecolonies...") or ModList check) so atlc_core still boots without MC —
  same pattern as the blueprint lab guard.
- BuildingEntry.ModuleProducer exists for worker modules — not needed for the prototype hut.

## §Custom building milestone (2026-12-26) — prototype hut registration PASSED

**Result: `atlc_core:atlc_prototype_hut` registered on the live dev server — first real content piece on the proven MineColonies chain.**

Code (all in `com.allthechoices.core.building`):
- `ATLCPrototypeHut` — `AbstractBlockHut` subclass, 3 recon methods + `getRegistryName()` override (see gotcha #2)
- `ATLCBlocks` — `DeferredRegister` BLOCKS/ITEMS under `atlc_core`
- `ATLCBuildings` — `DeferredRegister.create(CommonMinecoloniesAPIImpl.BUILDINGS, "atlc_core")`; entry = `BuildingEntry.Builder` + `DefaultBuildingInstance(colony, pos, "testhut", 1)` + `EmptyView` (schematic = lab's `atlc_gen` pack file)
- `ATLCMineColoniesIntegration` — class-presence-gated register + `verifyBuildingRegistration(ServerLevel)` (checks BOTH the MineColonies BUILDINGS registry and the vanilla BLOCK registry via `registryAccess().registryOrThrow(...)`)
- `ATLCCore` — `hasMineColonies()` guard (`Class.forName(..., false, loader)` = classpath check without initializing MC classes) wires registration in the constructor + verify at `ServerStartedEvent`; mod-absent boot path unchanged

Runtime proof (`./gradlew runServer`, 2026-12-26):
```
[ATLC Core] MineColonies integration: registering custom building content 'atlc_core:atlc_prototype_hut'.
[ATLC Core] BUILDING VERIFY: PASS — 'atlc_core:atlc_prototype_hut' registered: block in BLOCK registry=true, hutName=atlc_prototype_hut, translationKey=com.atlc_core.building.atlc_prototype_hut
```

**New API gotchas found (1.21.1 / NeoForge 21.1):**
1. Vanilla registry keys are `net.minecraft.core.registries.Registries.BLOCK` / `.ITEM` — **singular**, and NOT on `net.minecraft.core.Registry` (compile error otherwise). `NeoForgeRegistries.Keys` only holds NeoForge's OWN registries.
2. `AbstractColonyBlock.getRegistryName()` **hardcodes `new ResourceLocation("minecolonies", getHutName())`** (bytecode-verified) — a helper for MC's manual `registerBlock` path. We don't use that path (DeferredRegister registers under `atlc_core` correctly), but we override `getRegistryName()` on the hut so MC-internal consumers see the real id.
3. `Registry` lookup: use `getOptional(ResourceLocation).orElse(null)` (clean); `getValue` does not exist in this mapping.

**Remaining (tracked):** client assets (blockstate/model JSON — headless server never loads them), in-world placement test with builder AI consuming the lab's `testhut` blueprint, translation key (`com.atlc_core.building.atlc_prototype_hut` is the auto-derived default).

---

## §Growing Croft in-world test (2026-12-27) — T1→T5 ladder VERIFIED on a real server (DEC-034)

**Question:** does the data-driven growth family actually place, upgrade, and stay consistent in a live world — through the *real* engine pipeline (WorkOrderBuilding → StructurePlacer → block placement), not just the generator's ladder test?

**Verdict: YES — 50 checks / 0 failures.** `ATLCGrowthLab` (dev-only, `atlc_core.growthLab` config, fired from `ServerStartedEvent`) on a fresh MC 1.21.1 + NeoForge 21.1.176 + MineColonies 1.1.1457 dev world:

- All 5 tiers placed via `WorkOrderBuilding` + `StructurePlacer` at (200, ~86, 200); per tier: WO target level/path ✓, building level/path ✓, block-entity pack/path/schematicName ✓, **world == blueprint on every non-air cell** (T1 666 → T2 718 → T3 901 → T4 1739 → T5 1947 cells), **0 orphans** in the footprint bbox, levels 1→5 synced across WO → building → TE. Final T5 footprint 17×16×21.
- **0 mismatches**; 95 pane-connection "drift" cells accepted as WARN (see finding 2).

### Runtime findings (baked into the lab + generator)

1. **TE NBT must be applied before `addNewBuilding`** — the engine's first-placement flow normally does this via `triggerSuccess`; a headless registration hits `upgradeBuildingLevelToSchematicData`, which bails on an empty `schematicName` (building would stay level 0 and never upgrade). Fix: apply the T1 blueprint's TE NBT (`schematicName`/corners) via `IBlueprintDataProviderBE.readSchematicDataFromNBT` right after minting the TE. With that: **building level == 1 immediately**, and every level-up WO resolves correctly.
2. **Glass panes are `IronBarsBlock` in this stack** (registry bytecode: `register("glass_pane", new IronBarsBlock(...))` — NeoForge 21.1.176 userdev jar; `StainedGlassPaneBlock extends IronBarsBlock` too). Consequence: after placement the world recomputes the pane's east/west/north/south connection flags from neighbours (`updateShape`: `isFaceSturdy(neighbor) && attachsTo(...)`), so a baked all-false state legitimately drifts to world-computed connections. **Architecture rule confirmed: design data owns block identity; the world owns runtime connection state.** The lab bakes all-false (a valid shipped state), accepts connection-flag-only drift (WARN, capped detail + count), and counts orphans by *block identity* (a drifted pane is not an orphan).
3. **`StateHolder.getProperties()`** returns `Collection<Property<?>>` (`net.minecraft.world.level.block.state.properties.Property`) — not `StateProperty` (that package doesn't exist in 1.21.1 mappings).
4. Lab is **re-run-safe**: skips with a log line if its colony (`ATLC-Growth-Lab`) already exists in the world (duplicate colony at the same position would collide on claimed chunks).

### What this closes / what's next

- Closes: "do generated tier blueprints work through the real MineColonies placement pipeline?" — yes, zero engine code for upgrades (DEC-033's core bet, now runtime-proven).
- Next (unchanged P0): design→physical block mapping so `atlc:*` design tokens stop mapping to AIR (DO shingles top candidate), then the builder-AI placement test (this lab's colony/building code is the working reference for colony creation).

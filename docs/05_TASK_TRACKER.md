# Task Tracker
## NEXT UP
- [ ] **PHASE 3A — degradation (DIRECTION CONFIRMED by user 2026-12-27: "lets try to do b, then a" = degradation first, then Architect's Table).** Spec DRAFTED: `docs/07_PHASE_SPECS/phase3a_degradation.md` — **awaiting user review, no code yet.** Per-room condition (0-100) decaying daily at a rate set by build quality (batch + material durability field in materials.json, additive); condition feeds room quality → housing satisfaction → colony status via the EXISTING cascade; repair restores; persists in the status ledger (schemaVersion 2, additive); WEAR LAB with 5 kill criteria + full regression. Out of scope (later homes): seasons, visual wear, collapse, repair labor economy (3B), real-building binding, heat deepening. **3B = Architect's Table** (DEC-038 — gets its own spec AFTER 3A ships; FIRST TASK = dev-world check of native DO cutter automation, `ArchitectsCutterCraftingType` verified in jar; BuildingEntry pattern proven DEC-034).
- [x] ~~**PHASE 2B — batch quality + builder skills**~~ DONE 2026-12-27 (**DEC-043**) — **BATCH QUALITY LAB PASS 9/9** (all five kill criteria + backward-compat). `ATLCBatchQuality` (skill 40% + tools 25% + facility 20% + era 15%); batch rides on ItemStack as vanilla NeoForge data component (`Registries.DATA_COMPONENT_TYPE`, survives NBT round-trip); room quality consumes batch (workmanship ±15, null = catalog default); builder skill xp rises via additive DailyInputs hook; era gate `material(id, era)` data-only; legible describe. Full loop proven: master housing-sat 83.5 vs apprentice 63.4 / 30d. Regression same run QUALITY 14/14 + BRIDGE 11/11 + STATUS 22/22. New `item` package.
- [x] ~~**PHASE 2 SPEC REVIEWED — ready to execute 2A on user go**~~ DONE 2026-12-27 (**DEC-042**) — 2A built + runtime-proven **STATUS LAB 22/22** (all five kill criteria green); regression BRIDGE 11/11 + QUALITY SLICE 14/14 same run. Persistence API runtime-verified (`SavedData.Factory`, `getDataStorage()`, `ICitizen.getId()`); package-discipline refinement (pure store in `status`, thin SavedData wrapper in `colony`); kill-3 proof = exact round-trips + factor equivalence + same-citizen deltas. Housing weight 2.0 (DEC-040) + season-multiplier hook baseline 1.0.
- [x] ~~**EXECUTE THE PLAN — Phase 1 quality slice**~~ DONE 2026-12-27 (**DEC-036**) — full chain built + **runtime-proven on a real dev server: QUALITY SLICE PASS 14/14**. `com.allthechoices.core.quality`: JSON catalogs (materials/rooms, data-only extensibility proven), quality model (R/U-value wall physics, bottleneck rule), citizen stats + NBT round-trip (DEC-021a), influence engine, ATLCQualityLab. All 4 kill criteria verified in-world: housing diverges morale (67.5 vs 58.9 / 30d), stats survive save/load, 12/12 materials map to registered blocks (AIR-killer dead), new room+material = zero code. Spec + results: docs/07_PHASE_SPECS/phase1_quality_slice.md.
- [ ] **Phase 3 planning input (DEC-038):** "The Architect's Table" — custom MineColonies building where a citizen visibly shapes blocks (layered-wall components + shaped stock; worker skill → batch quality). FIRST TASK of that spec: dev-world check of native DO cutter automation (`ArchitectsCutterCraftingType` verified in jar) before building anything. BuildingEntry pattern already proven (DEC-034).
- [ ] **Phase 2 planning input (DEC-037):** material batch quality (worker skill + tools + facility + era tech → quality on the produced stack; catalog defines type, stack carries batch) is a first-class Phase 2 piece — **now folded into the Phase 2 spec (milestone 2B)**; layered physical walls (DO/two-block-shell/custom options) + visible-labor direction specced Phase 3/lived-in phase. Spec A metallurgy slots behind batch quality (Phase 4). See doc 16 §5a.
- [x] ~~**Phase 1b: attach quality to LIVE MineColonies citizens**~~ DONE 2026-12-27 (**DEC-039**) — **BRIDGE: PASS 11/11** on a fresh dev world (`ATLCBridgeLab`, `atlc_core.bridgeLab`): real colony + real engine citizens, housing quality now moves the engine's own happiness number (well-housed 1.37 vs poorly-housed 1.21, factors 0.647 vs 0.451), modifier survives daily processing + NBT round-trip, QualityLab re-verified 14/14 same run. Findings: engine pre-populates ~10 default modifiers (ours coexists; weight tuning = Phase 2), engine `VALID_HAPPINESS_MODIFIERS` not extensible → re-attach modifier from persistent ATLC stats on load = Phase 2 requirement. Spec + results: docs/07_PHASE_SPECS/phase1b_live_citizen_bridge.md.
- [ ] Phase 1 build note: offline gradle needs the project-local `.gradle/caches/minecraft` populated (copied from `~/.gradle/caches` + neoformruntime artifacts) and a daemon started with the sandbox proxy (`GRADLE_OPTS` with current `HTTPS_PROXY` port — it changes per command). See 09_DEV_WORKFLOW.md for the recipe if added there.
- [ ] (superseded by doc 16) design→physical block mapping via DO shingles — kept as reference only; new architecture owns material→block mapping in Java at placement time
- [x] ~~FIRST GRADLE BUILD of atlc_core~~ DONE 2026-12-25 — BUILD SUCCESSFUL 3m33s, jar at build/libs/atlc_core-0.1.0.jar
- [x] ~~Control panel app~~ DONE 2026-12-25 — tools/panel/, http://localhost:8765
- [x] ~~Connect GitHub remote + first push~~ DONE 2026-12-25 — fine-grained PAT (Code R/W + Workflows R/W), force-pushed 6 commits over remote Initial commit, token saved in panel .gh_token (gitignored)
- [x] ~~Create GitHub repo + push~~ DONE 2026-12-25 — github.com/ifixitihopees/all-the-little-choices-, CI "Build" workflow: SUCCESS on 21453f3
- [x] ~~Add Create 6.0 as compileOnly dep~~ DONE 2026-12-25 — create-1.21.1:6.0.10-280:slim via maven.createmod.net, transitive=false; probe class compiles vs AllBlocks; CI SUCCESS on 36ec6f2
- [x] ~~Set up dev toolchain~~ DONE 2026-12-25 — JDK 21 + NeoForge MDK 1.21.1 + CI workflow, see 09_DEV_WORKFLOW.md
- [x] ~~Verify mod compatibility table~~ DONE 2026-12-25 — everything verified OK, see 02_MOD_LIST.md
- [x] ~~Investigate Create-Loconautics source~~ DONE 2026-12-25 — rider API EXISTS (entity-generic), IDockable cargo API, CC:Tweaked schedule API. See Spec G + 08_LICENSES.md
- [ ] License loose ends: check CF distribution rights for Waterworks + Sable Physics Compat (ARR); check Create: Aviate license on CF page (bot-blocked)
- [x] ~~DECISION: license for our own custom addons~~ DONE 2026-12-26 — **GPL-3.0-only (DEC-015)**, user directive "match MineColonies" (verified GPL-3.0 via GitHub API). Supersedes DEC-010 (MIT). Files flipped: LICENSE (full GPL text), gradle.properties, README, docs 04/08.
- [ ] Dev-env spike: MineColonies citizen sitting on Create seat inside Loconautics train car
- [x] ~~REVIEW 10/11/12 (+14)~~ DONE 2026-12-26 — reviews in `15_REVIEW_10_14.md`; **user decisions received (D1-D6, D8-D11) → logged DEC-016..025, picks promoted to 02_MOD_LIST**. **D7 CONFIRMED (DEC-026): room-level sockets + dual-mode composition** — manual room picking w/ add-later renovations AND "meet requirements" auto-compose, same blueprint pipeline; addendum in Spec C
- [ ] Spec H (DEC-027): mega-structure assembly stub drafted — prereqs: Aeronautics scaffold test (existing task below), Spec F load paths, Spec C segment schema; sequenced Era 6-7, NOT before room-system MVP
- [ ] Utility retrofit design (DEC-027): energy-type retrofit work orders (rewire steam->FE per room, cheap vs structural renovation) — Spec C addendum 2
- [ ] Per-room state schema (DEC-027): room = state unit (furniture quality/wear/cleanliness/heating/occupancy), aggregate+bottleneck building score, Tier-2-cheap struct — feed into Spec D/E detail design
- [ ] DESIGN TASK (DEC-028): quality-driven industries — furniture chain FIRST: Spec A material quality -> furniture-maker job/building (Era 2-3 menu, soft-era) -> furniture quality stats -> per-room state (Spec C add 2) -> morale/innovation (Spec D); generalize quality-through chains (tools, alloys, components) across all industries
- [x] ~~Prototype BuildingEntry hut — registration P0~~ DONE 2026-12-26 — `atlc_core:atlc_prototype_hut` registered + `BUILDING VERIFY: PASS` on dev server (entry in BUILDINGS registry, block in BLOCK registry); class-presence guard verified; 3 new 1.21.1 API gotchas logged in doc 13 (Registries.BLOCK singular key, hardcoded minecolonies namespace in getRegistryName, getOptional lookup)
- [x] ~~Client assets for atlc_prototype_hut~~ DONE 2026-12-26 — blockstate (4 facing variants: AbstractColonyBlock adds FACING), cube_all model, generated 16x16 placeholder PNG texture, lang keys (block/item/building name + .desc); validated (JSON parse, PNG integrity, parent/texture refs cross-checked vs client jar) + shipped in jar
- [ ] In-world placement test with builder AI (colony + citizen building the hut from the lab's testhut blueprint) — needs programmatic colony creation recon; last mile of the custom-building chain
- [x] ~~Spec C: medieval room-module catalog + socket schema v0~~ DONE 2026-12-26 — **Addendum 3 in Spec C**: 12-room medieval catalog (foyer..guard_post w/ satisfies-tags, energy, furniture hooks per DEC-028, maintenance classes) + socket schema v0 (door/window/sealed/utility/vertical kinds, connection rules, validator rules 1-8); weighted sampling confirmed as first generator approach
- [x] ~~Spec C: player customization layer (DEC-029)~~ DONE 2026-12-26 — **Addendum 4**: wall strips (multi-element walls), decor anchors (player furniture extras, DEC-028 items), derived insulation factor (Spec B U-values, window tradeoff, fuel consequence), extensibility rule (all-data catalogs, additive schema_version); validator rules 9-11
- [x] ~~Spec C: advanced geometry (DEC-030)~~ DONE 2026-12-26 — **Addendum 5**: 2D face grids (multi-span windows/doors + lintels), layered wall assemblies (series R-values — thick bad insulation okish), flooring + rug coverings, irregular massing YES / angled volumes NO-for-v1 (honest), volume-vs-heat formula (rule 12), open concept, Spec F beam/pillar interface, roof pitch + per-section caps + attics; validator rules 12-15
- [x] ~~Spec C: JSON schema files~~ DONE 2026-12-26 — 6 schemas (room, face_grid, wall_assembly, roof, support, **zone**) in `specs/json-schemas/` + `tools/generator/validate_schemas.py`
- [x] ~~Spec C: graph-generator prototype~~ DONE 2026-12-26 (user picked **Option B**) — `tools/generator/atlc_generator.py` + `flatten_viewer.py`; 3 sample buildings ALL VALIDATED **PASS, 0 errors/warnings** (rules 1,2,4,8,12,13,14,15): cottage_medieval (4 rooms), manor_renaissance (7 rooms, 1 support), villa_modern (6 rooms); reports in `tools/generator/output/*.report.json`
- [ ] Spec C: flatten a generated house through Spike A (runtime blueprint round-trip) -> in-world builder test — generator output -> Blueprint -> actually place in world (last mile). **Blocker found 2026-12-26:** design-layer `atlc:*` materials unregistered → real reader maps them to AIR; need design→physical block mapping in flatten step first (Domum Ornamentum shingles = top candidate, already in dev localRuntime)
- [x] ~~Dev tool (DEC-030): three.js 3D viewer~~ DONE 2026-12-26 — standalone per-building viewer (`flatten_viewer.py`: instanced meshes, layer-by-layer, legend, room click) + panel `/viewer` now renders ANY raw .blueprint (blueprint dropdown via new `/api/blueprints`, colors+roof flags via new `/api/materials` sourced from `atlc_generator.MATERIALS`, layer slider + roof toggle + wireframe + opacity); all endpoints smoke-tested (testhut + cottage + manor + villa)
- [x] ~~Generator invalid block ID~~ DONE 2026-12-26 — `minecraft:concrete` (doesn't exist) → `minecraft:gray_concrete` in MATERIALS/eras/roof default; pipeline regenerated, all PASS
- [x] ~~"The Growing Croft" data-driven family (DEC-033)~~ DONE 2026-12-26 — `tools/generator/atlc_growth_house.py`: first MineColonies building FAMILY with a physical growth ladder (T1 croft→T5 manor); zero-engine-code upgrades (WorkOrderBuilding level-substitution formula test-verified); growth discipline (every tier on previous tier's exact voxels, ADD/REPLACE/KEEP only, 0-orphans ladder test); 33 block states harvested from shipped jar; deployed to dev pack (`atlc_gen` structures + JSON); 7 tests green via `run_all.sh`; extension manual in `tools/generator/README.md`.
- [x] ~~In-world test of the Growing Croft family~~ DONE 2026-12-27 (**DEC-034**) — `ATLCGrowthLab` (dev-only `atlc_core.growthLab`) on a fresh 1.21.1 dev world: **50 checks / 0 failures** — T1→T5 placed via the real WorkOrderBuilding+StructurePlacer pipeline, world==blueprint on all 4971 cells, 0 orphans, levels 1→5 synced. Findings: TE schematic NBT before `addNewBuilding`; glass panes are `IronBarsBlock` → world owns connection flags (design owns block identity); lab re-run-safe. See doc 13 §Growing Croft in-world test.
- [ ] **NEXT P0: design→physical block mapping** (DO shingles top candidate) so `atlc:` design tokens stop mapping to AIR — then builder-AI placement test (`ATLCGrowthLab.java` = colony-creation reference). See 00_MASTER_INDEX NEXT P0
- [x] ~~Generator v2: 1-block walls + angled gable roofs + steampunk~~ DONE 2026-12-26 — **Spec C Addendum 6 (DEC-032)**: `shell_thickness` decoupled from thermal assemblies (villa 3-block walls → measured 1-block runs everywhere); merged roof heightfield + gable-end wall fill (0 AIR cells measured); physical stair skins as blockstate strings with NBT `Properties` (roundtrip PASS ×5, facing = uphill per MC semantics); steampunk era + townhouse_medieval + atelier_steampunk → 5 buildings, 0 schema failures; `render_check.py` vision tool (iso/top PNGs + thickness/roof/gable/stair measurements); wedge rendering (rotated InstancedMesh) in standalone + panel viewers; roof schema gained `stair_material`
- [ ] P0 spike (DEC-021a): citizen stat attachments minimal slice — 3 stats (job XP/morale/fatigue), save/load round-trip + one KubeJS MC Events hook proof — KILL CRITERIA: attachment API must survive round-trip
- [ ] P0 spike (DEC-021b): Spec G train-commute — citizen on Create seat inside Loconautics car (existing tracker spike, now formally kill-criteria)
- [ ] Test matrix (DEC-017): SNR + Loconautics + Sable in one dev world, shared track → then canonize trains
- [ ] Integration test (DEC-020): Serene Seasons × MineColonies farming jobs × heating/clothing needs × Spec E bg-sim — before shipping season-dependent features
- [ ] DESIGN TASK (DEC-019): era-adaptive conflict/raid system spec — scales to player's average era, more sophisticated than bandit reskin; Hordes Addon = candidate component; soft-era rule recorded in 03_PROGRESSION.md
- [ ] CALIBRATION HARNESS (DEC-022): far-colony scripted decay must be validated against real near-player physics sim results — build during collapse milestone
- [x] ~~P0 spike: Structurize runtime-generated blueprints~~ DONE 2026-12-25 — **PASSED, public-API only (DEC-013 OK)**: Route 1 = bundle/generate a structure pack (auto-discovered from mod jar via `discoverPackAtPath`) + custom buildings via `BuildingEntry`+`DeferredRegister`; Route 2 = in-memory `Blueprint` ctor + public `AbstractWorkOrder.setBlueprint()`. Details + caveats: `13_P0_SPIKE_RESULTS.md`
- [x] ~~P0 spike: ghost-citizen cost model~~ DONE 2026-12-25 — **PASSED**: data layer is NOT the bottleneck — 10k ghosts = 0.216 ms/tick (0.4% of budget), 50k = 0.877 ms, ~393 B RAM each; binary saves ~176 B/citizen (chunked dirty-flag saves mandatory ≥25k). Details: `13_P0_SPIKE_RESULTS.md`
- [x] ~~P0 (new, from Spike A): dev-env end-to-end proof~~ DONE 2026-12-25 — **`ROUND-TRIP: PASS` on a real dev server** (`./gradlew runServer`, MC 1.21.1 userdev + full MineColonies/Structurize stack booted). localRuntime wired (minecolonies/structurize/blockui/domum-ornamentum/multipiston, transitive=false, same pins). First run exposed 2 bugs, both ours: (1) jar-pack layout wrong (see next item), (2) checkCell arg-order bugs in the lab test itself (serialization was already lossless) → replaced hand-picked cells with full 125-cell structure comparison. NeoGradle gotcha: run DSL has no `jvmArgs()`. Details: `13_P0_SPIKE_RESULTS.md` §Runtime proof
- [x] ~~P0 (new, from Spike A follow-up): verify jar-pack auto-discovery layout~~ DONE 2026-12-25 — **convention confirmed: `resources/blueprints/<modid>/<packname>/pack.json`** (NOT `blueprints/<packname>/`). Proof: MineColonies jar ships `blueprints/minecolonies/<pack>/`; `ServerStructurePackLoader.onServerStarting` calls `findResource("blueprints", modId)` then lists that subdir. After moving our pack to `blueprints/atlc_core/atlc_proto/`: log shows `Registered structure pack: atlc_proto` + lab reports `auto-discovered: YES`. Also confirmed: game-dir packs (`<gamedir>/blueprints/<pack>/`) auto-register at server start, so the lab's re-discover throws "already registered" on 2nd+ runs (handled with warn).
- [ ] P0 (next content milestone, now unblocked): **one custom `BuildingEntry` building** — first real content on the proven runtime chain (register via `DeferredRegister`, blueprint from atlc_proto or runtime-generated, verify it places in-world)
- [ ] P0 (new, from Spike B): re-measure ghost tick cost WITH Minecraft objects/attachments in dev env before first scale milestone
- [ ] DEC-012/013/014 locked 2026-12-25: no MC rewrite (addon layer only, GPL fork = last resort) · no mixins/coremods/invasive reflection in our code · tiered citizen sim (Tier 0 physical ≤100 / Tier 1 ghost / Tier 2 background)
- [ ] P0: moddability audit of liked mods (Trade Post, SupplyLines, KubeJS MC Events, Serene Seasons, C&A, Central Kitchen, Pathfinding Ed, JadeColonies, mycolonies template) → append table to 10_MOD_CANDIDATES.md
- [ ] Watch Create: Aviate channel; note mechanics; test contraption scaffolds in dev world (doc 12 §6)
- [ ] DECISION: raid policy (fantasy mobs vs plausible bandits; The Hordes Addon?)
- [ ] DECISION: train canon — Loconautics-only vs Steam 'n' Rails port + Loconautics physics (test matrix)
- [ ] DECISION: logistics glue — SupplyLines vs Colony Logistics vs MCxCreate vs KubeJS homegrown
- [ ] Check Sable: Physics Compat coverage vs our Spec B (may save months of work)
- [ ] Pick between: Coasters 2.0 vs Coasters Simulated; Buoyancy Tweaks vs High Seas
- [ ] Define the 7 sub-level slot types (03_PROGRESSION.md)
- [ ] Write first addon spec in detail: A. Parametric Metallurgy (06_ADDON_SPECS/A_parametric_metallurgy.md)

## Blocked
- (none)

## Session log 2026-12-27
- ✅ **Phase 2B batch quality BUILT + runtime-proven (DEC-043)** — **BATCH QUALITY LAB PASS 9/9** on a fresh world: KILL1 skill→batch apprentice 34.0 vs master 70.0; KILL2 batch→room master 85.0 vs apprentice 64.0; KILL3 full loop master housing-sat 83.5 vs apprentice 63.4 / 30d; KILL4 era gate (insulation_board rejected era 1 / accepted era 2); KILL5 legibility "Masterwork batch (quality 83/100)"; ItemStack data component survives NBT round-trip (87.5); builder skill rises with work (L4 / 30d) into batch quality. Regression same run QUALITY 14/14 + BRIDGE 11/11 + STATUS 22/22. New `item` package (ATLCDataComponents + ATLCBatchLab); additive edits to quality (batch formula, WallLayer batch, DailyInputs skill-xp, era-gated material resolve).
- ✅ **Phase 2A status cascade BUILT + runtime-proven (DEC-042)** — **STATUS LAB PASS 22/22** on a fresh world: colony divergence (well=72.2 vs poor=58.1 qualityOfLife), nation standardOfLiving 72.2→65.1 when 2nd colony joins + reach tracks colony count, persistence lossless via real `getDataStorage()` machinery + re-attach rebuilds identical modifier (factor 0.6468==0.6468), event-driven (0 recomputes when clean / exactly 2 on mark+flush), housing weight 2.0 live. Regression BRIDGE 11/11 + QUALITY SLICE 14/14. New: `status/` (ATLCColonyStatus/ATLCNationStatus/ATLCStatusStore), `colony/` (ATLCStatusSavedData/ATLCStatusCollector/ATLCStatusLab). Docs updated same day; committed + pushed.
- ✅ **Phase 1 quality slice BUILT + runtime-proven (DEC-036)** — QUALITY SLICE PASS 14/14; JSON catalogs, R/U wall physics, bottleneck rule, citizen stats + NBT round-trip, influence engine; `atlc:`→AIR blocker dead by design (12/12 materials → registered blocks)
- ✅ **DEC-037 (material batch quality + layered physical walls) + DEC-038 (Architect's Table)** logged as Phase 2/3 planning inputs
- ✅ **Phase 1b live-citizen happiness bridge BUILT + runtime-proven (DEC-039)** — BRIDGE: PASS 11/11 on a fresh world; real MineColonies citizens' engine happiness now reflects ATLC housing quality; correct API packages javap-verified; engine-defaults discovery documented (dilution → Phase 2 weight tuning; not-extensible persistence → Phase 2 re-attach requirement)
- ✅ Clean re-run protocol fixed: the dev server's real run dir is `runs/server/` (plural — `runs { }` block in build.gradle), NOT `run/server/`; stale labs disabled in `runs/server/config/atlc_core-common.toml` before the fresh-world re-run
- ⏭ NEXT: **Phase 2 planning** — colony/nation status aggregation + material batch quality (DEC-037) + modifier weight tuning + re-attach-on-load design

## Session log 2026-12-26
- ✅ **BuildingEntry API recon COMPLETE** (jar decompile via javap; cheat-sheet in `13_P0_SPIKE_RESULTS.md` §BuildingEntry recon) — minimal custom building = 3-method `AbstractBlockHut` subclass + `DefaultBuildingInstance` + `EmptyView` + `DeferredRegister.create(CommonMinecoloniesAPIImpl.BUILDINGS, "atlc_core")`. No circular-dependency risk (block's `getBuildingEntry()` only called at runtime; BE type reuses MineColonies' own `BUILDING`).
- ✅ **Reviews delivered** → `15_REVIEW_10_14.md` (docs 10/11/12/14 verdicts + decision list D1-D11 with recommendations) → user to approve/edit
- ✅ **License flipped to GPL-3.0-only (DEC-015)** per user directive "match MineColonies" — LICENSE (full GPL text), gradle.properties, README, docs 04/08 updated; DEC-010 (MIT) superseded
- ✅ **User decisions D1-D10 received + logged (DEC-016..025)**; doc 10 picks promoted to 02_MOD_LIST; D4 "soft eras" directive recorded in 03_PROGRESSION.md; D7 explanation delivered in chat (pending confirm)
- ✅ **D7 CONFIRMED (DEC-026)** + user Q&A design directions logged (DEC-027): mixed-era energy, vertical sockets/stairs, per-room semi-separate stats, Spec H mega-structure stub (rocket factories + era-dependent gantry cranes)
- ✅ **Spec C graph-generator PROTOTYPE (Option B) DONE 2026-12-26** — `tools/generator/atlc_generator.py` (parametric: era + room-program → schema-conformant building JSON; adjacency placement w/ irregular massing + mixed heights, era-gated face grids, layered wall assemblies w/ R-U insulation physics, roofs, supports, heating zones) + `flatten_viewer.py` (three.js 3D, layer control, insulation color-coding). 3 samples ALL VALIDATED PASS (0 errors/warnings): cottage_medieval, manor_renaissance, villa_modern. New `zone.schema.json` + roof insulation_layer fix. Panel `parse_blueprint_nbt` parser landed.
- ⏭ NEXT: (1) flatten a generated house through Spike A → in-world builder test; (2) in-world placement test (colony-creation recon); (3) moddability audit of promoted mods; (4) citizen-stat spike (DEC-021a)

## Backlog
- [ ] Spec B: Universal Realistic Properties (fatigue, drag, mass)
- [ ] Spec C: Modular colony segments (Core + Socket JSON schema)
- [ ] Spec D: Citizen stats & inheritance (attachment schema)
- [ ] Spec E: Thread-safe background sim (architecture doc)
- [ ] Spec F: Segmented construction & structural collapse rules
- [ ] Quest framework decision (FTB Quests + KubeJS?)
- [ ] Spec G implementation plan (research done; building list in 06_ADDON_SPECS/G_minecolonies_trains.md)
- [ ] Region/resource scarcity generation approach (worldgen config vs datapack)
- [ ] Policy sliders UI approach (KubeJS screens vs custom addon)

## Done
- [x] Initial design doc captured (01_GDD.md)
- [x] Project bible structure created


### 2026-12-25 (runtime proof session)
- ✅ localRuntime wiring + first `runServer`: full MineColonies/Structurize stack booted on real MC 1.21.1 dev server; lab chain executed end-to-end
- ✅ Fixed jar-pack layout (`blueprints/atlc_core/atlc_proto/`) + lab full-structure comparison → `ROUND-TRIP: PASS` + `atlc_proto auto-discovered: YES`
- ✅ Both Spike A follow-up P0s closed; server cleanly stopped after proof
- ⏭ NEXT: one custom `BuildingEntry` building (first real content)

### 2026-12-25 (scaffold session)
- ✅ LDTTeam maven resolved: MC `1.1.1457-1.21.1-snapshot` = exact Spike A git tag; companions pinned from its POM
- ✅ ATLCBlueprintLab compiles green after 3 API fixes (5-arg discoverPackAtPath; getSizeX/Z are int; IFakeLevelBlockGetter → add blockui/domum/multipiston compileOnly)
- ✅ Brainstorm 2 captured → `14_LIVED_IN_WORLD_VISION.md` (lived-in world pillars + Mothership north star)
- ✅ Committed + pushed (5360372); CI 'build' running/expected green (dep resolution proven by compile)
- ⏭ NEXT: dev-env runtime proof (`localRuntime` + runServer → `ROUND-TRIP: PASS`), then custom `BuildingEntry`

### 2026-12-25 (late evening, cont. 2)
- ✅ Researched mod candidates → 10_MOD_CANDIDATES.md (Trade Post, SupplyLines, KubeJS MC Events, Spice of MC Life, Serene Seasons, Crafts & Additions, Central Kitchen, SNR port, + MC addon ecosystem list)
- ✅ Brainstormed MineColonies extensions → 11_MINECOLONIES_EXTENSION_IDEAS.md (9 systems: life stages, needs, shifts/strikes, policy, education, commuting, diagnostics, bg sim, era skins)
- ⏭ NEXT: user reviews both docs → decisions → promote to 02/04

### 2026-12-25 (late evening, cont.)
- ✅ Create 6.0.10-280 compileOnly dep wired + verified locally (probe class) + CI green
- ⏭ NEXT: MineColonies+Create seat dev-env spike; license loose ends (Waterworks/Sable on CF)

### 2026-12-25 (late evening)
- ✅ FIRST PUSH DONE — PAT via chat → token verified → saved to panel .gh_token → force-push main (21453f3)
- ✅ CI GREEN — "Build" workflow SUCCESS (~3.5 min) on GitHub Actions
- ⏭ NEXT: add Create 6.0 as compileOnly dep; MineColonies+Create seat dev-env spike

### 2026-12-25 (evening)
- ✅ Panel app built (checklist/code-viewer/build/push) + error-handled
- ✅ GitHub repo created by user; integration verified read-only
- ✅ Panel GitHub section (token push) added; wrapper jar auto-download; CI fixed (no wrapper needed)
- ⏭ NEXT: user creates fine-grained PAT → paste in panel → Save & Test → first push → watch CI go green

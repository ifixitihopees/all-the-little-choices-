# Task Tracker
## NEXT UP
- [x] ~~FIRST GRADLE BUILD of atlc_core~~ DONE 2026-12-25 — BUILD SUCCESSFUL 3m33s, jar at build/libs/atlc_core-0.1.0.jar
- [x] ~~Control panel app~~ DONE 2026-12-25 — tools/panel/, http://localhost:8765
- [x] ~~Connect GitHub remote + first push~~ DONE 2026-12-25 — fine-grained PAT (Code R/W + Workflows R/W), force-pushed 6 commits over remote Initial commit, token saved in panel .gh_token (gitignored)
- [x] ~~Create GitHub repo + push~~ DONE 2026-12-25 — github.com/ifixitihopees/all-the-little-choices-, CI "Build" workflow: SUCCESS on 21453f3
- [x] ~~Add Create 6.0 as compileOnly dep~~ DONE 2026-12-25 — create-1.21.1:6.0.10-280:slim via maven.createmod.net, transitive=false; probe class compiles vs AllBlocks; CI SUCCESS on 36ec6f2
- [x] ~~Set up dev toolchain~~ DONE 2026-12-25 — JDK 21 + NeoForge MDK 1.21.1 + CI workflow, see 09_DEV_WORKFLOW.md
- [x] ~~Verify mod compatibility table~~ DONE 2026-12-25 — everything verified OK, see 02_MOD_LIST.md
- [x] ~~Investigate Create-Loconautics source~~ DONE 2026-12-25 — rider API EXISTS (entity-generic), IDockable cargo API, CC:Tweaked schedule API. See Spec G + 08_LICENSES.md
- [ ] License loose ends: check CF distribution rights for Waterworks + Sable Physics Compat (ARR); check Create: Aviate license on CF page (bot-blocked)
- [ ] DECISION: license for our own custom addons (recommend MIT)
- [ ] Dev-env spike: MineColonies citizen sitting on Create seat inside Loconautics train car
- [ ] REVIEW 10_MOD_CANDIDATES.md + 11_MINECOLONIES_EXTENSION_IDEAS.md + 12_PROCEDURAL_CITY_IDEAS.md (brainstorm docs, 2026-12-25) → promote picks to 02_MOD_LIST + 04_DECISION_LOG
- [x] ~~P0 spike: Structurize runtime-generated blueprints~~ DONE 2026-12-25 — **PASSED, public-API only (DEC-013 OK)**: Route 1 = bundle/generate a structure pack (auto-discovered from mod jar via `discoverPackAtPath`) + custom buildings via `BuildingEntry`+`DeferredRegister`; Route 2 = in-memory `Blueprint` ctor + public `AbstractWorkOrder.setBlueprint()`. Details + caveats: `13_P0_SPIKE_RESULTS.md`
- [x] ~~P0 spike: ghost-citizen cost model~~ DONE 2026-12-25 — **PASSED**: data layer is NOT the bottleneck — 10k ghosts = 0.216 ms/tick (0.4% of budget), 50k = 0.877 ms, ~393 B RAM each; binary saves ~176 B/citizen (chunked dirty-flag saves mandatory ≥25k). Details: `13_P0_SPIKE_RESULTS.md`
- [ ] P0 (new, from Spike A): dev-env end-to-end proof — custom structure pack in jar + one `BuildingEntry` building + runtime `.blueprint` round-trip test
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

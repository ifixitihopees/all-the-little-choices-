# ALL THE LITTLE CHOICES — Project Bible (Master Index)
Minecraft 1.21.1 NeoForge modpack. Create + Create Aeronautics + MineColonies + custom addons.
Goal: longer & more enjoyable than GTNH via tech progression + worker/civilization depth, zero-magic realism.

## How to resume in ANY new chat
1. Upload/paste this folder (or just this index).
2. Say: "Continue the All the Little Choices project. Read 00_MASTER_INDEX.md."
3. Check 05_TASK_TRACKER.md for "next up" items.

## CURRENT STATE (updated 2026-12-26, generator-web verification session)
- Repo: github.com/ifixitihopees/all-the-little-choices- · CI 'build' green · PAT saved in `tools/panel/.gh_token` (gitignored, works from CLI — see 09_DEV_WORKFLOW.md milestones)
- **DEV-ENV RUNTIME PROOF PASSED:** `./gradlew runServer` boots real MC 1.21.1 + full MineColonies/Structurize stack; `ATLCBlueprintLab` logs `ROUND-TRIP: PASS` (full 125-cell lossless compare) and `atlc_proto auto-discovered: YES`. localRuntime = minecolonies/structurize/blockui/domum-ornamentum/multipiston (transitive=false)
- **Jar-pack layout convention CONFIRMED:** `resources/blueprints/<modid>/<packname>/pack.json` (loader: `findResource("blueprints", modId)` + list subdir — proven by MineColonies' own jar). Game-dir packs at `<gamedir>/blueprints/<pack>/` auto-register at server start.
- Spikes: A (runtime blueprints) PASSED + runtime-proven · B (ghost citizens 10k = 0.22 ms/tick) PASSED → doc 13
- **Custom building registration P0 DONE 2026-12-26:** `atlc_core:atlc_prototype_hut` (AbstractBlockHut + BuildingEntry + DefaultBuildingInstance/EmptyView) — headless `BUILDING VERIFY: PASS` (entry in MineColonies BUILDINGS registry + block in BLOCK registry); class-presence guard keeps atlc_core bootable without MC. See doc 13 §Custom building milestone.
- **Client assets DONE 2026-12-26:** blockstate (4 facing variants) + model + placeholder texture + lang for `atlc_prototype_hut`, validated + in jar. **Spec C Addendum 3+4+5 DONE:** socket schema v0 + 12-room medieval catalog (DEC-028 hooks) + player customization layer (walls/anchors/insulation — DEC-029) + advanced geometry (2D face grids, layered wall assemblies, volumes-vs-heat, open concept, Spec F supports, roof pitches — DEC-030). All-data extensibility rule holds throughout.
- **Spec C JSON schemas DONE 2026-12-26:** 6 schema files (room, face_grid, wall_assembly, roof, support, **zone**) in `specs/json-schemas/` — commit 64e7598 + this session's zone/roof fixes. Blueprint viewer layer control added.
- **Spec C graph-generator PROTOTYPE DONE 2026-12-26 (user picked Option B):** `tools/generator/atlc_generator.py` — parametric building generator (era + room-program config → schema-conformant building JSON): deterministic adjacency placement (irregular massing, mixed heights), era-gated face grids (windows/doors/openings + lintels), layered wall assemblies with R/U insulation physics, roofs (pitch/material per height group), supports (pillars when span > beam limit), heating zones (demand vs source output). `tools/generator/flatten_viewer.py` renders a building JSON to three.js 3D (instanced meshes, layer-by-layer control, legend, insulation color-coding). **3 sample buildings generated + VALIDATED — ALL PASS, 0 errors / 0 warnings** (validator rules 1,2,4,8,12,13,14,15): cottage_medieval (4 rooms, standard walls), manor_renaissance (7 rooms, rich walls, 1 support), villa_modern (6 rooms, standard walls). Outputs in `tools/generator/output/` (.building.json + .report.json + .viewer.html + .blueprint each). Helpers: `run_all.sh`, `validate_schemas.py`. Panel blueprint NBT parser (`parse_blueprint_nbt` + blueprint API) also landed in `tools/panel/server.py`.
- **Generator + web toolchain VERIFIED 2026-12-26:** fixed invalid `minecraft:concrete` → `minecraft:gray_concrete` (real Structurize reader silently maps unknown/invalid block IDs to AIR — confirmed in 1.21.1 bytecode); full pipeline regenerated (3 buildings PASS, NBT roundtrip PASS, 0 schema failures). Panel blueprint viewer upgraded: blueprint dropdown (new `/api/blueprints`), generator material colors + roof flags (new `/api/materials`, single source = `atlc_generator.MATERIALS`), layer slider + roof toggle + wireframe + opacity, InstancedMesh; every endpoint smoke-tested (testhut + 3 generated houses parse via `/api/blueprint`). Standalone per-building viewer HTMLs statically validated (DATA JSON, three.js CDN reachable).
- **Generator v2 DONE 2026-12-26 (user: "walls are a bit thick… see if it can make angled walls and roofs"):** `shell_thickness` (default 1 block) decoupled from thermal assemblies → villa's 3-block walls gone (measured: all wall runs = 1); merged gable-roof heightfield with wall-material gable-end fill (0 AIR cells measured); slope skins = physical stair blocks as blockstate strings (`name[facing,half=bottom]`, NBT `Properties` compounds — panel parser roundtrip **PASS ×5**); **steampunk era** (cut/exposed/oxidized copper + steel beams) + new samples townhouse_medieval (mixed heights) & atelier_steampunk → **5 buildings, 0 schema failures**; `render_check.py` vision tool (PNG renders + thickness/roof/gable/stair measurements, 0 magenta px); wedge rendering in standalone + panel viewers (rotated InstancedMesh per facing). DO note: DO shingles are full cubes — angled geometry comes from vanilla stair analogs now; the atlc:→physical mapping (DO/Macaw's) is still the P0 blocker for design purity.
- **Domum Ornamentum researched 2026-12-26 (user: "fancy roof blocks with some table"):** already wired in dev (`compileOnly` + `localRuntime` 1.0.223-snapshot; GitHub latest v1.21.1-1.0.231), GPL-3.0 (ldtteam — same team as MineColonies/Structurize). "The table" = **Architect's Cutter**: main + ≤2 support materials → framed blocks, shingles (roofs!), pillars, doors, lights (16M+ combos); MineColonies crafters learn DO recipes (Sawmill→wood, Stonemason→stone); compat tags let other mods' blocks join. **Top candidate = physical stand-ins for our `atlc:` roof/wall design materials.** See 10_MOD_CANDIDATES §A + 02_MOD_LIST open decision.
- **NEXT P0 (first thing in a new chat):** wire the generator into the runtime chain — load generated `.blueprint`s through Spike A (`StructurePacks.getBlueprint`) → in-world builder test. **Known blocker (2026-12-26):** design-layer `atlc:*` materials are unregistered → the real reader maps them to AIR; a design→physical block mapping in the flatten step is required first (DO shingles top candidate; DEC-032 shipped stair-skin analogs for roof slopes, but roof *masses* + walls still use `atlc:` design tokens). Then: (a) in-world placement test — builder AI placing the hut (needs colony-creation recon).
- Open decisions/brainstorm reviews: see 05_TASK_TRACKER.md NEXT UP (doc 14 Mothership/lived-in-world captured; 10/11/12 awaiting user review)

## File map
- 01_GDD.md — Core vision & pillars (the design doc, cleaned)
- 02_MOD_LIST.md — Every mod: role, dependency, compatibility status
- 03_PROGRESSION.md — 9 Eras x 7 Sub-Levels capability curve
- 04_DECISION_LOG.md — Locked decisions + rejected ideas (so we never relitigate)
- 05_TASK_TRACKER.md — Open tasks, blocked tasks, NEXT UP
- 06_ADDON_SPECS/ — One spec file per custom addon system (A-F)
- 07_RISK_REGISTER.md — Feasibility risks & mitigations
- 08_LICENSES.md — Full license audit (Sable PolyForm Shield, ARR mods, GPL mods)
- 09_DEV_WORKFLOW.md — Repo layout, sandbox env quirks, build cmds, GitHub setup
- 10_MOD_CANDIDATES.md — Researched candidate mods (MC ecosystem, seasons, energy, food) — verify before promoting
- 11_MINECOLONIES_EXTENSION_IDEAS.md — Brainstorm: what we add to MineColonies (life stages, needs, policy, commuting, bg sim)
- 12_PROCEDURAL_CITY_IDEAS.md — Brainstorm: procedural buildings, quality effects, era upgrades/teardown, degradation & collapse, Aviate angle, moddability audit list
- 13_P0_SPIKE_RESULTS.md — Spike results 2026-12-25: runtime blueprints PASSED (public-API routes traced + **runtime-proven on dev server: ROUND-TRIP: PASS**) · ghost-citizen benchmark PASSED (10k = 0.22 ms/tick) · jar-pack layout convention confirmed
- 14_LIVED_IN_WORLD_VISION.md — Brainstorm 2026-12-25: "civilization runs itself" pillars (visible labor — workers at machines, factories you built; used infrastructure — planes/trains actually flying/running; legible supply chains) + Mothership interplanetary endgame (north-star; no spec until 2 eras out)

## Rules of the bible
- Any new decision goes into 04_DECISION_LOG.md same day.
- Any discovered incompatibility goes into 02_MOD_LIST.md status column + 07_RISK_REGISTER.md.
- Work in small increments: one era spec, one addon spec, one task per session.

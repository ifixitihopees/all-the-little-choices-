# ATLC building generators — system guide & extension manual

Two complementary generators, one shared codec and vision toolchain:

| Tool | What it makes | Status |
|---|---|---|
| `atlc_generator.py` | Spec C parametric buildings (era + room-program config → validated building JSON → NBT blueprint → 3D viewer) | v2/v3, 5 samples, 0 schema failures |
| `atlc_growth_house.py` | **Data-driven MineColonies building FAMILY** — one cottage physically growing across 5 tiers, deployable to the dev server | v1, 7 tests, deployed |
| `mc_blueprint.py` | Blueprint NBT writer/reader (palette + block index + Properties), codec roundtrip-tested | shared by both |
| `render_check.py` | Isometric/top PNG renders + geometry censuses (wall runs, gable air, stair facings); **color coverage is a test** — unmapped block = failure | shared |
| `validate_schemas.py` | Spec C JSON schema validation (rules 1–15) | shared |
| `run_all.sh` | One command: generate → flatten → roundtrip → validate → growth-family suite | **run this before committing** |

## The growth-house system (DEC-033)

**The problem it solves:** MineColonies treats a building as one static schematic.
ATLC wants buildings that *live* — a cottage that gains a porch, then a workshop
wing, then a second story, then a tower, as the colony and era advance, with every
historic version still buildable and salvageable.

**The contract — growth discipline:** every tier is generated **on the previous
tier's exact voxel set**. Allowed operations are only:

- `ADD` — new coordinates that were air
- `REPLACE` — an existing non-anchor voxel changes material (e.g. wood → stone damp-course)
- `KEEP` — everything else stays byte-identical

A ladder test (`test_growth_ladder`) proves 0 orphans and a fixed anchor across
all 4 upgrades. Consequence: **a family is grow-safe by construction** — you can
never accidentally delete a wall by editing a later tier, and downgrade/salvage
(DEC-023) stays coherent because each tier is a superset of the one below.

**Zero engine code for upgrades.** MineColonies' `WorkOrderBuilding` resolves a
building's blueprint by substituting the **final character** of the requested
name (`atlc_growth_house` + level `3` → `atlc_growth_house3.blueprint`). The
formula is re-verified in a test against source semantics, so tier upgrades work
through the stock builder with no mixins/reflection (DEC-013).

**File layout** (deployed by the script, loader-proven shape):

```
runs/server/blueprints/atlc_gen/
├── pack.json                                  # pack key 'atlc_gen'
└── structures/
    ├── atlc_growth_house.blueprint.json       # structures entry: footprints per
    │                                          #   tier, weight, terrain_offset
    ├── atlc_growth_house1.blueprint           # T1 croft
    ├── atlc_growth_house2.blueprint           # T2 hearth & porch
    ├── atlc_growth_house3.blueprint           # T3 workshop wing
    ├── atlc_growth_house4.blueprint           # T4 two-story hall
    └── atlc_growth_house5.blueprint           # T5 manor (tower, balcony, chimney)
```

**Block states are never invented.** `validate_states()` harvests every property
set actually present in the shipped `medievaloak` jar blueprints at runtime and
asserts our combos against them (33 states verified; novel combos must still be
valid `BlockState`s). If a future MC/Structurize update renames a property, the
suite fails here instead of in-world.

**Connection flags are baked all-false — the world owns them (DEC-034).**
Glass panes are `IronBarsBlock` in the 1.21.1/NeoForge 21.1.176 stack, so after
placement the server recomputes each pane's east/west/north/south connections
from its neighbours (`updateShape` → `isFaceSturdy && attachsTo`). Pre-baking
"correct" connection states would just duplicate engine logic and go stale the
moment a neighbour changes, so tiers ship panes with all connection flags
false (a valid state) and the in-world lab (`ATLCGrowthLab`) verifies block
*identity* per cell and accepts connection-flag drift as expected. Rule of
thumb for any new tier material with derived state (panes, fences, walls,
stairs-to-fence logic): **design data owns block identity; the world owns
runtime connection state.**

## How to extend

### 1. Add a tier to an existing family
Edit the family's `build_tierN(prev)` function in `atlc_growth_house.py`:
start from `prev` (the previous tier's voxel dict), apply ADD/REPLACE only,
register new block states via `mb.state(...)` (audited automatically). Run
`bash run_all.sh` — the ladder test fails loudly if you delete or orphan anything.
Then name the output file `<family><N+1>.blueprint` (the engine reads the last
character) and add it to the family's structures JSON footprints.

### 2. Add a new family (e.g. steampunk workshop, medieval townhouse line)
Copy `atlc_growth_house.py` as a template. The reusable pieces are already factored:
- `mc_blueprint.py` — write/read/roundtrip any blueprint
- `render_check.bp_to_vox` + `render_iso` — visual verification
- the state-audit + ladder + TE/anchor + level-substitution tests
- `deploy()` — copies tiers + structures JSON into the dev pack

A family needs: a namespace-prefixed anchor block id (`atlc_core:atlc_<family>_hut`,
an `AbstractBlockHut` subclass), tier builders, and a `FAMILY`/`ANCHOR` constant
swap. The Java side is one `BuildingEntry` registration + one block class —
same pattern as `atlc_prototype_hut` (P0 done, see master index).

### 3. Add rooms / features (cranes, apartments, communal living)
Two proven patterns, pick per feature:
- **Voxel ops** (structural growth): tower, wing, extra floor — the growth-house
  way. Best for shape changes the builder must place block-by-block.
- **Schematic inserts** (furniture, machinery, decoration): a small sub-blueprint
  stamped at an anchor coordinate. Best for repeatable kit pieces (a loom kit, a
  crane housing) without rewriting the shell code. Roof cranes (user request)
  fit the insert pattern: stamp a crane kit + a few ADD voxels for the mast.

### 4. Renderer coverage
Every block a blueprint can contain needs a color in `render_check.BASE` (or a
stair analog in `STAIR_COLORS`). The growth suite **asserts full coverage**, so a
new material fails the build with its name listed — no magenta surprises.

## Tests (all in `run_all.sh`, currently 0 failures)

1. 5 Spec C configs: generate → NBT roundtrip → schema validation
2. Growth family: state audit · 5 tiers generated · codec roundtrip ·
   growth ladder (0 orphans, fixed anchor) · TE/anchor/pack sanity ·
   WorkOrderBuilding level substitution · render coverage + 5 iso PNGs

## Roadmap (from user directives, not yet built)

- **Era families**: each era ≥5 tiers (user 2026-12-26). Croft = medieval era 1.
  Next candidates: steampunk workshop line, renaissance townhouse line.
- **Roof cranes / moving parts** (user): insert-kit pattern above; Create
  contraption compat is a later layer (Spec H adjacency).
- **Apartment / communal living** (user): T4+ shared-wall massing + per-room
  sockets (DEC-026/027) — the growth ladder gives the shell; Spec C gives the rooms.
- **Design→physical mapping** (`atlc:*` tokens → DO/Macaw's blocks): the remaining
  P0 blocker for design purity (master index NEXT P0).

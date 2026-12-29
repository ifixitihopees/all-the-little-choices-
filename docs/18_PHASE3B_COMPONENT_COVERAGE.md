# 18 — Phase 3B Layered-Component Coverage Map (kill criterion 8)

**Status: COMMITTED 2026-12-28.** Every one of the Domum Ornamentum Architect's
Cutter's 80 recipes is classified onto DEC-037 §2's layered-wall layers. Counts
below are runtime-verified from `ATLCArchitectsTableLab` (`ARCHITECTS TABLE STAGE
1-4: PASS (31/31)`, fresh world `runs/server/`) and independently reproduced by
scanning the shipped DO jar. This is the map the next milestone (physical
multi-layer wall/roof assembly) consumes: **the Table produces these components.**

## The map (80 recipes → 42 unique items, 0 unclassified)

| Layer (DEC-037 §2) | What it is in a wall/roof | DO outputs (unique items) | Recipes | Producible? |
|---|---|---|---|---|
| **OPENINGS** | doors, trapdoors, gates, fences — the holes | `fancy_door` ×2, `fancy_trapdoors` ×2, `down_gated`, `up_gated`, `vanilla_doors_compat` ×4, `vanilla_trapdoors_compat` ×15, `vanilla_fence_compat`, `vanilla_fence_gate_compat` | **27** | YES — DO catalog |
| **WALL_INTERIOR_FINISH** | the inner face of a wall | `panel` ×15, `plain`, `horizontal_plain`, `blockpaperwall`, `blocktiledpaperwall` | **19** | YES — DO catalog |
| **FRAMING_STRUCTURE** | the wall skeleton | `post` ×6, `framed`, `side_framed`, `side_framed_horizontal`, `dynamic_timberframe`, `blockpillar`, `blockypillar`, `squarepillar`, `double_crossed`, `one_crossed_lr`, `one_crossed_rl` | **16** | YES — DO catalog |
| **LIGHTING** | lantern-style fixtures | `center_light`, `crossed_light`, `fancy_light`, `four_light`, `framed_light`, `horizontal_light`, `vertical_light` | **7** | YES — DO catalog |
| **MASONRY_STOCK** | colored brick stock | `light_brick`, `dark_brick`, `light_brick_stair`, `dark_brick_stair` | **4** | YES — DO catalog |
| **SHINGLES_ROOF** | roof cover | `shingle`, `shingle_flat`, `shingle_flat_lower`, `shingle_slab` | **4** | YES — DO catalog |
| **VANILLA_SHAPE_STOCK** | plain stair/slab/wall shapes via the cutter | `vanilla_stairs_compat`, `vanilla_slab_compat`, `vanilla_wall_compat` | **3** | YES — DO catalog |
| **INSULATION** | the thermal layer between framing | — | **0** | **GAP** — DO supplies none; data-only plan below |

Recipe counts per layer sum to 80; unique items per layer sum to 42 (panel/post/
fancy_door variants share items via block-state components). **Unclassified: 0**
(kill 8d tripwire — if DO ever ships a cutter output whose name matches no layer
keyword, the lab fails loudly instead of silently dropping it).

## Classification rules (order matters — this is the drift tripwire)

Classified on the output item's registry **path**
(`BuiltInRegistries.ITEM.getKey(...).getPath()`), first match wins:

1. `path.endsWith("_light")` → **LIGHTING**
2. `contains("shingle")` → **SHINGLES_ROOF**
3. `contains("frame")` / `"post"` / `"pillar"` / `"crossed"` → **FRAMING_STRUCTURE**
4. `contains("panel")` / `"paper"` / `"plain"` → **WALL_INTERIOR_FINISH**
5. `contains("door")` / `"gate"` / `"fence"` → **OPENINGS**
6. `contains("brick")` → **MASONRY_STOCK**
7. `contains("stairs")` / `"slab"` / `"wall"` → **VANILLA_SHAPE_STOCK**
8. `contains("insul")` → **INSULATION**
9. anything else → **null = unclassified = lab failure**

**The `_light` discovery (2026-12-28):** the first draft used
`contains("light")` for LIGHTING — which also matches `light_brick` and
`light_brick_stair`. Those are *colored bricks* (DO lang file: `"Light %s Brick"`,
i.e. light-gray/light-blue brick stock), not lighting fixtures. `endsWith("_light")`
reproduces the locked counts exactly (LIGHTING=7, MASONRY_STOCK=4). Rule: if DO
adds new lighting or brick items, this classifier + the docs get updated — the
kill-8d tripwire forces the conversation instead of letting drift hide.

## The INSULATION gap + data-only plan

DO's cutter catalog has **zero** insulation outputs (kill 8c confirms the gap on
purpose — an honest hole, not a silent one). The plan, per D4's per-piece rule
("custom shaped-stock recipes are data-only and appear only where DO falls short"):

- **Ship a custom architect's-cutter recipe as data**, same format DO's own
  recipes use: JSON with `"type": "domum_ornamentum:architects_cutter"` and a
  `"block"` output field (reference: DO jar recipes live at
  `data/domum_ornamentum/recipe/*.json`; jar at
  `~/.gradle/caches/.../domum-ornamentum-1.0.223-snapshot-main.jar`). Our mod can
  ship its own `data/atlc_core/recipe/*.json` — the recipe manager loads recipe
  JSONs from every datapack namespace, and our work logic already reads recipes
  as data (Stage 1), so the Table picks it up with **zero engine code**.
- **Era-gate it to era 2**, mirroring the catalog entry that already exists:
  `atlc:insulation_board` in `data/atlc_core/quality/materials.json`
  (conductivity_k 0.04, `physical_block: minecraft:white_wool`, era_min 2,
  durability 60). The era gate lives on OUR side — the Table's recipe selection /
  `ATLCCatalogs` era check — because DO's recipe format knows nothing about eras.
- **Physical stand-in candidate:** `minecraft:white_wool` (what the catalog
  already maps to) or a wool/carpet variant per the next milestone's assembly
  spec. Materials catalog stays the single source of truth for k/durability.
- **Not built yet** — this is the committed plan (kill 8c accepts a documented
  gap; building the recipe is a small data-only follow-up, ideally bundled with
  the physical wall-assembly milestone that consumes it).

## Where this feeds next

The next milestone (physical multi-layer wall/roof assembly, DEC-037 §2 options
a/b/c) consumes exactly these layers: FRAMING_STRUCTURE skeleton + INSULATION
core + WALL_INTERIOR_FINISH inside + SHINGLES_ROOF on top + OPENINGS cut in.
3B made the components producible at a visible production point with batch
quality riding the stack (DEC-043: apprentice 34.0 vs master 70.0, Δ36.0 —
the prediction held exactly).

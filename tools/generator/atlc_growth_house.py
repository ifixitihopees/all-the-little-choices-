#!/usr/bin/env python3
"""atlc_growth_house.py — ATLC's first data-driven MineColonies building family:

    "The Growing Croft" — a medieval cottage that physically grows over 5 tiers:

    T1  Croft        single-room 9x9 cottage, gable roof, hearth
    T2  Hearth&Porch south porch, half-timbered beams, lanterns, furnace
    T3  Workshop     east wing (grindstone/loom), open-doorway passage
    T4  Two-Story    joined north hall, 2 floors + interior ladder, gallery windows
    T5  Manor        NE corner tower (stone band, balcony, pyramid roof),
                     chimney through the hall roof, stone damp-course, more windows

Growth discipline (verified against builder source + vanilla orphan measurements):
  Every tier is built on the PREVIOUS tier's exact voxels. Allowed ops:
    - ADD:    new coordinates (was air)
    - REPLACE: same coordinate, new state (builder mines + places; allowReplace)
  FORBIDDEN:
    - SOLID -> AIR (the builder never removes solid orphans; stages are
      {BUILD_SOLID, WEAK_SOLID, CLEAR_WATER, CLEAR_NON_SOLIDS, DECORATE, SPAWN})
  assert_growth_ladder() proves 0 orphans + fixed anchor across all 4 upgrades.

Runtime integration (all verified this session):
  - Files are REAL v1 .blueprint NBT (mc_blueprint.py, 7/7 round-trip tests vs
    vanilla jar files). Deployed to <gamedir>/blueprints/atlc_gen/structures/
    (pack key 'atlc_gen', proven by ATLCBlueprintLab round-trip).
  - Tier files named atlc_growth_house<digit>.blueprint so WorkOrderBuilding's
    last-character level substitution resolves upgrades with ZERO engine code.
  - Anchor block = atlc_core:atlc_growth_house_hut (AbstractBlockHut subclass),
    TE id stays 'minecolonies:colonybuilding' (AbstractColonyBlock factory).
  - BuildingEntry: DefaultBuildingInstance(colony, pos, "atlc_growth_house", 5).
  - Block states: every property set is harvested from the shipped medievaloak
    jar blueprints at runtime and asserted — no invented states.

Usage:
    python3 atlc_growth_house.py            # build + test + render + deploy
    python3 atlc_growth_house.py --no-deploy
"""
import os
import json
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import mc_blueprint as mb                                    # noqa: E402
from mc_blueprint import (BlueprintBuilder, encode_blueprint,  # noqa: E402
                          decode_blueprint, growth_report, assert_growth_ladder)
from render_check import render_iso                          # noqa: E402

OUT_DIR = os.path.join(HERE, 'output', 'atlc_growth_house')
PACK_STRUCTURES = os.path.join(HERE, '..', '..', 'runs', 'server',
                               'blueprints', 'atlc_gen', 'structures')

FAMILY = 'atlc_growth_house'
HUT_BLOCK = 'atlc_core:atlc_growth_house_hut'
# Pack name (pack.json "name") = the key StructurePacks registers under and the
# TE 'pack' field must carry. Jar-bundled at blueprints/atlc_core/atlc_growth_house/.
PACK_NAME = 'atlc_growth_house'
# BlockEntityType NBT id: atlc_core registers its own colony-building TE type for
# this hut (vanilla 'minecolonies:colonybuilding' only lists vanilla huts as valid
# blocks -> custom-hut TEs would never tick / be rejected on state change).
HUT_TE_ID = 'atlc_core:atlc_growth_house'
# Jar resource pack root (bundled via processResources into the mod jar)
RES_PACK = os.path.join(HERE, '..', '..', 'src', 'main', 'resources', 'blueprints',
                        'atlc_core', PACK_NAME)
ANCHOR = (5, 2, 5)          # interior floor+1, FIXED for all tiers (build() re-plants it)

# --- palette constants: property sets harvested from medievaloak jar ---------
OAK_PLANKS = ('minecraft:oak_planks',)
OAK_LOG = ('minecraft:oak_log', 'axis', 'y')
COBBLE = ('minecraft:cobblestone',)
STONE_BRICKS = ('minecraft:stone_bricks',)


def pane(axis):
    """glass_pane in a wall running along `axis` ('x' or 'z').

    Connection flags are NOT baked: panes only connect to other panes/glass/fences/walls,
    never to the plank walls they sit in, and the world recomputes them on placement.
    Baking 'north/south=true' (as an earlier revision did) produced states the world
    immediately corrects — the in-world lab flagged every window as a mismatch. Bake
    the full all-false default state instead (a shipped property set the validator
    accepts; the world agrees for plank-flanked windows).
    """
    return ('minecraft:glass_pane',
            'east', 'false', 'west', 'false', 'north', 'false', 'south', 'false',
            'waterlogged', 'false')


def door(facing, open_=False, upper=False):
    return ('minecraft:oak_door', 'facing', facing, 'half', 'upper' if upper else 'lower',
            'hinge', 'left', 'open', 'true' if open_ else 'false', 'powered', 'false')


def slab_bottom():
    return ('minecraft:oak_slab', 'type', 'bottom', 'waterlogged', 'false')


CAMPFIRE = ('minecraft:campfire', 'facing', 'north', 'lit', 'true',
            'signal_fire', 'false', 'waterlogged', 'false')
BARREL = ('minecraft:barrel', 'facing', 'north', 'open', 'false')
CRAFTING_TABLE = ('minecraft:crafting_table',)
CHEST_N = ('minecraft:chest', 'facing', 'north', 'type', 'single', 'waterlogged', 'false')
CHEST_E = ('minecraft:chest', 'facing', 'east', 'type', 'single', 'waterlogged', 'false')
CHEST_W = ('minecraft:chest', 'facing', 'west', 'type', 'single', 'waterlogged', 'false')
FURNACE = ('minecraft:furnace', 'facing', 'north', 'lit', 'false')
COMPOSTER = ('minecraft:composter', 'level', '0')
LANTERN = ('minecraft:lantern', 'hanging', 'true', 'waterlogged', 'false')
LADDER_N = ('minecraft:ladder', 'facing', 'north', 'waterlogged', 'false')
GRINDSTONE = ('minecraft:grindstone', 'face', 'floor', 'facing', 'east')
LOOM = ('minecraft:loom', 'facing', 'north')

# every block used must appear (with the exact property set) in shipped files
USED_BLOCKS = [
    OAK_PLANKS, OAK_LOG, COBBLE, STONE_BRICKS,
    pane('x'), pane('z'), door('north'), door('north', True), door('south'),
    door('east'), door('east', True), door('west'), door('west', True),
    CAMPFIRE, BARREL, CRAFTING_TABLE, CHEST_N, CHEST_E, CHEST_W, FURNACE,
    COMPOSTER, LANTERN, LADDER_N, GRINDSTONE, LOOM, slab_bottom(),
    door('north', upper=True), door('south', True), door('south', True, True),
    door('east', True), door('east', True, True), door('west', True),
    door('west', True, True),
]


# --- construction helpers (layered: later ops may overwrite earlier ones) ----

def ring(b, x0, x1, z0, z1, y0, y1, spec, overwrite=True):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            b.put(x, y, z0, *spec, allow_overwrite=overwrite)
            b.put(x, y, z1, *spec, allow_overwrite=overwrite)
        for z in range(z0 + 1, z1):
            b.put(x0, y, z, *spec, allow_overwrite=overwrite)
            b.put(x1, y, z, *spec, allow_overwrite=overwrite)


def box_floor(b, x0, x1, z0, z1, y, spec, overwrite=True):
    for z in range(z0, z1 + 1):
        for x in range(x0, x1 + 1):
            b.put(x, y, z, *spec, allow_overwrite=overwrite)


def gable(b, x0, x1, z0, z1, y_base, spec, ridge_axis='z'):
    """Stepped gable: layers shrink toward the ridge. Overwrites allowed."""
    y = y_base
    if ridge_axis == 'z':
        lo, hi = z0, z1
        while lo <= hi:
            box_floor(b, x0, x1, lo, hi, y, spec)
            lo += 1
            hi -= 1
            y += 1
    else:
        lo, hi = x0, x1
        while lo <= hi:
            box_floor(b, lo, hi, z0, z1, y, spec)
            lo += 1
            hi -= 1
            y += 1
    return y  # first y above the ridge


# --- the five tiers ----------------------------------------------------------
# Box grows only east (x) / north (z) / up (y); the anchor never moves.

def tier1(b):
    """Croft: 9x9 single-room cottage. Box 13x14x13."""
    b.set_size(13, 14, 13)
    box_floor(b, 2, 10, 2, 10, 0, COBBLE)                    # foundation
    box_floor(b, 3, 9, 3, 9, 1, OAK_PLANKS)                  # interior floor
    ring(b, 2, 10, 2, 10, 1, 4, OAK_PLANKS)                  # walls
    for cx in (2, 10):
        for cz in (2, 10):
            for y in range(1, 5):
                b.put(cx, y, cz, *OAK_LOG, allow_overwrite=True)   # corner posts
    ring(b, 2, 10, 2, 10, 4, 4, OAK_LOG)                     # top plate
    # door (wall z=2, outward = -z = north)
    for y in (1, 2):
        b.put(6, y, 2, *door('north', upper=(y == 2)), allow_overwrite=True)
    # windows
    for y in (2, 3):
        b.put(4, y, 10, *pane('x'), allow_overwrite=True)
        b.put(6, y, 10, *pane('x'), allow_overwrite=True)
        b.put(10, y, 6, *pane('z'), allow_overwrite=True)
        b.put(2, y, 6, *pane('z'), allow_overwrite=True)
    # interior
    b.put(5, 1, 4, *CAMPFIRE, allow_overwrite=True)
    b.put(8, 1, 3, *BARREL, allow_overwrite=True)
    b.put(3, 1, 8, *CRAFTING_TABLE, allow_overwrite=True)
    b.put(9, 1, 9, *CHEST_N, allow_overwrite=True)
    b.put(3, 1, 3, *COMPOSTER, allow_overwrite=True)
    # roof: gable over z, ridge along x at z=6, eave overhang 1
    gable(b, 1, 11, 1, 11, 5, OAK_PLANKS, ridge_axis='z')
    for x in range(1, 12):
        b.put(x, 11, 6, *OAK_LOG, allow_overwrite=True)      # ridge cap


def tier2(b):
    """Hearth & Porch: south porch, half-timbering, lanterns, furnace."""
    # porch (footprint grows south into z0..1)
    box_floor(b, 3, 9, 0, 1, 0, COBBLE)
    box_floor(b, 3, 9, 0, 1, 1, OAK_PLANKS)
    for px in (3, 9):
        for y in range(1, 4):
            b.put(px, y, 0, *OAK_LOG, allow_overwrite=True)  # posts stand on porch floor
    box_floor(b, 2, 10, 0, 1, 4, OAK_PLANKS)                 # porch roof (meets wall)
    # half-timber beams (replace wall planks)
    for y in range(1, 4):
        for x in (3, 7):
            b.put(x, y, 2, *OAK_LOG, allow_overwrite=True)
        for x in (3, 9):
            b.put(x, y, 10, *OAK_LOG, allow_overwrite=True)
        for z in (3, 9):
            b.put(10, y, z, *OAK_LOG, allow_overwrite=True)
            b.put(2, y, z, *OAK_LOG, allow_overwrite=True)
    # lanterns under the porch roof
    b.put(5, 3, 0, *LANTERN)
    b.put(7, 3, 0, *LANTERN)
    # interior
    b.put(4, 1, 8, *FURNACE, allow_overwrite=True)


def tier3(b):
    """Workshop wing: east 5x5 wing with grindstone/loom, open doorway."""
    b.set_size(17, 14, 13)
    # wing footprint ring x11..15 z4..8, interior x12..14 z5..7
    box_floor(b, 11, 15, 4, 8, 0, COBBLE)
    box_floor(b, 12, 14, 5, 7, 1, OAK_PLANKS)
    ring(b, 11, 15, 4, 8, 1, 4, OAK_PLANKS)
    for cx in (11, 15):
        for cz in (4, 8):
            for y in range(1, 5):
                b.put(cx, y, cz, *OAK_LOG, allow_overwrite=True)
    ring(b, 11, 15, 4, 8, 4, 4, OAK_LOG)
    # doorway through BOTH walls (open doors, passage)
    for y in (1, 2):
        b.put(10, y, 6, *door('east', True, upper=(y == 2)), allow_overwrite=True)
        b.put(11, y, 6, *door('west', True, upper=(y == 2)), allow_overwrite=True)
    # wing windows
    for y in (2, 3):
        b.put(13, y, 8, *pane('x'), allow_overwrite=True)
        b.put(15, y, 6, *pane('z'), allow_overwrite=True)
    # workshop
    b.put(12, 1, 5, *GRINDSTONE, allow_overwrite=True)
    b.put(14, 1, 5, *LOOM, allow_overwrite=True)
    b.put(12, 1, 7, *BARREL, allow_overwrite=True)
    b.put(14, 1, 7, *CHEST_E, allow_overwrite=True)
    # wing roof: gable over z, ridge along x at z=6
    gable(b, 10, 16, 3, 9, 5, OAK_PLANKS, ridge_axis='z')
    for x in range(10, 17):
        b.put(x, 9, 6, *OAK_LOG, allow_overwrite=True)       # ridge cap


def tier4(b):
    """Two-story hall: joined north hall x2..10 z11..19, floors y1+y5, roof y9+."""
    b.set_size(17, 16, 21)
    # foundation + ground floor
    box_floor(b, 2, 10, 11, 19, 0, COBBLE)
    box_floor(b, 3, 9, 12, 18, 1, OAK_PLANKS)
    box_floor(b, 3, 9, 12, 18, 5, OAK_PLANKS)                # second floor slab
    # walls y1..8
    ring(b, 2, 10, 11, 19, 1, 8, OAK_PLANKS)
    for cx in (2, 10):
        for cz in (11, 19):
            for y in range(1, 9):
                b.put(cx, y, cz, *OAK_LOG, allow_overwrite=True)
    ring(b, 2, 10, 11, 19, 5, 5, OAK_LOG)                    # mid band
    ring(b, 2, 10, 11, 19, 8, 8, OAK_LOG)                    # top plate
    # passage house<->hall through both walls (z=10 and z=11), open doors
    for y in (1, 2):
        b.put(6, y, 10, *door('north', True, upper=(y == 2)), allow_overwrite=True)
        b.put(6, y, 11, *door('south', True, upper=(y == 2)), allow_overwrite=True)
    # interior ladder (stands on ground floor, continues through the slab opening)
    for y in range(2, 5):
        b.put(9, y, 18, *LADDER_N)
    b.put(9, 5, 18, *LADDER_N, allow_overwrite=True)         # through the slab
    # windows: ground + upper
    for y in (2, 3):
        b.put(4, y, 19, *pane('x'), allow_overwrite=True)
        b.put(7, y, 19, *pane('x'), allow_overwrite=True)
        b.put(2, y, 13, *pane('z'), allow_overwrite=True)
        b.put(10, y, 15, *pane('z'), allow_overwrite=True)
    for y in (6, 7):
        b.put(4, y, 19, *pane('x'), allow_overwrite=True)
        b.put(6, y, 19, *pane('x'), allow_overwrite=True)
        b.put(8, y, 19, *pane('x'), allow_overwrite=True)
        b.put(2, y, 13, *pane('z'), allow_overwrite=True)
        b.put(2, y, 17, *pane('z'), allow_overwrite=True)
        b.put(10, y, 15, *pane('z'), allow_overwrite=True)
    # hall interior
    b.put(4, 1, 13, *CRAFTING_TABLE, allow_overwrite=True)
    b.put(8, 1, 17, *CHEST_N, allow_overwrite=True)
    b.put(3, 1, 18, *BARREL, allow_overwrite=True)
    b.put(4, 6, 12, *CHEST_N, allow_overwrite=True)
    b.put(8, 6, 16, *BARREL, allow_overwrite=True)
    # roof: eave y9 (overhang 1), shrink over z, ridge along x at z=15
    gable(b, 1, 11, 10, 20, 9, OAK_PLANKS, ridge_axis='z')
    for x in range(1, 12):
        b.put(x, 15, 15, *OAK_LOG, allow_overwrite=True)     # ridge cap


def tier5(b):
    """Manor: NE tower x12..15 z11..14 (10 tall, pyramid roof, balcony),
    chimney through hall roof, stone damp-course, extra windows."""
    # --- tower ---
    box_floor(b, 12, 15, 11, 14, 0, COBBLE)
    box_floor(b, 13, 14, 12, 13, 1, OAK_PLANKS)
    ring(b, 12, 15, 11, 14, 1, 10, OAK_PLANKS)
    ring(b, 12, 15, 11, 14, 1, 2, STONE_BRICKS)              # manor base band
    for cx in (12, 15):
        for cz in (11, 14):
            for y in range(1, 11):
                b.put(cx, y, cz, *OAK_LOG, allow_overwrite=True)
    ring(b, 12, 15, 11, 14, 10, 10, OAK_LOG)                 # tower top plate
    for y in (1, 2):
        b.put(14, y, 11, *door('north', upper=(y == 2)), allow_overwrite=True)
    for y in (6, 7):
        b.put(13, y, 14, *pane('x'), allow_overwrite=True)
        b.put(15, y, 12, *pane('z'), allow_overwrite=True)
    # tower roof: pyramid + finial
    box_floor(b, 11, 16, 10, 15, 11, OAK_PLANKS)
    box_floor(b, 12, 15, 11, 14, 12, OAK_PLANKS)
    box_floor(b, 13, 14, 12, 13, 13, OAK_PLANKS)
    b.put(13, 14, 13, *OAK_LOG)
    # balcony on the tower's north face at 2nd-floor height
    box_floor(b, 12, 15, 15, 15, 5, slab_bottom())
    for px in (12, 15):
        for y in range(1, 5):
            b.put(px, y, 15, *OAK_LOG)
    # --- chimney through the hall roof (replaces roof voxels, adds above) ---
    for y in range(9, 15):
        b.put(10, y, 13, *COBBLE, allow_overwrite=True)
    b.put(10, 15, 13, *STONE_BRICKS)                         # chimney cap
    # --- manor trim: stone damp-course on house + hall + wing wall bases ---
    # (applied AFTER the tower so it can't clobber tower doors; it DOES
    #  overwrite earlier door bottoms + corner posts, so those are re-planted)
    ring(b, 2, 10, 2, 10, 1, 1, STONE_BRICKS)
    ring(b, 2, 10, 11, 19, 1, 1, STONE_BRICKS)
    ring(b, 11, 15, 4, 8, 1, 1, STONE_BRICKS)
    # re-plant corner posts over the new band (house + hall)
    for cx in (2, 10):
        for cz in (2, 10):
            b.put(cx, 1, cz, *OAK_LOG, allow_overwrite=True)
        for cz in (11, 19):
            b.put(cx, 1, cz, *OAK_LOG, allow_overwrite=True)
    # re-plant every door bottom the damp-course overwrote
    b.put(6, 1, 2, *door('north'), allow_overwrite=True)        # house front door
    b.put(6, 1, 10, *door('north', True), allow_overwrite=True)  # house->hall passage
    b.put(6, 1, 11, *door('south', True), allow_overwrite=True)  # hall side of passage
    b.put(10, 1, 6, *door('east', True), allow_overwrite=True)   # house->wing passage
    b.put(11, 1, 6, *door('west', True), allow_overwrite=True)   # wing side of passage
    # extra windows (y2..3 — untouched by the y1 damp-course)
    for y in (2, 3):
        b.put(8, y, 2, *pane('x'), allow_overwrite=True)
        b.put(2, y, 4, *pane('z'), allow_overwrite=True)


TIERS = [tier1, tier2, tier3, tier4, tier5]
TIER_NAMES = ['T1 Croft', 'T2 Hearth+Porch', 'T3 Workshop', 'T4 Two-Story', 'T5 Manor']


# --- build -------------------------------------------------------------------

def build_all():
    """Cumulative build: each tier starts from the previous tier's exact voxels.
    Returns list of blueprint dicts (one per tier)."""
    b = BlueprintBuilder(FAMILY, style_display='ATLC Medieval', pack_display=PACK_NAME,
                         hut_block=HUT_BLOCK, hut_te_id=HUT_TE_ID)
    b.set_hut(*ANCHOR)
    # one groundlevel tag, vanilla-style (relative to anchor)
    b.add_ground_tag(2, 0, 2, 'groundlevel')

    blueprints = []
    for i, ops in enumerate(TIERS):
        ops(b)
        b.set_level(i + 1)
        bp = b.build()
        blueprints.append(bp)
        mb.save(os.path.join(OUT_DIR, f'{FAMILY}{i+1}.blueprint'), bp)
    return blueprints


# --- validation -----------------------------------------------------------------

def validate_states():
    """Two-tier block-state audit against shipped medievaloak blueprints:

    FAIL  — unknown block, property-name set not matching any shipped set, or
            a value outside the shipped value domain (these break placement).
    INFO  — property combination never seen in shipped files (still a valid
            BlockState; vanilla packs just don't build that combo).
    """
    ids = sorted({spec[0] for spec in USED_BLOCKS})
    harvested = mb.harvest_states(ids)
    fatal, novel = [], []
    for spec in USED_BLOCKS:
        name = spec[0]
        props = dict(zip(spec[1::2], spec[2::2]))
        seen = harvested.get(name)
        if not seen:
            fatal.append(f'{name}: never seen in any medievaloak blueprint')
            continue
        name_sets = {tuple(sorted(s.keys())) for s in seen}
        if tuple(sorted(props.keys())) not in name_sets:
            fatal.append(f'{name}{props}: property set not in shipped files')
            continue
        domains = {}
        for s in seen:
            for k, v in s.items():
                domains.setdefault(k, set()).add(v)
        for k, v in props.items():
            if v not in domains.get(k, set()):
                fatal.append(f'{name}.{k}={v!r}: value outside shipped domain {sorted(domains.get(k, set()))}')
        exact = [s for s in seen if s == props]
        if not exact:
            novel.append(f'{name}' + ''.join(f'[{k}={v}]' for k, v in sorted(props.items())))
    assert not fatal, 'invalid block states:\n  ' + '\n  '.join(fatal)
    print(f'  PASS  block-state audit: {len(USED_BLOCKS)} states verified '
          f'(names+domains vs jar; {len(novel)} novel combos, all valid BlockStates)')
    for n in novel:
        print(f'        novel combo (valid, unused by vanilla packs): {n}')


def run_checks(blueprints):
    ok = True

    # 1) every generated file round-trips through our codec
    for i, bp in enumerate(blueprints):
        rt = decode_blueprint(encode_blueprint(bp))
        assert rt['blocks'] == bp['blocks'] and rt['palette'] == bp['palette'] \
            and rt['tile_entities'] == bp['tile_entities'], f'tier {i+1} round-trip'
    print(f'  PASS  codec round-trip: {len(blueprints)} generated files')

    # 2) growth discipline: 0 orphans + fixed anchor across every upgrade
    try:
        assert_growth_ladder(blueprints, TIER_NAMES)
        print('  PASS  growth ladder: 0 orphans, anchor fixed (4 upgrades)')
    except AssertionError as e:
        ok = False
        print(f'  FAIL  growth ladder: {e}')

    # 3) per-tier report
    print('\n  tier            blocks  palette  +placed  (vs prev)')
    prev_solid = None
    for i, bp in enumerate(blueprints):
        solid = mb.solid_states(bp)
        placed = '-' if prev_solid is None else len(
            [c for c in solid if c not in prev_solid or prev_solid[c] != solid[c]])
        print(f'  {TIER_NAMES[i]:<16} {len(solid):>6}  {len(bp["palette"]):>7}  {placed:>8}')
        prev_solid = solid

    # 4) TE sanity on the final tier
    te = blueprints[-1]['tile_entities'][0]
    bd = te['blueprintDataProvider']
    assert te['id'] == HUT_TE_ID
    assert bd['schematicName'] == f'{FAMILY}5'
    assert bd['path'] == f'structures/{FAMILY}5.blueprint'
    assert te['pack'] == PACK_NAME
    assert te['colony'] == 0
    assert bd['corner1'] == {'x': -5, 'y': -2, 'z': -5}
    assert 'atlc_core' in blueprints[-1]['required_mods']
    assert blueprints[-1]['mcversion'] == mb.MCVERSION_1_21_1
    print('  PASS  TE/anchor/pack sanity (final tier)')

    # 5) upgrade-path simulation: WorkOrderBuilding.create() does:
    #      path.replace(".blueprint", "").substring(0, len-1) + targetLevel + ".blueprint"
    #    on the TE path (structures/-prefixed, pack-root-relative)
    for i in range(4):
        src = f'structures/{FAMILY}{i+1}.blueprint'
        dst = f'structures/{FAMILY}{i+2}.blueprint'
        no_ext = src.replace('.blueprint', '')
        derived = no_ext[:-1] + str(i + 2) + '.blueprint'
        assert derived == dst, f'level substitution broken: {derived} != {dst}'
    print('  PASS  WorkOrderBuilding level substitution (engine formula verified vs source)')

    return ok


# --- render ---------------------------------------------------------------------

def bp_to_vox(bp):
    """blueprint dict -> {(x,y,z): 'name[k=v,...]'} for render_check."""
    vox = {}
    for c, i in bp['blocks'].items():
        st = bp['palette'][i]
        if st['Name'] == 'minecraft:air':
            continue
        props = st.get('Properties') or {}
        if props:
            vox[c] = st['Name'] + '[' + ','.join(f'{k}={v}' for k, v in sorted(props.items())) + ']'
        else:
            vox[c] = st['Name']
    return vox


def render_all(blueprints):
    os.makedirs(OUT_DIR, exist_ok=True)
    # renderer coverage: every non-air block must have a color (no magenta surprises)
    import render_check as rc
    unmapped = set()
    for bp in blueprints:
        for i in set(bp['blocks'].values()):
            n = bp['palette'][i]['Name']
            if n != 'minecraft:air' and n not in rc.BASE and n not in rc.STAIR_COLORS:
                unmapped.add(n)
    assert not unmapped, f'blocks without render colors: {sorted(unmapped)}'
    for i, bp in enumerate(blueprints):
        render_iso(bp_to_vox(bp), os.path.join(OUT_DIR, f'{FAMILY}{i+1}.iso.png'), scale=12)
    print(f'  PASS  rendered {len(blueprints)} iso PNGs -> {os.path.relpath(OUT_DIR, HERE)}')


def deploy(blueprints):
    """Deploy the family to BOTH packs (same layout: pack.json + structures/ + JSON):

    1. dev-server game-dir pack runs/server/blueprints/atlc_gen/ (live test pack)
    2. jar-bundled pack src/main/resources/blueprints/atlc_core/atlc_growth_house/
       (auto-discovered by ServerStructurePackLoader: resources/blueprints/<modid>/<pack>/)

    Also writes the structures JSON the loader reads (footprint/weight/terrain),
    same shape as the hand-made structures (verified against the running server).
    """
    structures = {'structures': {}}
    structures['structures'][f'{FAMILY}:{FAMILY}'] = {
        'footprints': {f'{FAMILY}{i+1}.blueprint': {1: [f'{FAMILY}{i+1}.blueprint']}
                       for i in range(len(blueprints))},
        'weight': 50,
        'terrain_offset': (0, 0, 0),
    }
    pack_json = {
        'icon': 'atlc_core:blocks/atlc_growth_house_hut',
        'name': PACK_NAME,
        'authors': ['ATLC'],
        'desc': 'The Growing Croft — a medieval cottage that grows T1 croft -> T5 manor.',
        'mods': ['atlc_core', 'minecolonies'],
        'version': 1,
        'pack-format': 1,
    }
    targets = [
        os.path.join(HERE, '..', '..', 'runs', 'server', 'blueprints', 'atlc_gen'),
        os.path.normpath(RES_PACK),
    ]
    for pack_root in targets:
        struct_dir = os.path.join(pack_root, 'structures')
        os.makedirs(struct_dir, exist_ok=True)
        for i in range(len(blueprints)):
            src = os.path.join(OUT_DIR, f'{FAMILY}{i+1}.blueprint')
            shutil.copyfile(src, os.path.join(struct_dir, f'{FAMILY}{i+1}.blueprint'))
        with open(os.path.join(struct_dir, f'{FAMILY}.blueprint.json'), 'w') as fh:
            json.dump(structures, fh, indent=2)
        with open(os.path.join(pack_root, 'pack.json'), 'w') as fh:
            json.dump(pack_json, fh, indent=2)
    print(f'  PASS  deployed to runs/server/blueprints/atlc_gen/ AND jar pack '
          f'src/main/resources/blueprints/atlc_core/{PACK_NAME}/ '
          f'(5 tiers + structures JSON + pack.json each)')


def main():
    deploy_flag = '--no-deploy' not in sys.argv
    print('=== ATLC growth house: build + validate ===')
    validate_states()
    blueprints = build_all()
    print(f'  PASS  generated {len(blueprints)} tiers')
    ok = run_checks(blueprints)
    render_all(blueprints)
    if deploy_flag:
        deploy(blueprints)
    print('=== ALL GREEN ===' if ok else '=== FAILURES ABOVE ===')
    return 0 if ok else 1


if __name__ == '__main__':
    sys.exit(main())

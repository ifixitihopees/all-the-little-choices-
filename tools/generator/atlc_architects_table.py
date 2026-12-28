#!/usr/bin/env python3
"""atlc_architects_table.py — ATLC "The Architect's Table" structure blueprint.

Phase 3B Stage 2: a citizen walks to the Architect's Table and shapes blocks
over time. This generates the physical table's structure (a SINGLE-tier
open-air workshop pergola) so the game can place it in the world. Stage 1
(Java registration + headless crafter logic) is already proven and committed;
this file only produces the .blueprint + jar resource pack.

Design (x,y,z 0-indexed within a 7x7x7 volume; anchor at (3,3,3)):
  y=0      cobblestone foundation, full 7x7
  y=1      oak_planks platform, full 7x7 (citizens stand here; groundlevel tag)
  y=2..4   oak_log corner posts at the 4 corners (axis=y)
  y=5      pergola top: oak_log perimeter ring + two crossbeams (z=2 and z=4)
  center   raised oak_planks base 3x3 at y=2 (x2..4, z2..4); the anchor block
           atlc_core:atlc_architects_table sits on its center via set_hut(3,3,3)
  props    two barrels flanking the table at (1,2,3) and (5,2,3) facing north;
           one hanging lantern at (3,4,2) under the z=2 crossbeam

Locked constants (must match the Java-side registrations exactly):
  - schematic/family base name: atlc_architects_table (single tier -> level 1)
  - pack name == pack folder name == 'atlc_architects_table'
  - hut/anchor block id:         atlc_core:atlc_architects_table
  - hut TE id (BlockEntityType): atlc_core:atlc_architects_table
  - blueprint file: structures/atlc_architects_table1.blueprint
  - deploy target: ONLY the jar resource pack
    src/main/resources/blueprints/atlc_core/atlc_architects_table/
    (runs/server/blueprints/atlc_gen/ is a DIFFERENT pack — left untouched.)

Block states: only the five proven tuples below (validated at runtime against
the shipped medievaloak jar blueprints and mapped to render colors). The anchor
block is written by BlueprintBuilder.set_hut/build and is NOT part of the state
audit.

Usage:
    python3 atlc_architects_table.py            # build + validate + render + deploy
"""
import os
import json
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import mc_blueprint as mb                                    # noqa: E402
from mc_blueprint import (BlueprintBuilder, encode_blueprint,  # noqa: E402
                          decode_blueprint)
from render_check import render_iso                          # noqa: E402

OUT_DIR = os.path.join(HERE, 'output')
# Jar resource pack root (bundled via processResources into the mod jar).
# ONLY deploy target — the dev-server pack runs/server/blueprints/atlc_gen/ is
# a different pack and is deliberately NOT touched here.
RES_PACK = os.path.normpath(os.path.join(
    HERE, '..', '..', 'src', 'main', 'resources', 'blueprints',
    'atlc_core', 'atlc_architects_table'))

FAMILY = 'atlc_architects_table'
HUT_BLOCK = 'atlc_core:atlc_architects_table'
# Pack name (pack.json "name") = the key StructurePacks registers under and the
# TE 'pack' field must carry.
PACK_NAME = 'atlc_architects_table'
# BlockEntityType NBT id registered on the Java side for this hut's TE; the
# blueprint TE 'id' field MUST equal it.
HUT_TE_ID = 'atlc_core:atlc_architects_table'
ANCHOR = (3, 3, 3)          # anchor block + TE position (build() re-plants it)
LEVEL = 1                   # single tier

# --- palette constants: the five proven state tuples -------------------------
COBBLE = ('minecraft:cobblestone',)
OAK_PLANKS = ('minecraft:oak_planks',)
OAK_LOG = ('minecraft:oak_log', 'axis', 'y')
BARREL = ('minecraft:barrel', 'facing', 'north', 'open', 'false')
LANTERN = ('minecraft:lantern', 'hanging', 'true', 'waterlogged', 'false')

# Every decorative block used must appear (with the exact property set) in the
# shipped medievaloak jar blueprints. The anchor block is excluded (set_hut
# writes it; it is not part of the state audit).
USED_BLOCKS = [COBBLE, OAK_PLANKS, OAK_LOG, BARREL, LANTERN]

# (x, z) of the four corner posts
CORNERS = [(0, 0), (6, 0), (0, 6), (6, 6)]


def apply_spec(b, x, y, z, spec, allow_overwrite=False):
    """Place one voxel from a palette spec tuple (name, k1, v1, k2, v2, ...)."""
    b.put(x, y, z, spec[0], *spec[1:], allow_overwrite=allow_overwrite)


# --- build -------------------------------------------------------------------

def build_all():
    """Build the single-tier Architect's Table blueprint."""
    b = BlueprintBuilder(FAMILY, style_display='ATLC Workshop',
                         pack_display=PACK_NAME, hut_block=HUT_BLOCK,
                         hut_te_id=HUT_TE_ID)
    b.set_size(7, 7, 7)
    b.set_hut(*ANCHOR)
    b.set_level(LEVEL)
    # one groundlevel tag, vanilla-style (platform center, where citizens stand)
    b.add_ground_tag(3, 1, 3, 'groundlevel')

    # y=0: cobblestone foundation, full 7x7
    b.region_floor(0, 6, 0, 6, 0, COBBLE[0])
    # y=1: oak_planks platform, full 7x7
    b.region_floor(0, 6, 0, 6, 1, OAK_PLANKS[0])

    # y=2..4: oak_log corner posts (axis=y)
    for (cx, cz) in CORNERS:
        for y in (2, 3, 4):
            apply_spec(b, cx, y, cz, OAK_LOG)

    # y=5: pergola top of oak_log — perimeter ring (full 7x7 ring)
    for x in range(7):
        apply_spec(b, x, 5, 0, OAK_LOG)   # z=0 row
        apply_spec(b, x, 5, 6, OAK_LOG)   # z=6 row
    for z in range(1, 6):
        apply_spec(b, 0, 5, z, OAK_LOG)   # x=0 col (z=1..5)
        apply_spec(b, 6, 5, z, OAK_LOG)   # x=6 col (z=1..5)
    # two crossbeams at z=2 and z=4, each x=1..5
    for x in range(1, 6):
        apply_spec(b, x, 5, 2, OAK_LOG)
        apply_spec(b, x, 5, 4, OAK_LOG)

    # work table: raised oak_planks base 3x3 at y=2, x2..4 z2..4
    # (overwrite-safe: takes precedence over anything beneath it)
    b.region_floor(2, 4, 2, 4, 2, OAK_PLANKS[0], allow_overwrite=True)

    # two barrels flanking the table on the platform, facing north
    apply_spec(b, 1, 2, 3, BARREL)
    apply_spec(b, 5, 2, 3, BARREL)

    # one hanging lantern under the z=2 crossbeam (hangs from oak_log at (3,5,2))
    apply_spec(b, 3, 4, 2, LANTERN)

    # The anchor block + TE at (3,3,3) is written by build() via set_hut —
    # deliberately NOT placed here.
    return b.build()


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
                fatal.append(f'{name}.{k}={v!r}: value outside shipped domain '
                             f'{sorted(domains.get(k, set()))}')
        exact = [s for s in seen if s == props]
        if not exact:
            novel.append(f'{name}' + ''.join(f'[{k}={v}]' for k, v in sorted(props.items())))
    assert not fatal, 'invalid block states:\n  ' + '\n  '.join(fatal)
    print(f'  PASS  block-state audit: {len(USED_BLOCKS)} states verified '
          f'(names+domains vs jar; {len(novel)} novel combos, all valid BlockStates)')
    for n in novel:
        print(f'        novel combo (valid, unused by vanilla packs): {n}')


def run_checks(bp):
    ok = True

    # 1) codec round-trip: encode -> decode preserves blocks/palette/TEs
    rt = decode_blueprint(encode_blueprint(bp))
    assert rt['blocks'] == bp['blocks'] and rt['palette'] == bp['palette'] \
        and rt['tile_entities'] == bp['tile_entities'], 'codec round-trip'
    print('  PASS  codec round-trip: blocks/palette/tile_entities preserved')

    # 2) TE sanity (locked constants must match the Java-side registrations)
    te = bp['tile_entities'][0]
    bd = te['blueprintDataProvider']
    exp_path = f'structures/{FAMILY}{LEVEL}.blueprint'
    assert te['id'] == HUT_TE_ID, f"te.id {te['id']} != {HUT_TE_ID}"
    assert bd['schematicName'] == f'{FAMILY}{LEVEL}', bd['schematicName']
    assert te['path'] == exp_path and bd['path'] == exp_path, te['path']
    assert te['pack'] == PACK_NAME, te['pack']
    assert te['colony'] == 0, te['colony']
    assert bd['corner1'] == {'x': -ANCHOR[0], 'y': -ANCHOR[1], 'z': -ANCHOR[2]}, bd['corner1']
    assert 'atlc_core' in bp['required_mods'], bp['required_mods']
    assert bp['mcversion'] == mb.MCVERSION_1_21_1, bp['mcversion']
    print('  PASS  TE/anchor/pack sanity (id, schematicName, path, pack, colony, '
          'corner1, required_mods, mcversion)')

    # 3) small report: solid block count, palette size, anchor position
    solid = mb.solid_states(bp)
    print(f'  report  solid blocks: {len(solid)}  palette: {len(bp["palette"])}  '
          f'anchor: {ANCHOR} (te.id={te["id"]})')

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


def render_all(bp):
    os.makedirs(OUT_DIR, exist_ok=True)
    # renderer coverage: every non-air block must have a color (no magenta surprises)
    import render_check as rc
    unmapped = set()
    for i in set(bp['blocks'].values()):
        n = bp['palette'][i]['Name']
        if n != 'minecraft:air' and n not in rc.BASE and n not in rc.STAIR_COLORS:
            unmapped.add(n)
    assert not unmapped, f'blocks without render colors: {sorted(unmapped)}'
    out = os.path.join(OUT_DIR, f'{FAMILY}.iso.png')
    render_iso(bp_to_vox(bp), out, scale=14)
    print(f'  PASS  rendered iso PNG -> {os.path.relpath(out, HERE)} (no magenta)')


# --- deploy ---------------------------------------------------------------------

def deploy(bp):
    """Deploy the single-tier structure to the jar resource pack ONLY:

    src/main/resources/blueprints/atlc_core/atlc_architects_table/
      - pack.json
      - structures/atlc_architects_table1.blueprint   (encoded bytes via mb.save)
      - structures/atlc_architects_table.blueprint.json (footprint/weight/terrain)

    runs/server/blueprints/atlc_gen/ is a DIFFERENT pack and is left untouched.
    """
    struct_dir = os.path.join(RES_PACK, 'structures')
    os.makedirs(struct_dir, exist_ok=True)

    # the encoded blueprint (mb.save writes gzip NBT)
    mb.save(os.path.join(struct_dir, f'{FAMILY}{LEVEL}.blueprint'), bp)

    structures = {'structures': {}}
    structures['structures'][f'{FAMILY}:{FAMILY}'] = {
        'footprints': {f'{FAMILY}{LEVEL}.blueprint': {LEVEL: [f'{FAMILY}{LEVEL}.blueprint']}},
        'weight': 50,
        'terrain_offset': [0, 0, 0],
    }
    with open(os.path.join(struct_dir, f'{FAMILY}.blueprint.json'), 'w') as fh:
        json.dump(structures, fh, indent=2)

    pack_json = {
        'icon': 'atlc_core:blocks/atlc_architects_table',
        'name': PACK_NAME,
        'authors': ['ATLC'],
        'desc': "The Architect's Table — an open-air workshop pergola where a "
                "citizen shapes blocks over time.",
        'mods': ['atlc_core', 'minecolonies'],
        'version': 1,
        'pack-format': 1,
    }
    with open(os.path.join(RES_PACK, 'pack.json'), 'w') as fh:
        json.dump(pack_json, fh, indent=2)

    print(f'  PASS  deployed to jar pack src/main/resources/blueprints/atlc_core/'
          f'{PACK_NAME}/ (1 tier + structures JSON + pack.json)')


def main():
    print("=== ATLC Architect's Table: build + validate + render + deploy ===")
    failures = []

    # state audit is independent of the build
    try:
        validate_states()
    except AssertionError as e:
        failures.append(f'validate_states: {e}')

    # build
    bp = None
    try:
        bp = build_all()
        print(f'  PASS  generated 1 tier ({FAMILY}{LEVEL})')
    except Exception as e:
        failures.append(f'build: {e}')

    if bp is not None:
        try:
            run_checks(bp)
        except AssertionError as e:
            failures.append(f'run_checks: {e}')
        try:
            render_all(bp)
        except AssertionError as e:
            failures.append(f'render_all: {e}')
        try:
            deploy(bp)
        except Exception as e:
            failures.append(f'deploy: {e}')

    if failures:
        print('=== FAILURES ===')
        for f in failures:
            print('  ' + str(f))
        return 1
    print('=== ALL GREEN ===')
    return 0


if __name__ == '__main__':
    sys.exit(main())
#!/usr/bin/env python3
"""mc_blueprint.py — read/write REAL Structurize/MineColonies v1 .blueprint files.

Format facts (verified 2026-12-26 against the shipped minecolonies-1.1.1457 jar,
blueprints/minecolonies/medievaloak/**):

  gzip(NBT compound, root name ""):
    version      BYTE   = 1
    size_x/y/z   SHORT  bounding box
    palette      LIST<COMPOUND>  {Name: STRING, Properties?: COMPOUND<STRING>}
    blocks       INT_ARRAY  palette indices, 2 shorts packed per int,
                            iterated y (outer) -> z -> x (inner)
    tile_entities LIST<COMPOUND>  (hut TE: id 'minecolonies:colonybuilding',
                            blueprintDataProvider{corner1,corner2,path,
                            schematicName,posTagMap,pack})
    entities     LIST<COMPOUND>
    required_mods LIST<STRING>
    mcversion    INT    (1870 for 1.21.1 — NOT a semantic version)
    optional_data COMPOUND {structurize: {primary_offset: {x,y,z}}}

Every palette Properties value is a STRING in 1.21.1 files (verified across all
medievaloak blueprints). NbtUtils.readBlockState tolerates numeric tags too, but
we emit strings to byte-match the shipped files.

Runtime pipeline facts (verified in minecolonies 1.1.1457 source):
  - WorkOrderBuilding.create(): upgrade path = blueprintPath with its LAST
    CHARACTER replaced by the target level -> tier files must be named
    <base><digit>.blueprint (atlc_growth_house1..5).
  - AbstractBlockHut.setup(): build-tool placement stores pack+path+level
    EXPLICITLY on the building/TE; BlueprintMapping is only a legacy fallback,
    so custom buildings need NO engine mapping.
  - Builder upgrade stages {BUILD_SOLID, WEAK_SOLID, CLEAR_WATER,
    CLEAR_NON_SOLIDS, DECORATE, SPAWN}: matching blocks are SKIPPED, changed/new
    blocks are placed, and SOLID orphan blocks are NEVER removed (only
    non-solids are cleared). Measured on vanilla residences: 100-144 orphans
    per upgrade. -> ATLC growth ladders use strict-superset discipline
    (tier N+1 = tier N voxels + additions only) => zero orphans.

Usage:
    python3 mc_blueprint.py test     # round-trip tests vs 5 real vanilla files
"""
import gzip
import os
import struct
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))


def _find_jar() -> str:
    """Locate the MineColonies jar (HOME may be sandboxed — try real home too)."""
    import glob
    cands = [
        os.environ.get('MINECOLONIES_JAR'),
        '/home/greg/.gradle/caches/modules-2/files-2.1/com.ldtteam/minecolonies/'
        '1.1.1457-1.21.1-snapshot/'
        '853ce80f90d4bdc63da15f6fa3e3dcbd0def4a39/'
        'minecolonies-1.1.1457-1.21.1-snapshot.jar',
    ] + glob.glob(os.path.expanduser('~/.gradle/caches/modules-2/files-2.1/'
                                       'com.ldtteam/minecolonies/*/*/'
                                       'minecolonies-*.jar'))
    for c in cands:
        if c and os.path.exists(c):
            return c
    raise FileNotFoundError('MineColonies jar not found; set MINECOLONIES_JAR')


JAR = _find_jar()

MCVERSION_1_21_1 = 1870

# ---------------------------------------------------------------- NBT tags
TAG_END, TAG_BYTE, TAG_SHORT, TAG_INT, TAG_LONG = 0, 1, 2, 3, 4
TAG_FLOAT, TAG_DOUBLE = 5, 6
TAG_BYTE_ARRAY, TAG_STRING, TAG_LIST, TAG_COMPOUND = 7, 8, 9, 10
TAG_INT_ARRAY, TAG_LONG_ARRAY = 11, 12


class NBTReader:
    """Minimal big-endian NBT reader (parity with NbtInputStream)."""

    def __init__(self, data: bytes):
        self.data = data
        self.pos = 0

    def ubyte(self):
        v = self.data[self.pos]; self.pos += 1; return v

    def byte(self):
        v = self.ubyte(); return v - 256 if v > 127 else v

    def short(self):
        v = struct.unpack_from('>h', self.data, self.pos)[0]; self.pos += 2; return v

    def int(self):
        v = struct.unpack_from('>i', self.data, self.pos)[0]; self.pos += 4; return v

    def string(self):
        n = struct.unpack_from('>H', self.data, self.pos)[0]; self.pos += 2
        s = self.data[self.pos:self.pos + n].decode('utf-8'); self.pos += n; return s

    def payload(self, t):
        if t == TAG_BYTE: return self.byte()
        if t == TAG_SHORT: return self.short()
        if t == TAG_INT: return self.int()
        if t == TAG_LONG:
            v = struct.unpack_from('>q', self.data, self.pos)[0]; self.pos += 8; return v
        if t == TAG_FLOAT:
            v = struct.unpack_from('>f', self.data, self.pos)[0]; self.pos += 4; return v
        if t == TAG_DOUBLE:
            v = struct.unpack_from('>d', self.data, self.pos)[0]; self.pos += 8; return v
        if t == TAG_BYTE_ARRAY:
            n = self.int(); v = bytes(self.data[self.pos:self.pos + n]); self.pos += n; return v
        if t == TAG_STRING: return self.string()
        if t == TAG_INT_ARRAY:
            n = self.int()
            v = [struct.unpack_from('>i', self.data, self.pos + i * 4)[0] for i in range(n)]
            self.pos += n * 4
            return v
        if t == TAG_LIST:
            et = self.ubyte(); n = self.int()
            return [self.payload(et) for _ in range(n)]
        if t == TAG_COMPOUND: return self.compound()
        raise ValueError(f'unknown tag type {t} at {self.pos}')

    def compound(self):
        out = {}
        while True:
            t = self.ubyte()
            if t == TAG_END: break
            name = self.string(); out[name] = self.payload(t)
        return out

    def root(self):
        t = self.ubyte()
        assert t == TAG_COMPOUND, 'root must be TAG_COMPOUND'
        self.string()  # root name (always '')
        return self.compound()


class NBTWriter:
    """Writes NBT payloads; type dispatch mirrors NBTReader exactly."""

    def __init__(self):
        self.buf = bytearray()

    def tag(self, t):
        self.buf.append(t)

    def name(self, s):
        b = s.encode('utf-8')
        self.buf += struct.pack('>H', len(b)) + b

    def byte(self, v):
        self.buf.append(v & 0xFF)

    def short(self, v):
        self.buf += struct.pack('>h', v)

    def int(self, v):
        self.buf += struct.pack('>i', v)

    def string(self, s):
        b = s.encode('utf-8')
        self.buf += struct.pack('>H', len(b)) + b

    def value(self, t, v):
        if t == TAG_BYTE:
            self.byte(1 if v else 0 if isinstance(v, bool) else v)
        elif t == TAG_SHORT:
            self.short(v)
        elif t == TAG_INT:
            self.int(v)
        elif t == TAG_LONG:
            self.buf += struct.pack('>q', v)
        elif t == TAG_FLOAT:
            self.buf += struct.pack('>f', v)
        elif t == TAG_DOUBLE:
            self.buf += struct.pack('>d', v)
        elif t == TAG_STRING:
            self.string(v)
        else:
            raise ValueError(f'unsupported scalar tag {t}')

    def compound_payload(self, d: dict):
        """Entries + TAG_END (no type/name prefix — caller writes those)."""
        for k, v in d.items():
            if isinstance(v, bool):
                self.tag(TAG_BYTE); self.name(k); self.byte(1 if v else 0)
            elif isinstance(v, int):
                self.tag(TAG_INT); self.name(k); self.int(v)
            elif isinstance(v, float):
                self.tag(TAG_DOUBLE); self.name(k)
                self.buf += struct.pack('>d', v)
            elif isinstance(v, str):
                self.tag(TAG_STRING); self.name(k); self.string(v)
            elif isinstance(v, dict):
                self.tag(TAG_COMPOUND); self.name(k); self.compound_payload(v)
            elif isinstance(v, list):
                if not v:
                    self.tag(TAG_LIST); self.name(k)
                    self.byte(TAG_END); self.int(0)
                    continue
                if all(isinstance(e, dict) for e in v):
                    et = TAG_COMPOUND
                elif all(isinstance(e, str) for e in v):
                    et = TAG_STRING
                elif all(isinstance(e, int) and not isinstance(e, bool) for e in v):
                    et = TAG_INT
                elif all(isinstance(e, float) for e in v):
                    # motion vectors etc: vanilla 1.21 writes doubles; reading is type-tolerant
                    et = TAG_DOUBLE
                else:
                    raise ValueError(f'mixed list for key {k}: {v[:3]!r}')
                self.tag(TAG_LIST); self.name(k)
                self.byte(et); self.int(len(v))
                for e in v:
                    if et == TAG_COMPOUND:
                        self.compound_payload(e)
                    elif et == TAG_DOUBLE:
                        self.buf += struct.pack('>d', e)  # list elements carry no tag byte
                    else:
                        self.value(et, e)
            else:
                raise ValueError(f'unsupported value for key {k}: {v!r}')
        self.tag(TAG_END)

    def finish(self):
        return bytes(self.buf)


def decode_nbt(raw: bytes) -> dict:
    return NBTReader(raw).root()


# ---------------------------------------------------------------- blueprint codec

def state_key(state: dict):
    """Canonical (name, sorted-prop-items) key; air normalizes to bare name."""
    if state['Name'] == 'minecraft:air':
        return ('minecraft:air', ())
    props = state.get('Properties') or {}
    return (state['Name'], tuple(sorted(props.items())))


def decode_blueprint(raw: bytes) -> dict:
    """gzip NBT -> semantic blueprint dict (blocks as {(x,y,z): palette_idx})."""
    root = decode_nbt(gzip.decompress(raw))
    sx, sy, sz = root['size_x'], root['size_y'], root['size_z']

    shorts = []
    for v in root['blocks']:
        shorts.append((v >> 16) & 0xFFFF)
        shorts.append(v & 0xFFFF)

    blocks = {}
    i = 0
    for y in range(sy):
        for z in range(sz):
            for x in range(sx):
                blocks[(x, y, z)] = shorts[i]; i += 1

    bp = {
        'version': root.get('version', 1),
        'size_x': sx, 'size_y': sy, 'size_z': sz,
        'palette': root['palette'],
        'blocks': blocks,
        'tile_entities': root.get('tile_entities', []),
        'entities': root.get('entities', []),
        'required_mods': root.get('required_mods', []),
    }
    if 'name' in root:
        bp['name'] = root['name']
    bp['mcversion'] = root.get('mcversion', MCVERSION_1_21_1)
    if 'optional_data' in root:
        bp['optional_data'] = root['optional_data']
        po = root['optional_data'].get('structurize', {}).get('primary_offset')
        if po:
            bp['primary_offset'] = {'x': po['x'], 'y': po['y'], 'z': po['z']}
    return bp


def encode_blueprint(bp: dict, mcversion: int = None) -> bytes:
    """Semantic blueprint dict -> gzip NBT bytes (writeBlueprintToNBT parity)."""
    w = NBTWriter()
    w.tag(TAG_COMPOUND); w.name('')
    w.tag(TAG_BYTE); w.name('version'); w.byte(bp.get('version', 1))
    w.tag(TAG_SHORT); w.name('size_x'); w.short(bp['size_x'])
    w.tag(TAG_SHORT); w.name('size_y'); w.short(bp['size_y'])
    w.tag(TAG_SHORT); w.name('size_z'); w.short(bp['size_z'])

    w.tag(TAG_LIST); w.name('palette')
    w.byte(TAG_COMPOUND); w.int(len(bp['palette']))
    for st in bp['palette']:
        props = st.get('Properties') or {}
        if props:
            w.compound_payload({'Name': st['Name'], 'Properties': props})
        else:
            w.compound_payload({'Name': st['Name']})

    shorts = []
    for y in range(bp['size_y']):
        for z in range(bp['size_z']):
            for x in range(bp['size_x']):
                shorts.append(bp['blocks'][(x, y, z)] & 0xFFFF)
    if len(shorts) % 2:
        shorts.append(0)
    w.tag(TAG_INT_ARRAY); w.name('blocks')
    w.int(len(shorts) // 2)
    for i in range(0, len(shorts), 2):
        w.int((shorts[i] << 16) | shorts[i + 1])

    w.tag(TAG_LIST); w.name('tile_entities')
    w.byte(TAG_COMPOUND); w.int(len(bp['tile_entities']))
    for te in bp['tile_entities']:
        w.compound_payload(te)

    w.tag(TAG_LIST); w.name('entities')
    w.byte(TAG_COMPOUND); w.int(len(bp.get('entities', [])))
    for e in bp.get('entities', []):
        w.compound_payload(e)

    w.tag(TAG_LIST); w.name('required_mods')
    w.byte(TAG_STRING); w.int(len(bp['required_mods']))
    for m in bp['required_mods']:
        w.string(m)

    if bp.get('name'):
        w.tag(TAG_STRING); w.name('name'); w.string(bp['name'])

    w.tag(TAG_INT); w.name('mcversion')
    w.int(mcversion if mcversion is not None else bp.get('mcversion', MCVERSION_1_21_1))

    opt = bp.get('optional_data')
    if opt is None and bp.get('primary_offset'):
        opt = {'structurize': {'primary_offset': bp['primary_offset']}}
    if opt:
        w.tag(TAG_COMPOUND); w.name('optional_data')
        w.compound_payload(opt)

    w.tag(TAG_END)
    return gzip.compress(w.finish())


def load(path: str) -> dict:
    with open(path, 'rb') as f:
        return decode_blueprint(f.read())


def load_from_jar(jar_name: str) -> dict:
    with zipfile.ZipFile(JAR) as z:
        return decode_blueprint(z.read(jar_name))


def save(path: str, bp: dict):
    os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
    with open(path, 'wb') as f:
        f.write(encode_blueprint(bp))


# ---------------------------------------------------------------- builder

class BlueprintBuilder:
    """Fluent builder -> real .blueprint dict with hut TE + growth support.

    Usage:
        b = BlueprintBuilder('atlc_growth_house', style_display='ATLC', pack_display='ATLC')
        b.set_size(16, 22, 16).set_hut(7, 2, 7)
        b.put(7, 2, 7, 'atlc_core:atlc_growth_house_hut')   # anchor (auto TE)
        b.region_floor(1, 14, 1, 14, 1, 'minecraft:cobblestone')
        ...
        bp = b.build()
        save('out/atlc_growth_house1.blueprint', bp)
    """

    def __init__(self, schematic_name: str, style_display: str = 'ATLC',
                 pack_display: str = 'ATLC', hut_block: str = 'minecolonies:blockhutcitizen',
                 pack_folder: str = 'structures', hut_te_id: str = 'minecolonies:colonybuilding'):
        self.schematic_name = schematic_name      # base name WITHOUT level digit
        self.style_display = style_display        # e.g. 'ATLC Medieval'
        self.pack_display = pack_display          # MUST equal pack.json "name" (TE registry key)
        self.hut_block = hut_block                # anchor block id embedded in blueprint
        # TE 'path' is resolved pack-root-relative (StructurePackMeta.getNormalizedSubPath);
        # vanilla puts tier files in subfolders (fundamentals/, residences/...) and its TE
        # paths include the subfolder. '' = files at pack root.
        self.pack_folder = pack_folder
        # BlockEntityType NBT id the game writes for this hut's TE (saved-world fidelity).
        self.hut_te_id = hut_te_id
        self.states: dict = {}                    # (x,y,z) -> state dict
        self.size = (1, 1, 1)
        self.hut_pos = None
        self.ground_tags: dict = {}               # (x,y,z) -> [tag names]
        self.extra_tes: list = []
        self.strict = True                        # forbid overwrites (growth discipline)
        self.level: int | None = None             # None -> parse trailing digit of name

    # -- geometry ---------------------------------------------------------
    def set_size(self, sx, sy, sz):
        self.size = (sx, sy, sz)
        return self

    def set_hut(self, x, y, z):
        self.hut_pos = (x, y, z)
        return self

    def set_level(self, level: int):
        """Explicit level (tier) for cumulative builders; else parsed from name."""
        self.level = level
        return self

    def add_ground_tag(self, x, y, z, *tags):
        self.ground_tags.setdefault((x, y, z), []).extend(tags)
        return self

    def put(self, x, y, z, name, *pairs, allow_overwrite=False, **props):
        """Properties as flat positional pairs (name, k1, v1, k2, v2, ...) or keywords."""
        sx, sy, sz = self.size
        assert 0 <= x < sx and 0 <= y < sy and 0 <= z < sz, \
            f'({x},{y},{z}) out of bounds {self.size}'
        if len(pairs) % 2:
            raise ValueError('properties must be key/value pairs')
        flat = {pairs[i]: pairs[i + 1] for i in range(0, len(pairs), 2)}
        flat.update(props)
        state = {'Name': name}
        if flat:
            state['Properties'] = {k: (str(v).lower() if isinstance(v, bool) else str(v))
                                   for k, v in flat.items()}
        if self.strict and not allow_overwrite:
            cur = self.states.get((x, y, z))
            if cur is not None and state_key(cur) != state_key(state):
                raise ValueError(
                    f'growth-discipline violation at ({x},{y},{z}): '
                    f'{cur["Name"]} -> {name}. Use allow_overwrite=True knowingly.')
        self.states[(x, y, z)] = state
        return self

    def put_air(self, x, y, z, allow_overwrite=True):
        self.put(x, y, z, 'minecraft:air', allow_overwrite=allow_overwrite)
        return self

    def region(self, x0, x1, y0, y1, z0, z1, name, allow_overwrite=False, **props):
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                for x in range(x0, x1 + 1):
                    self.put(x, y, z, name, allow_overwrite=allow_overwrite, **props)
        return self

    def region_floor(self, x0, x1, z0, z1, y, name, allow_overwrite=False, **props):
        return self.region(x0, x1, y, y, z0, z1, name, allow_overwrite, **props)

    def add_te(self, te: dict):
        self.extra_tes.append(te)
        return self

    # -- output -----------------------------------------------------------
    @staticmethod
    def level_of(schematic_name: str) -> int:
        digits = ''.join(c for c in schematic_name if c.isdigit())
        return int(digits[-1]) if digits else 1

    def build(self) -> dict:
        sx, sy, sz = self.size
        assert self.hut_pos, 'hut anchor position required (set_hut)'

        # palette: air first (index 0), then dedup by canonical key
        palette = [{'Name': 'minecraft:air'}]
        index = {('minecraft:air', ()): 0}

        def idx_of(state):
            key = state_key(state)
            if key not in index:
                palette.append(state)
                index[key] = len(palette) - 1
            return index[key]

        # every coordinate must exist (air = palette index 0) or encode fails
        blocks = {(x, y, z): 0
                  for x in range(sx) for y in range(sy) for z in range(sz)}
        mods = set()
        for (x, y, z), st in self.states.items():
            blocks[(x, y, z)] = idx_of(st)
            ns = st['Name'].split(':')[0]
            if ns not in ('minecraft',):
                mods.add(ns)

        # anchor block + TE (TileEntityColonyBuilding; id defaults to
        # 'minecolonies:colonybuilding' — pass hut_te_id for custom BlockEntityTypes)
        hx, hy, hz = self.hut_pos
        blocks[(hx, hy, hz)] = idx_of({'Name': self.hut_block})
        mods.add('minecolonies')

        level = self.level if self.level is not None else self.level_of(self.schematic_name)
        fname = f'{self.schematic_name}{level}.blueprint'
        te_path = f'{self.pack_folder}/{fname}' if self.pack_folder else fname
        corner1 = {'x': -hx, 'y': -hy, 'z': -hz}
        corner2 = {'x': sx - 1 - hx, 'y': sy - 1 - hy, 'z': sz - 1 - hz}

        pos_tag_map = []
        for pos, tags in sorted(self.ground_tags.items()):
            pos_tag_map.append({'tagPos': {'x': pos[0], 'y': pos[1], 'z': pos[2]},
                                'tagNameList': [{'tagName': t} for t in tags]})

        mods.add(self.hut_block.split(':')[0])  # anchor block's namespace (e.g. atlc_core)

        hut_te = {
            # colony 0 = vanilla convention: the TE resolves its colony by position
            # (TileEntityColonyBuilding.getColony(): colonyId==0 -> getColonyByPosFromWorld)
            'mirror': 0, 'inWarehouse': 0, 'colony': 0,
            'inventory': [{'empty': 1} for _ in range(27)],
            'type': 'minecraft:', 'version': 0,
            'pack': self.pack_display,
            'tagSIze': 0,                      #sic: typo is in the game's own NBT
            'path': te_path,
            'Item': '',
            'blueprintDataProvider': {
                'corner1': corner1, 'corner2': corner2,
                'path': te_path,
                'schematicName': f'{self.schematic_name}{level}',
                'posTagMap': pos_tag_map,
                'pack': self.pack_display,
            },
            'pos': {'x': 0, 'y': 0, 'z': 0},
            'x': hx, 'y': hy, 'z': hz,
            'id': self.hut_te_id,
        }

        return {
            'version': 1,
            'size_x': sx, 'size_y': sy, 'size_z': sz,
            'palette': palette,
            'blocks': blocks,
            'tile_entities': [hut_te] + self.extra_tes,
            'entities': [],
            'required_mods': sorted(mods),
            'name': fname,
            'mcversion': MCVERSION_1_21_1,
            'primary_offset': {'x': hx, 'y': hy, 'z': hz},
        }


# ---------------------------------------------------------------- growth tools

def solid_states(bp: dict) -> dict:
    """{(x,y,z): state_key} for every non-air voxel."""
    out = {}
    for c, i in bp['blocks'].items():
        st = bp['palette'][i]
        k = state_key(st)
        if st['Name'] != 'minecraft:air':
            out[c] = k
    return out


def growth_report(bp_old: dict, bp_new: dict) -> dict:
    """Compare two tiers the way the builder would during an UPGRADE work order.

    Returns counts of: placed (new or changed), skipped (identical),
    orphaned (solid in old, not solid in new — NEVER removed by the builder),
    plus the orphan/hijack position lists for diagnostics.
    """
    old, new = solid_states(bp_old), solid_states(bp_new)
    placed = [c for c in new if c not in old or old[c] != new[c]]
    skipped = [c for c in new if c in old and old[c] == new[c]]
    orphaned = [c for c in old if c not in new]
    return {
        'placed': len(placed), 'skipped': len(skipped), 'orphaned': len(orphaned),
        'placed_pos': sorted(placed), 'orphaned_pos': sorted(orphaned),
        'strict_superset': len(orphaned) == 0,
    }


def assert_growth_ladder(bps: list, names: list = None):
    """Assert strict-superset discipline across a tier ladder. Raises AssertionError."""
    names = names or [f'T{i+1}' for i in range(len(bps))]
    for i in range(len(bps) - 1):
        rep = growth_report(bps[i], bps[i + 1])
        assert rep['strict_superset'], (
            f'{names[i]}->{names[i+1]}: {rep["orphaned"]} orphaned blocks '
            f'(e.g. {rep["orphaned_pos"][:5]})')
        po, pn = bps[i].get('primary_offset'), bps[i + 1].get('primary_offset')
        assert po == pn, f'{names[i]}->{names[i+1]}: hut anchor moved {po} -> {pn}'
    return True


# ---------------------------------------------------------------- tests

TEST_FILES = [
    'blueprints/minecolonies/medievaloak/fundamentals/residence1.blueprint',
    'blueprints/minecolonies/medievaloak/fundamentals/residence5.blueprint',
    'blueprints/minecolonies/medievaloak/fundamentals/builder1.blueprint',
    'blueprints/minecolonies/medievaloak/agriculture/horticulture/farmer3.blueprint',
    'blueprints/minecolonies/medievaloak/military/guardtower5.blueprint',
    'blueprints/minecolonies/medievaloak/fundamentals/alttownhall3.blueprint',
]


def _roundtrip_check(path: str) -> bool:
    with zipfile.ZipFile(JAR) as z:
        raw = z.read(path)
    a = decode_blueprint(raw)
    b = decode_blueprint(encode_blueprint(a))

    assert a['size_x'] == b['size_x'] and a['size_y'] == b['size_y'] \
        and a['size_z'] == b['size_z'], 'size mismatch'
    assert len(a['palette']) == len(b['palette']), \
        f'palette {len(a["palette"])} vs {len(b["palette"])}'
    for i, (pa, pb) in enumerate(zip(a['palette'], b['palette'])):
        assert state_key(pa) == state_key(pb), f'palette[{i}] {pa} vs {pb}'
    assert len(a['blocks']) == len(b['blocks']), 'blocks length'
    diff = [c for c in a['blocks'] if a['blocks'][c] != b['blocks'][c]]
    assert not diff, f'{len(diff)} voxel diffs, e.g. {diff[:3]}'
    assert len(a['tile_entities']) == len(b['tile_entities']), \
        f'TE count {len(a["tile_entities"])} vs {len(b["tile_entities"])}'
    for i, (ta, tb) in enumerate(zip(a['tile_entities'], b['tile_entities'])):
        assert ta == tb, f'TE[{i}] mismatch:\n{str(ta)[:300]}\n{str(tb)[:300]}'
    assert a['required_mods'] == b['required_mods'], 'required_mods'
    assert a.get('primary_offset') == b.get('primary_offset'), 'primary_offset'
    assert a.get('mcversion') == b.get('mcversion'), 'mcversion'
    return True


def run_tests() -> bool:
    ok = 0
    for t in TEST_FILES:
        try:
            _roundtrip_check(t)
            print(f'  PASS  {t.split("/")[-1]}')
            ok += 1
        except Exception as e:
            print(f'  FAIL  {t.split("/")[-1]}: {e}')

    # builder smoke test: build a tiny house, round-trip it, verify TE + offset
    try:
        b = BlueprintBuilder('smoke_house', hut_block='minecolonies:blockhutcitizen')
        b.set_size(7, 9, 7).set_hut(3, 2, 3)
        b.region_floor(1, 5, 1, 5, 1, 'minecraft:cobblestone')
        b.region(1, 5, 2, 4, 1, 5, 'minecraft:oak_planks')
        for y in range(2, 5):
            for z in range(1, 6):
                for x in range(1, 6):
                    b.put_air(x, y, z)  # hollow it out (air writes are always allowed)
        bp = b.build()
        rt = decode_blueprint(encode_blueprint(bp))
        assert rt['primary_offset'] == bp['primary_offset']
        assert rt['tile_entities'][0]['id'] == 'minecolonies:colonybuilding'
        assert rt['tile_entities'][0]['blueprintDataProvider']['schematicName'] == 'smoke_house1'
        assert rt['blocks'][(3, 2, 3)] == rt['palette'].index({'Name': 'minecolonies:blockhutcitizen'}) \
            or any(state_key(rt['palette'][rt['blocks'][(3, 2, 3)]]) == ('minecolonies:blockhutcitizen', ())
                   for _ in [0])
        assert 'minecolonies' in rt['required_mods']
        print('  PASS  builder smoke test (tiny house round-trip + TE)')
        ok += 1
    except Exception as e:
        print(f'  FAIL  builder smoke test: {e}')

    total = len(TEST_FILES) + 1
    print(f'{ok}/{total} tests passed')
    return ok == total


def harvest_states(block_ids, jar_prefix='blueprints/minecolonies/medievaloak/'):
    """Collect (block -> {frozenset-of-prop-items -> seen}) from real blueprints.

    Returns {block_id: {props_tuple: value_types}} where value_types is a set of
    python types observed. Used to guarantee generated states match shipped files.
    """
    from collections import defaultdict
    want = set(block_ids)
    out = defaultdict(lambda: defaultdict(set))
    with zipfile.ZipFile(JAR) as z:
        for name in z.namelist():
            if not name.startswith(jar_prefix) or not name.endswith('.blueprint'):
                continue
            try:
                root = decode_nbt(gzip.decompress(z.read(name)))
            except Exception:
                continue
            for st in root.get('palette', []):
                n = st.get('Name')
                if n in want:
                    props = st.get('Properties') or {}
                    out[n][tuple(sorted(props.items()))].add(
                        type(next(iter(props.values()), None)).__name__ if props else '-')
    # {block_id: [ {prop: value, ...}, ... ]} — list of distinct property sets seen
    return {n: [dict(k) for k in sets.keys()] for n, sets in out.items()}


if __name__ == '__main__':
    import sys
    if len(sys.argv) > 1 and sys.argv[1] == 'test':
        sys.exit(0 if run_tests() else 1)
    print(__doc__)

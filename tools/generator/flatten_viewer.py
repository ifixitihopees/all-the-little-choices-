#!/usr/bin/env python3
"""Flatten a generated ATLC building JSON -> voxel grid -> .blueprint NBT + 3D viewer.

Reads output/<name>.building.json (from atlc_generator.py) and writes:
  output/<name>.blueprint     Structurize-format NBT (same format as the lab's testhut)
  output/<name>.viewer.html   standalone three.js viewer (layer slider, roof toggle, room click)
  runs/server/blueprints/atlc_gen/structures/<name>.blueprint  (panel path copy, best effort)
Then self-tests: re-parses the written NBT and verifies the round-trip.

Usage: python3 tools/generator/flatten_viewer.py <building.json>
"""
import gzip, json, math, os, struct, sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", ".."))
sys.path.insert(0, HERE)
from atlc_generator import ERAS, MATERIALS, PITCH_SLOPE  # noqa: E402


def parse_blockstate(s):
    """'minecraft:oak_stairs[facing=south,half=bottom]' -> (name, props dict)."""
    if "[" not in s:
        return s, {}
    name, rest = s.split("[", 1)
    props = {}
    for kv in rest.rstrip("]").split(","):
        k, _, v = kv.partition("=")
        props[k] = v
    return name, props


def make_blockstate(name, **props):
    """Inverse of parse_blockstate; property order sorted for a stable palette."""
    if not props:
        return name
    inner = ",".join(f"{k}={props[k]}" for k in sorted(props))
    return f"{name}[{inner}]"


def build_voxels(b):
    """Building JSON -> {(x,y,z): material_name}."""
    era_d = ERAS[b["era"]]
    foundation, chimney_mat = era_d["foundation"], era_d["chimney"]
    assemblies = {a["wall_id"]: a for a in b["wall_assemblies"]}
    roofs = b["roofs"]
    conns = {(c["a"], c["b"]): c for c in b["connections"]}

    # Rendered wall shell: 1 block by default (DEC-032). Thermal layer stacks
    # stay in wall_assemblies for R/U physics; the shell is what gets voxels.
    shell = max(1, min(2, int(b.get("shell_thickness", 1))))
    rooms = []
    for r in b["rooms"]:
        p = r["_placement"]
        asm = assemblies[f"{r['id']}:assembly"]
        thick = shell
        rooms.append({
            "id": r["id"], "type": r["room_type"], "w": r["dimensions"]["width"],
            "d": r["dimensions"]["depth"], "h": r["dimensions"]["height"],
            "x0": p["x0"], "z0": p["z0"], "hearth": p["hearth"], "entry": p["entry"],
            "thick": thick, "wall_mat": asm["layers"][0]["material"],
            "floor_mat": r["flooring"]["material"],
        })
    by_id = {r["id"]: r for r in rooms}

    def rect(rm, t=0):
        return (rm["x0"] - t, rm["z0"] - t, rm["x0"] + rm["w"] + t, rm["z0"] + rm["d"] + t)

    vox = {}

    def set_v(x, y, z, m):
        vox[(x, y, z)] = m

    # 1) floors (y=0): foundation under expanded rects, room floors inside
    for rm in rooms:
        x0, z0, x1, z1 = rect(rm, rm["thick"])
        for x in range(x0, x1):
            for z in range(z0, z1):
                set_v(x, 0, z, foundation)
    for rm in rooms:
        for x in range(rm["x0"], rm["x0"] + rm["w"]):
            for z in range(rm["z0"], rm["z0"] + rm["d"]):
                set_v(x, 0, z, rm["floor_mat"])

    # 2) walls: ring cells (expanded minus interior) y=1..h
    for rm in rooms:
        x0, z0, x1, z1 = rect(rm, rm["thick"])
        for y in range(1, rm["h"] + 1):
            for x in range(x0, x1):
                for z in range(z0, z1):
                    inside = rm["x0"] <= x < rm["x0"] + rm["w"] and rm["z0"] <= z < rm["z0"] + rm["d"]
                    if not inside:
                        set_v(x, y, z, rm["wall_mat"])

    # 3) openings: carve doors/openings (air), glass windows, beam lintels
    for rm in rooms:
        for side in ("N", "S", "E", "W"):
            fg = next((g for g in b["face_grids"]
                       if g["wall_id"] == f"{rm['id']}:{side}"), None)
            if not fg:
                continue
            # band depth along the normal for this side (connection gap if shared)
            band = rm["thick"]
            opp = {"N": "S", "S": "N", "E": "W", "W": "E"}
            for c in b["connections"]:
                if c["a"] == rm["id"] and c.get("side_of_a") == side:
                    band = c["gap"]; break
                if c["b"] == rm["id"] and opp.get(c.get("side_of_a", "N")) == side:
                    band = c["gap"]; break
            for e in fg["elements"]:
                if e["type"] not in ("window", "door", "lintel"):
                    continue
                # cell range along the wall axis
                if side in ("N", "S"):
                    xs = range(rm["x0"] + e["x"], rm["x0"] + e["x"] + e["width_blocks"])
                    zs = {"N": range(rm["z0"] - band, rm["z0"]),
                          "S": range(rm["z0"] + rm["d"], rm["z0"] + rm["d"] + band)}[side]
                else:
                    zs = range(rm["z0"] + e["x"], rm["z0"] + e["x"] + e["width_blocks"])
                    xs = {"W": range(rm["x0"] - band, rm["x0"]),
                          "E": range(rm["x0"] + rm["w"], rm["x0"] + rm["w"] + band)}[side]
                ys = range(1 + e["y"], 1 + e["y"] + e["height_blocks"])
                for x in xs:
                    for z in zs:
                        for y in ys:
                            if e["type"] == "window":
                                set_v(x, y, z, "minecraft:glass_pane")
                            elif e["type"] == "lintel":
                                set_v(x, y, z, e.get("material", "atlc:oak_beam"))
                            else:  # door / opening -> air
                                vox.pop((x, y, z), None)

    # 4) supports: pillars
    for s in b["supports"]:
        p = s["position"]
        rm = next((r for r in rooms if s["support_id"].startswith(r["id"] + "_")), None)
        h = rm["h"] if rm else 3
        for y in range(1, h + 1):
            set_v(p["x"], y, p["z"], s["material"])

    # 5) merged roof: ONE heightfield over the union footprint (no per-room
    #    "wedding cake" prisms). Gable-end triangles are filled with wall
    #    material; the slope surface uses physical stair blocks (blockstate
    #    strings, DEC-032) so roofs read as angled planes in-game + viewers.
    roof_of = {}
    for rf in roofs:
        for rid in rf.get("connects_to_rooms", []):
            roof_of[rid] = rf
    room_by_id = {r["id"]: r for r in rooms}
    cov = {}      # (x,z) -> room ids whose expanded footprint covers the column
    top_of = {}   # (x,z) -> (top y exclusive, room id achieving it)
    for rmid, r in room_by_id.items():
        rf = roof_of.get(rmid)
        pitch = rf["pitch"] if rf else "gable_45"
        slope = PITCH_SLOPE.get(pitch, 1.0)
        x0, z0, x1, z1 = rect(r, r["thick"])
        # DEC-033: extend the roof footprint by the eave overhang so the roof
        # plane runs past the wall (open soffit underneath = the MC eave look).
        ov = int(rf.get("overhang", 0)) if (rf and pitch != "flat") else 0
        fx, fz = x1 - x0, z1 - z0
        cx, cz = x0 + fx / 2.0, z0 + fz / 2.0
        for x in range(x0 - ov, x1 + ov):
            for z in range(z0 - ov, z1 + ov):
                if pitch == "flat":
                    gh = 1
                elif pitch == "shed_12":
                    gh = max(1, math.ceil((z1 - z) * slope))
                else:  # gable_30/45, hip/dome approximated as gable along long axis
                    if fx >= fz:
                        dist = abs((z + 0.5) - cz); half = fz / 2.0
                    else:
                        dist = abs((x + 0.5) - cx); half = fx / 2.0
                    gh = max(0, math.ceil((half - dist) * slope))
                top = r["h"] + 1 + gh
                # only the true footprint columns carry gable-end fill; eave
                # columns (outside the footprint) keep their open soffit.
                if x0 <= x < x1 and z0 <= z < z1:
                    cov.setdefault((x, z), []).append(rmid)
                prev = top_of.get((x, z))
                if prev is None or top > prev[0] or (top == prev[0] and r["h"] > room_by_id[prev[1]]["h"]):
                    top_of[(x, z)] = (top, rmid)

    max_roof_y = 0
    for (x, z), (top, rmid) in top_of.items():
        rf = roof_of.get(rmid)
        pitch = rf["pitch"] if rf else "gable_45"
        slope = PITCH_SLOPE.get(pitch, 1.0)
        rmat = rf["material"] if rf else "atlc:thatch"
        stair = (rf.get("stair_material") if rf else None) or MATERIALS.get(rmat, {}).get("stair")
        # gable-end fill: wall material between local wall top and the roof skin
        hosts = [room_by_id[i] for i in cov.get((x, z), [])]
        if hosts:
            wall_top = max(hh["h"] for hh in hosts)
            host = max(hosts, key=lambda hh: hh["h"])
            for y in range(wall_top + 1, top - 1):
                set_v(x, y, z, host["wall_mat"])
        # roof skin: stair facing = uphill (the full-block side, MC 'facing'
        # semantics); full block at ridge/flat/eave or without a stair analog
        y = top - 1
        neigh = [(top_of.get((x + 1, z), (0, ""))[0], "east"),
                 (top_of.get((x - 1, z), (0, ""))[0], "west"),
                 (top_of.get((x, z + 1), (0, ""))[0], "south"),
                 (top_of.get((x, z - 1), (0, ""))[0], "north")]
        higher = sorted(((h, f) for h, f in neigh if h > top), key=lambda t: (-t[0], t[1]))
        if slope <= 0 or not stair or not higher:
            set_v(x, y, z, rmat)
        else:
            set_v(x, y, z, make_blockstate(stair, facing=higher[0][1], half="bottom"))
        max_roof_y = max(max_roof_y, top - 1)

    # 6) chimneys for hearth rooms (corner column, above everything)
    for rm in rooms:
        if not rm["hearth"]:
            continue
        # DEC-033: root the chimney ON the roof at an interior corner column so
        # it can never spawn as a detached/floating stub outside the footprint.
        cx, cz = rm["x0"], rm["z0"]
        top = max([y for (x, y, z) in vox if x == cx and z == cz] or [rm["h"]])
        for y in range(top + 1, top + 4):
            set_v(cx, y, cz, chimney_mat)
        max_roof_y = max(max_roof_y, top + 3)

    return vox, rooms, max_roof_y


# ---------------------------------------------------------------- NBT writer
def write_blueprint_nbt(path, name, vox, bounds):
    """Write Structurize blueprint NBT (verified format: see 2026-12-26 lab spike).
    Cell order: y-major (y*sz*sx + z*sx + x); each int packs two 16-bit palette
    indices: high = even cell, low = odd cell."""
    (minx, miny, minz), (maxx, maxy, maxz) = bounds
    sx, sy, sz = maxx - minx + 1, maxy - miny + 1, maxz - minz + 1
    mats = sorted({m for m in vox.values()})
    palette = ["minecraft:air"] + mats
    pidx = {m: i for i, m in enumerate(palette)}

    cells = [0] * (sx * sy * sz)
    for (x, y, z), m in vox.items():
        idx = (y - miny) * sz * sx + (z - minz) * sx + (x - minx)
        cells[idx] = pidx[m]

    packed = []
    n = len(cells)
    for j in range(0, n, 2):
        hi = cells[j] << 16
        lo = cells[j + 1] if j + 1 < n else 0
        packed.append(hi | lo)

    def enc_string(s):
        b = s.encode("utf-8")
        return struct.pack(">h", len(b)) + b

    def named(t, name, payload):
        nb = name.encode("utf-8")
        return struct.pack(">bh", t, len(nb)) + nb + payload

    def enc_compound(entries):
        return b"".join(entries) + b"\x00"

    # NBT list elements are raw payloads (no tag byte, no name) — compound bodies only
    # Palette entries carry blockstate Properties (facing/half/...) so stairs
    # and slabs come out of the real reader oriented correctly (DEC-032).
    def enc_palette_entry(bs):
        bname, props = parse_blockstate(bs)
        body = [named(8, "Name", enc_string(bname))]
        if props:
            inner = b"".join(named(8, k, enc_string(v)) for k, v in sorted(props.items()))
            body.append(named(10, "Properties", inner + b"\x00"))
        return enc_compound(body)

    pal_entries = [enc_palette_entry(m) for m in palette]
    entries = [
        named(3, "size_x", struct.pack(">i", sx)),
        named(3, "size_y", struct.pack(">i", sy)),
        named(3, "size_z", struct.pack(">i", sz)),
        named(9, "palette", struct.pack(">bi", 10, len(palette)) + b"".join(pal_entries)),
        named(11, "blocks", struct.pack(">i", len(packed)) +
              b"".join(struct.pack(">i", v) for v in packed)),
        named(8, "name", enc_string(name)),
        named(3, "version", struct.pack(">i", 1)),
        named(3, "mcversion", struct.pack(">i", 3955)),
        named(9, "required_mods", struct.pack(">bi", 8, 1) + enc_string("atlc_core")),
        named(9, "entities", struct.pack(">bi", 0, 0)),
        named(9, "tile_entities", struct.pack(">bi", 0, 0)),
    ]
    data = bytes([10]) + enc_string("") + enc_compound(entries)
    with gzip.open(path, "wb") as f:
        f.write(data)
    return sx, sy, sz, palette, len(vox)


def self_test(path, sx, sy, sz, palette, n_solid):
    sys.path.insert(0, os.path.join(REPO, "tools", "panel"))
    from server import parse_blueprint_nbt
    with gzip.open(path, "rb") as f:
        parsed = parse_blueprint_nbt(f.read())
    ok = True
    if parsed["size"] != [sx, sy, sz]:
        print(f"  FAIL: size {parsed['size']} != {[sx, sy, sz]}"); ok = False
    if parsed["palette"] != palette:
        print(f"  FAIL: palette mismatch"); ok = False
    vol = sx * sy * sz
    # odd volumes leave one pad cell in the last packed int — compare the grid only
    if len(parsed["blocks"]) < vol:
        print(f"  FAIL: cell count {len(parsed['blocks'])} < {vol}"); ok = False
    non_air = sum(1 for c in parsed["blocks"][:vol] if c != 0)
    if non_air != n_solid:
        print(f"  FAIL: non-air {non_air} != {n_solid}"); ok = False
    print("  NBT ROUNDTRIP:", "PASS" if ok else "FAIL")
    return ok


# ---------------------------------------------------------------- viewer HTML
VIEWER_TEMPLATE = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<title>__TITLE__</title>
<style>
* { margin:0; padding:0; box-sizing:border-box; }
body { font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif; background:#1a1a1a; color:#e0e0e0; overflow:hidden; }
#header { padding:10px 18px; background:#252525; border-bottom:2px solid #4a9eff; display:flex; gap:14px; align-items:center; flex-wrap:wrap; }
#header h1 { font-size:15px; color:#4a9eff; }
#header .info { font-size:12px; color:#999; }
#viewport { width:100vw; height:calc(100vh - 44px); }
.panel { position:absolute; background:rgba(37,37,37,.95); padding:10px 12px; border-radius:6px; border:1px solid #444; font-size:12px; }
#controls { top:56px; right:16px; width:190px; }
#controls label { display:block; margin:6px 0 2px; color:#aaa; }
#controls input[type=range] { width:100%; }
#legend { bottom:16px; left:16px; max-height:40vh; overflow:auto; }
#legend .swatch { display:inline-block; width:13px; height:13px; margin-right:6px; border:1px solid #666; vertical-align:middle; }
#roominfo { top:56px; left:16px; display:none; max-width:240px; line-height:1.5; }
#roominfo b { color:#4a9eff; }
.status-ok { color:#7ec97e; } .status-bad { color:#e07c7c; }
</style>
</head>
<body>
<div id="header">
  <h1>__TITLE__</h1>
  <div class="info" id="hinfo"></div>
</div>
<div id="viewport"></div>
<div class="panel" id="controls">
  <label>Layer (Y): <span id="layer-label">all</span></label>
  <input type="range" id="layer-slider" min="0" max="1" value="1">
  <label><input type="checkbox" id="roof-toggle" checked> show roof</label>
  <label><input type="checkbox" id="wireframe"> wireframe</label>
  <label>Opacity <span id="op-label">100%</span></label>
  <input type="range" id="opacity" min="10" max="100" value="100">
</div>
<div class="panel" id="legend"></div>
<div class="panel" id="roominfo"></div>
<script src="https://cdn.jsdelivr.net/npm/three@0.128.0/build/three.min.js"></script>
<script src="https://cdn.jsdelivr.net/npm/three@0.128.0/examples/js/controls/OrbitControls.js"></script>
<script>
const DATA = __DATA__;
const mats = DATA.materials;
const cells = DATA.cells; // [x,y,z,matIdx]
let scene, camera, renderer, controls, mesh;
let stairMeshes = [];
let maxLayer = Math.max(...cells.map(c => c[1]));
const roofSet = new Set(mats.map((m, i) => m.roof ? i : -1).filter(i => i >= 0));
const dummy = new THREE.Object3D();
const colorObj = new THREE.Color();

function filteredCells() {
  const L = parseInt(document.getElementById('layer-slider').value);
  const showRoof = document.getElementById('roof-toggle').checked;
  return cells.filter(c => c[1] <= L && (showRoof || !roofSet.has(c[3])));
}

const FACING_ROT = { north: 0, west: Math.PI / 2, east: -Math.PI / 2, south: Math.PI };
function bsProps(name) {
  const i = name.indexOf('[');
  const out = {};
  if (i >= 0) name.slice(i + 1, name.indexOf(']', i)).split(',').forEach(kv => {
    const p = kv.split('='); out[p[0]] = p[1];
  });
  return out;
}
function makeWedgeGeometry(half) {
  // Unit-cube wedge; full-block side faces north (-z), matching MC stair
  // 'facing' semantics (the direction the full-block side faces).
  // half='bottom': slab at the bottom, slope rises toward the north edge.
  // half='top': mirror image (slab on top).
  const t = half === 'top';
  const A = [0, t ? 1 : 0, 0], B = [1, t ? 1 : 0, 0], C = [1, t ? 1 : 0, 1], D = [0, t ? 1 : 0, 1];
  const E = [0, t ? 0 : 1, 0], F = [1, t ? 0 : 1, 0], G = [0, 0.5, 1], H = [1, 0.5, 1];
  let tris = [[A,B,C],[A,C,D],[A,F,B],[A,E,F],[D,H,G],[D,C,H],[E,H,F],[E,G,H],[A,G,E],[A,D,G],[B,H,C],[B,F,H]];
  if (t) tris = tris.map(x => [x[2], x[1], x[0]]);
  const pos = [];
  // DEC-033: center the wedge at the local origin (was 0..1). BoxGeometry is
  // centered, so position(x+0.5,..) seats a box in its cell; the wedge must be
  // centered too or every stair is offset +0.5 AND its Y-rotation pivots about
  // a CORNER, scattering roof stairs to different spots per facing.
  for (const tri of tris) for (const v of tri) pos.push(v[0] - 0.5, v[1] - 0.5, v[2] - 0.5);
  const g = new THREE.BufferGeometry();
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3));
  g.computeVertexNormals();
  return g;
}

function buildMesh(list) {
  for (const m of [mesh, ...stairMeshes]) if (m) { scene.remove(m); m.geometry.dispose(); m.material.dispose(); }
  mesh = null; stairMeshes = [];
  const boxes = [], stairsB = [], stairsT = [];
  for (const c of list) {
    const nm = mats[c[3]].name;
    if (nm.indexOf('_stairs') < 0) boxes.push(c);
    else if (bsProps(nm).half === 'top') stairsT.push(c);
    else stairsB.push(c);
  }
  const mat = new THREE.MeshLambertMaterial({ side: THREE.DoubleSide });
  const geo = new THREE.BoxGeometry(1, 1, 1);
  mesh = new THREE.InstancedMesh(geo, mat, Math.max(boxes.length, 1));
  for (let i = 0; i < boxes.length; i++) {
    const [x, y, z, mi] = boxes[i];
    dummy.position.set(x + 0.5, y + 0.5, z + 0.5);
    dummy.rotation.set(0, 0, 0);
    dummy.updateMatrix();
    mesh.setMatrixAt(i, dummy.matrix);
    mesh.setColorAt(i, colorObj.set(mats[mi].color));
  }
  mesh.count = boxes.length;
  mesh.instanceMatrix.needsUpdate = true;
  if (mesh.instanceColor) mesh.instanceColor.needsUpdate = true;
  scene.add(mesh);
  for (const pair of [[stairsB, 'bottom'], [stairsT, 'top']]) {
    const arr = pair[0], half = pair[1];
    if (!arr.length) continue;
    const sm = new THREE.MeshLambertMaterial({ side: THREE.DoubleSide });
    const im = new THREE.InstancedMesh(makeWedgeGeometry(half), sm, arr.length);
    for (let i = 0; i < arr.length; i++) {
      const [x, y, z, mi] = arr[i];
      const props = bsProps(mats[mi].name);
      dummy.position.set(x + 0.5, y + 0.5, z + 0.5);
      dummy.rotation.set(0, FACING_ROT[props.facing] || 0, 0);
      dummy.updateMatrix();
      im.setMatrixAt(i, dummy.matrix);
      im.setColorAt(i, colorObj.set(mats[mi].color));
    }
    im.count = arr.length;
    im.instanceMatrix.needsUpdate = true;
    if (im.instanceColor) im.instanceColor.needsUpdate = true;
    scene.add(im);
    stairMeshes.push(im);
  }
  applyStyle();
}

function applyStyle() {
  const wire = document.getElementById('wireframe').checked;
  const op = parseInt(document.getElementById('opacity').value) / 100;
  for (const m of [mesh, ...stairMeshes]) {
    if (!m) continue;
    m.material.wireframe = wire;
    m.material.transparent = op < 1;
    m.material.opacity = op;
  }
}

function buildLegend() {
  const counts = {};
  cells.forEach(c => counts[c[3]] = (counts[c[3]] || 0) + 1);
  document.getElementById('legend').innerHTML = mats.map((m, i) =>
    counts[i] ? `<div><span class="swatch" style="background:${m.color}"></span>${m.name.split('[')[0]}${m.roof ? ' (roof)' : ''} &times;${counts[i]}</div>` : ''
  ).join('');
}

function init() {
  scene = new THREE.Scene();
  scene.background = new THREE.Color(0x1a1a1a);
  const sizes = DATA.bounds_size;
  camera = new THREE.PerspectiveCamera(50, innerWidth / (innerHeight - 44), 0.1, 2000);
  const c = Math.max(...sizes);
  camera.position.set(c * 1.4, c * 1.1, c * 1.6);
  renderer = new THREE.WebGLRenderer({ antialias: true });
  renderer.setSize(innerWidth, innerHeight - 44);
  document.getElementById('viewport').appendChild(renderer.domElement);
  controls = new THREE.OrbitControls(camera, renderer.domElement);
  controls.target.set(sizes[0] / 2, sizes[1] / 3, sizes[2] / 2);
  controls.enableDamping = true;
  scene.add(new THREE.AmbientLight(0xffffff, 0.65));
  const dir = new THREE.DirectionalLight(0xffffff, 0.75);
  dir.position.set(c, c * 2, c * 0.5);
  scene.add(dir);
  const grid = new THREE.GridHelper(c * 2, c * 2, 0x444444, 0x262626);
  scene.add(grid);

  document.getElementById('hinfo').textContent =
    `${DATA.era} | ${DATA.report.status} | ${DATA.report.rooms} rooms | ${DATA.report.zones} zones | ${DATA.report.supports} supports | ${cells.length} blocks`;
  const sl = document.getElementById('layer-slider');
  sl.min = 0; sl.max = maxLayer; sl.value = maxLayer;
  const update = () => {
    const L = parseInt(sl.value);
    document.getElementById('layer-label').textContent = L >= maxLayer ? 'all' : L;
    buildMesh(filteredCells());
  };
  sl.addEventListener('input', update);
  document.getElementById('roof-toggle').addEventListener('change', update);
  document.getElementById('wireframe').addEventListener('change', applyStyle);
  document.getElementById('opacity').addEventListener('input', e => {
    document.getElementById('op-label').textContent = e.target.value + '%';
    applyStyle();
  });

  // room click -> info
  const ray = new THREE.Raycaster();
  const mouse = new THREE.Vector2();
  renderer.domElement.addEventListener('click', e => {
    const rect = renderer.domElement.getBoundingClientRect();
    mouse.x = ((e.clientX - rect.left) / rect.width) * 2 - 1;
    mouse.y = -((e.clientY - rect.top) / rect.height) * 2 + 1;
    ray.setFromCamera(mouse, camera);
    const hits = ray.intersectObject(mesh);
    const box = document.getElementById('roominfo');
    if (!hits.length) { box.style.display = 'none'; return; }
    const inst = hits[0].instanceId;
    const cell = filteredCells()[inst];
    if (!cell) { box.style.display = 'none'; return; }
    const [x, y, z] = cell;
    const room = DATA.rooms.find(r => x >= r.x0 && x < r.x0 + r.w && z >= r.z0 && z < r.z0 + r.d);
    if (!room) { box.style.display = 'none'; return; }
    box.style.display = 'block';
    const zstat = room.zone_status === 'ok' ? 'status-ok' : 'status-bad';
    box.innerHTML = `<b>${room.id}</b> (${room.type})<br>` +
      `${room.w}&times;${room.d}&times;${room.h} = ${room.w * room.d * room.h} blocks&sup3;<br>` +
      `U-value: ${room.u} | insulation: ${room.quality}/100<br>` +
      `Zone: ${room.zone} <span class="${zstat}">${room.zone_status}` +
      `${room.zone_demand ? ` (${room.zone_demand}W vs ${room.zone_source}W)` : ''}</span>`;
  });

  buildLegend();
  buildMesh(filteredCells());
  (function animate() {
    requestAnimationFrame(animate);
    controls.update();
    renderer.render(scene, camera);
  })();
  addEventListener('resize', () => {
    camera.aspect = innerWidth / (innerHeight - 44);
    camera.updateProjectionMatrix();
    renderer.setSize(innerWidth, innerHeight - 44);
  });
}
init();
</script>
</body>
</html>
"""


def write_viewer(path, b, vox, rooms, max_roof_y, report=None):
    bounds = None
    if vox:
        xs = [c[0] for c in vox]; ys = [c[1] for c in vox]; zs = [c[2] for c in vox]
        bounds = ((min(xs), min(ys), min(zs)), (max(xs), max(ys), max(zs)))
    else:
        bounds = ((0, 0, 0), (0, 0, 0))
    (minx, miny, minz), (maxx, maxy, maxz) = bounds
    sx, sy, sz = maxx - minx + 1, maxy - miny + 1, maxz - minz + 1

    mats = sorted({m for m in vox.values()})
    mat_list = []
    for m in mats:
        base, _ = parse_blockstate(m)
        info = MATERIALS.get(base, {})
        mat_list.append({"name": m, "color": info.get("color", "#ff00ff"),
                         "roof": bool(info.get("roof"))})
    midx = {m: i for i, m in enumerate(mats)}
    cells = [[x - minx, y - miny, z - minz, midx[m]] for (x, y, z), m in vox.items()]

    # room info for click panel
    zone_of = {}
    for z in b["zones"]:
        for rid in z["room_ids"]:
            zone_of[rid] = z
    asm = {a["wall_id"]: a for a in b["wall_assemblies"]}
    room_list = []
    for r in rooms:
        a = asm[f"{r['id']}:assembly"]
        z = zone_of.get(r["id"], {})
        room_list.append({
            "id": r["id"], "type": r["type"], "x0": r["x0"], "z0": r["z0"],
            "w": r["w"], "d": r["d"], "h": r["h"],
            "u": a["computed"]["u_value"], "quality": a["computed"]["insulation_quality"],
            "zone": z.get("zone_id", "?"), "zone_status": z.get("status", "?"),
            "zone_demand": z.get("demand_w", 0), "zone_source": z.get("heat_source_w", 0),
        })

    report = report or {}
    data = {"name": b["name"], "era": b["era"],
            "report": {"status": report.get("status", "?"), "rooms": len(rooms),
                       "zones": len(b["zones"]),
                       "supports": len(b["supports"])},
            "warnings": report.get("warnings", []),
            "bounds_size": [sx, sy, sz],
            "materials": mat_list, "cells": cells, "rooms": room_list}

    html = (VIEWER_TEMPLATE
            .replace("__TITLE__", f"ATLC {b['name']} (" + b["era"] + ")")
            .replace("__DATA__", json.dumps(data)))
    with open(path, "w") as f:
        f.write(html)
    return data


def flatten(building_path):
    with open(building_path) as f:
        b = json.load(f)
    name = b["name"]
    outdir = os.path.join(HERE, "output")
    os.makedirs(outdir, exist_ok=True)

    vox, rooms, max_roof_y = build_voxels(b)
    if not vox:
        print("no voxels!"); return None
    xs = [c[0] for c in vox]; ys = [c[1] for c in vox]; zs = [c[2] for c in vox]
    bounds = ((min(xs), min(ys), min(zs)), (max(xs), max(ys), max(zs)))

    nbt_path = os.path.join(outdir, name + ".blueprint")
    sx, sy, sz, palette, n_solid = write_blueprint_nbt(nbt_path, name, vox, bounds)
    print(f"=== {name} flattened ===")
    print(f"  bounds {sx}x{sy}x{sz}, solid blocks {n_solid}, materials {len(palette)}")
    self_test(nbt_path, sx, sy, sz, palette, n_solid)

    viewer_path = os.path.join(outdir, name + ".viewer.html")
    report = None
    report_path = os.path.join(outdir, name + ".report.json")
    if os.path.isfile(report_path):
        with open(report_path) as f:
            report = json.load(f)
    write_viewer(viewer_path, b, vox, rooms, max_roof_y, report)
    print(f"  wrote {nbt_path}")
    print(f"  wrote {viewer_path}")

    # best-effort copy to the panel blueprint path
    try:
        panel_dir = os.path.join(REPO, "runs", "server", "blueprints", "atlc_gen", "structures")
        os.makedirs(panel_dir, exist_ok=True)
        import shutil
        shutil.copyfile(nbt_path, os.path.join(panel_dir, name + ".blueprint"))
        print(f"  copied to panel path: {panel_dir}/{name}.blueprint")
    except Exception as e:
        print(f"  (panel copy skipped: {e})")
    return nbt_path


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)
    flatten(sys.argv[1])


if __name__ == "__main__":
    main()

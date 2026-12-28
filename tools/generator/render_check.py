#!/usr/bin/env python3
"""Render + measure generated buildings (vision check for the generator loop).

Usage: python3 tools/generator/render_check.py [output/*.building.json ...]
Writes output/<name>.iso.png + output/<name>.top.png and prints a measurement
report: wall thickness distribution, roof height profile / slope, gable-end
fill, stair-skin orientation. Pure PIL (no display needed).
"""
import json, os, sys
from collections import Counter
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from flatten_viewer import build_voxels, parse_blockstate  # noqa: E402

# block -> RGB (properties stripped for lookup)
BASE = {
    "minecraft:oak_planks": (184, 148, 95), "minecraft:spruce_planks": (111, 82, 56),
    "minecraft:cobblestone": (125, 125, 125), "minecraft:stone_bricks": (122, 122, 122),
    "minecraft:bricks": (150, 92, 74), "minecraft:mud_bricks": (143, 111, 86),
    "minecraft:packed_mud": (156, 124, 94), "minecraft:gray_concrete": (142, 142, 142),
    "minecraft:deepslate_tiles": (44, 44, 51), "minecraft:glass_pane": (160, 208, 224),
    "minecraft:cut_copper": (200, 113, 55), "minecraft:exposed_copper": (156, 128, 99),
    "minecraft:terracotta": (152, 94, 66),
    "atlc:wattle_and_daub": (201, 178, 135), "atlc:cob": (160, 130, 88),
    "atlc:daub": (201, 178, 135), "atlc:lath_plaster": (216, 207, 192),
    "atlc:insulation_board": (232, 217, 160), "atlc:gypsum_board": (240, 237, 228),
    "atlc:thatch": (201, 169, 89), "atlc:wood_shingle": (138, 106, 72),
    "atlc:slate_shingle": (74, 85, 96), "atlc:clay_tile": (176, 106, 74),
    "atlc:roof_membrane": (58, 58, 58), "atlc:oak_beam": (154, 120, 72),
    "atlc:steel_beam": (184, 188, 192), "minecraft:oak_log": (107, 81, 48),
    "minecraft:oak_slab": (184, 148, 95), "minecraft:oak_door": (150, 110, 60),
    "minecraft:barrel": (120, 85, 50), "minecraft:campfire": (90, 70, 50),
    "minecraft:chest": (140, 100, 50), "minecraft:composter": (110, 80, 45),
    "minecraft:crafting_table": (130, 95, 55), "minecraft:furnace": (110, 110, 110),
    "minecraft:grindstone": (130, 130, 130), "minecraft:ladder": (150, 115, 65),
    "minecraft:lantern": (250, 200, 100), "minecraft:loom": (140, 105, 60),
    "atlc_core:atlc_growth_house_hut": (150, 60, 190),  # anchor marker
    "atlc_core:atlc_architects_table": (200, 60, 120),  # anchor marker
}
STAIR_COLORS = {  # roof skins render slightly darker so the slope reads
    "minecraft:spruce_stairs": (96, 71, 48), "minecraft:oak_stairs": (160, 128, 82),
    "minecraft:cut_copper_stairs": (176, 99, 48), "minecraft:terracotta_stairs": (133, 82, 58),
    "minecraft:deepslate_tile_stairs": (38, 38, 44), "minecraft:gray_concrete_stairs": (124, 124, 124),
    "minecraft:stone_brick_stairs": (105, 105, 105), "minecraft:bricks_stairs": (130, 80, 64),
    "minecraft:mud_brick_stairs": (124, 96, 75), "minecraft:packed_mud_stairs": (136, 109, 82),
}
DEFAULT = (255, 0, 255)


def color_of(mat):
    base, props = parse_blockstate(mat)
    if "_stairs" in base:
        return STAIR_COLORS.get(base, (200, 60, 60)), props
    return BASE.get(base, DEFAULT), props


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c)


def render_iso(vox, path, scale=14):
    """2:1 isometric, painter order (x+z band, then y)."""
    if not vox:
        return
    xs = [c[0] for c in vox]; ys = [c[1] for c in vox]; zs = [c[2] for c in vox]
    minx, miny, minz = min(xs), min(ys), min(zs)
    maxx, maxy, maxz = max(xs), max(ys), max(zs)
    W = (maxx - minx + maxz - minz + 2) * scale + 40
    H = (maxx - minx + maxz - minz + 2) * scale // 2 + (maxy - miny + 2) * scale + 20
    img = Image.new("RGB", (W, H), (26, 26, 26))
    d = ImageDraw.Draw(img)
    # leftmost projected point is (minx, maxz): keep it >= 20px from the edge
    ox = (maxz - minx) * scale + 20
    oy = (maxy - miny) * scale + 10

    def proj(x, y, z):
        return ((x - z) * scale + ox, (x + z) * scale // 2 - y * scale + oy)

    for (x, y, z), m in sorted(vox.items(), key=lambda kv: (kv[0][0] + kv[0][2], kv[0][1])):
        base, props = color_of(m)
        half = props.get("half", "bottom")
        facing = props.get("facing", "north")
        if "_stairs" in m and half == "bottom":
            # wedge: tall side faces `facing`; downhill top corners drop 0.5
            def off(lx, lz):
                if facing == "north": return 0.0 if lz == 0 else 0.5
                if facing == "south": return 0.5 if lz == 0 else 0.0
                if facing == "east":  return 0.5 if lx == 0 else 0.0
                return 0.0 if lx == 0 else 0.5  # west
            locs = [(0, 0), (1, 0), (1, 1), (0, 1)]
            top3 = [proj(x + lx, y + 1 - off(lx, lz), z + lz) for lx, lz in locs]
            d.polygon(top3, fill=shade(base, 1.0))
            edges = [((0, 0), (1, 0)), ((1, 0), (1, 1)), ((1, 1), (0, 1)), ((0, 1), (0, 0))]
            for (la, lb) in edges:
                ta = y + 1 - off(*la); tb = y + 1 - off(*lb)
                quad = [proj(x + la[0], y, z + la[1]), proj(x + lb[0], y, z + lb[1]),
                        proj(x + lb[0], tb, z + lb[1]), proj(x + la[0], ta, z + la[1])]
                d.polygon(quad, fill=shade(base, 0.7))
            continue
        # full cube (also half=top stairs: sloped underside is barely visible)
        p = [proj(x, y + 1, z), proj(x + 1, y + 1, z), proj(x + 1, y + 1, z + 1), proj(x, y + 1, z + 1)]
        d.polygon(p, fill=shade(base, 1.0))
        p = [proj(x, y, z + 1), proj(x, y + 1, z + 1), proj(x + 1, y + 1, z + 1), proj(x + 1, y, z + 1)]
        d.polygon(p, fill=shade(base, 0.72))
        p = [proj(x + 1, y, z), proj(x + 1, y + 1, z), proj(x + 1, y + 1, z + 1), proj(x + 1, y, z + 1)]
        d.polygon(p, fill=shade(base, 0.55))
    img.save(path)


def render_top(vox, path, scale=10):
    if not vox:
        return
    xs = [c[0] for c in vox]; zs = [c[2] for c in vox]
    minx, minz, maxx, maxz = min(xs), min(zs), max(xs), max(zs)
    img = Image.new("RGB", ((maxx - minx + 1) * scale, (maxz - minz + 1) * scale), (26, 26, 26))
    d = ImageDraw.Draw(img)
    tops = {}
    for (x, y, z), m in vox.items():
        if (x, z) not in tops or y > tops[(x, z)][0]:
            tops[(x, z)] = (y, m)
    for (x, z), (y, m) in tops.items():
        base, _ = color_of(m)
        d.rectangle([(x - minx) * scale, (z - minz) * scale,
                     (x - minx + 1) * scale - 1, (z - minz + 1) * scale - 1], fill=shade(base, 1.0))
    img.save(path)


def measure(vox, rooms, name):
    print(f"--- {name} ---")
    if not vox:
        print("  no voxels"); return
    # wall thickness: horizontal solid runs at mid-height crossing west wall
    runs = []
    for room in rooms:
        ymid = max(1, room["h"] // 2)
        for z in range(room["z0"], room["z0"] + room["d"]):
            x = room["x0"] - 4
            run = 0; lens = []
            while x <= room["x0"] + room["w"] + 3:
                if (x, ymid, z) in vox:
                    run += 1
                elif run:
                    lens.append(run); run = 0
                x += 1
            if run: lens.append(run)
            runs.extend(lens)
    print(f"  horizontal solid-run lengths @mid-height: {dict(sorted(Counter(runs).items()))}")
    # roof profile along the middle row
    xs = [c[0] for c in vox]; zs = [c[2] for c in vox]
    minx, maxx, minz, maxz = min(xs), max(xs), min(zs), max(zs)
    zmid = (minz + maxz) // 2
    prof = []
    for x in range(minx, maxx + 1):
        col = [y for (xx, y, zz) in vox if xx == x and zz == zmid]
        prof.append(max(col) if col else 0)
    diffs = [prof[i + 1] - prof[i] for i in range(len(prof) - 1)]
    up = sum(1 for dd in diffs if dd > 0); down = sum(1 for dd in diffs if dd < 0)
    flat = sum(1 for dd in diffs if dd == 0)
    print(f"  roof profile @z={zmid}: max={max(prof)} steps up/down/flat={up}/{down}/{flat}")
    # stair skins
    stairs = [m for m in vox.values() if "_stairs" in m]
    facings = Counter(parse_blockstate(m)[1].get("facing", "?") for m in stairs)
    print(f"  stair-skin cells: {len(stairs)} facings={dict(facings)}")
    # gable-end hollow check (above wall top, below roof top)
    air_between = solid_between = 0
    for room in rooms:
        for x in (room["x0"] - 1, room["x0"] + room["w"]):
            for z in range(room["z0"] - 1, room["z0"] + room["d"] + 1):
                col = [y for (xx, y, zz) in vox if xx == x and zz == z]
                if not col: continue
                top = max(col)
                for y in range(room["h"] + 1, top):
                    if (x, y, z) in vox: solid_between += 1
                    else: air_between += 1
    if air_between + solid_between:
        print(f"  gable-end zone: {solid_between} filled / {air_between} AIR cells")
    else:
        print("  gable-end zone: n/a (flat roof?)")
    # interior clearance
    interior_solid = interior_total = 0
    for room in rooms:
        for x in range(room["x0"], room["x0"] + room["w"]):
            for z in range(room["z0"], room["z0"] + room["d"]):
                for y in range(1, room["h"] + 1):
                    interior_total += 1
                    if (x, y, z) in vox: interior_solid += 1
    print(f"  interior cells solid: {interior_solid}/{interior_total}")


def main():
    paths = sys.argv[1:]
    if not paths:
        outdir = os.path.join(HERE, "output")
        paths = [os.path.join(outdir, f) for f in sorted(os.listdir(outdir)) if f.endswith(".building.json")]
    for p in paths:
        with open(p) as f:
            b = json.load(f)
        vox, rooms, _ = build_voxels(b)
        name = b["name"]
        outdir = os.path.dirname(p)
        render_iso(vox, os.path.join(outdir, name + ".iso.png"))
        render_top(vox, os.path.join(outdir, name + ".top.png"))
        measure(vox, rooms, name)


if __name__ == "__main__":
    main()

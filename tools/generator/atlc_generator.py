#!/usr/bin/env python3
"""ATLC Spec C graph generator prototype (DEC-030 build order step 2).

Reads a building config JSON (era + room program), generates:
  - room graph (adjacency placement, irregular outlines, mixed heights)
  - face grids (windows/doors/openings + lintels, era-gated)
  - wall assemblies (layered, R/U insulation physics)
  - roof sections (pitch/material, per height group)
  - supports (pillars where span > beam limit)
  - heating zones (demand vs source output, validator rules 11/12)
Validates against validator rules 1,2,4,8,12,13,14,15 (Spec C Addenda 3-5)
and writes a building JSON conforming to specs/json-schemas/ + a report.

Usage: python3 tools/generator/atlc_generator.py <config.json> [--outdir DIR]
Then:  python3 tools/generator/flatten_viewer.py <output/<name>.building.json>
"""
import json, math, os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", ".."))
OUTDIR = os.path.join(HERE, "output")

# ---------------------------------------------------------------- materials
# k = thermal conductivity W/mK (block = 1 m). R per block = 1/k.
# color used by the viewer. roof/floor flags drive flatten + legend.
MATERIALS = {
    "minecraft:oak_planks":      {"k": 0.15, "color": "#b8945f"},
    "minecraft:spruce_planks":   {"k": 0.14, "color": "#6f5238"},
    "minecraft:cobblestone":     {"k": 1.80, "color": "#7d7d7d"},
    "minecraft:stone_bricks":    {"k": 1.70, "color": "#7a7a7a", "stair": "minecraft:stone_brick_stairs"},
    "minecraft:bricks":          {"k": 0.85, "color": "#965c4a", "stair": "minecraft:bricks_stairs"},
    "minecraft:mud_bricks":      {"k": 0.90, "color": "#8f6f56", "stair": "minecraft:mud_brick_stairs"},
    "minecraft:packed_mud":      {"k": 0.90, "color": "#9c7c5e", "stair": "minecraft:packed_mud_stairs"},
    "minecraft:gray_concrete":        {"k": 1.50, "color": "#8e8e8e", "stair": "minecraft:gray_concrete_stairs"},
    "minecraft:deepslate_tiles": {"k": 1.90, "color": "#2c2c33", "stair": "minecraft:deepslate_tile_stairs"},
    "atlc:wattle_and_daub":      {"k": 0.60, "color": "#c9b287"},
    "atlc:cob":                  {"k": 0.85, "color": "#a08258"},
    "atlc:daub":                 {"k": 0.60, "color": "#c9b287"},
    "atlc:lath_plaster":         {"k": 0.50, "color": "#d8cfc0"},
    "atlc:insulation_board":     {"k": 0.04, "color": "#e8d9a0"},
    "atlc:gypsum_board":         {"k": 0.25, "color": "#f0ede4"},
    "minecraft:glass_pane":      {"k": 1.00, "color": "#a0d0e0", "glass": True},
    "atlc:thatch":               {"k": 0.07, "color": "#c9a959", "roof": True, "stair": "minecraft:spruce_stairs"},
    "atlc:wood_shingle":         {"k": 0.15, "color": "#8a6a48", "roof": True, "stair": "minecraft:oak_stairs"},
    "atlc:slate_shingle":        {"k": 2.20, "color": "#4a5560", "roof": True, "stair": "minecraft:deepslate_tile_stairs"},
    "atlc:clay_tile":            {"k": 1.00, "color": "#b06a4a", "roof": True, "stair": "minecraft:terracotta_stairs"},
    "atlc:roof_membrane":        {"k": 0.10, "color": "#3a3a3a", "roof": True},
    "atlc:oak_beam":             {"k": 0.15, "color": "#9a7848", "structural": True},
    "atlc:steel_beam":           {"k": 0.15, "color": "#b8bcc0", "structural": True},
    "minecraft:oak_log":         {"k": 0.18, "color": "#6b5130"},
    # --- steampunk era (Create-inspired palette) + physical stair skins
    "minecraft:cut_copper":      {"k": 3.50, "color": "#c87137", "stair": "minecraft:cut_copper_stairs"},
    "minecraft:exposed_copper":  {"k": 3.20, "color": "#9c8063"},
    "minecraft:oxidized_copper": {"k": 3.00, "color": "#5f9e8f"},
    "minecraft:terracotta":      {"k": 1.00, "color": "#985e42", "stair": "minecraft:terracotta_stairs"},
    # Stair variants used as the angled roof skin (MATERIALS[roof_mat]["stair"]
    # maps a design material to its physical block; roof=True hides them with
    # the roof toggle). facing/half come from the roof slope at flatten time.
    "minecraft:oak_stairs":            {"k": 0.15, "color": "#b8945f", "roof": True},
    "minecraft:spruce_stairs":         {"k": 0.14, "color": "#6f5238", "roof": True},
    "minecraft:cut_copper_stairs":     {"k": 3.50, "color": "#c87137", "roof": True},
    "minecraft:terracotta_stairs":     {"k": 1.00, "color": "#985e42", "roof": True},
    "minecraft:deepslate_tile_stairs": {"k": 1.90, "color": "#2c2c33", "roof": True},
    "minecraft:gray_concrete_stairs":  {"k": 1.50, "color": "#8e8e8e", "roof": True},
    "minecraft:stone_brick_stairs":    {"k": 1.70, "color": "#7a7a7a", "roof": True},
    "minecraft:bricks_stairs":         {"k": 0.85, "color": "#965c4a", "roof": True},
    "minecraft:mud_brick_stairs":      {"k": 0.90, "color": "#8f6f56", "roof": True},
    "minecraft:packed_mud_stairs":     {"k": 0.90, "color": "#9c7c5e", "roof": True},
}

# ---------------------------------------------------------------- eras
ERAS_FLOORS_DEFAULT = {"living": "minecraft:oak_planks", "hall": "minecraft:oak_planks",
                       "bedroom": "minecraft:oak_planks", "workshop": "minecraft:oak_planks",
                       "kitchen": "minecraft:bricks", "storage": "minecraft:packed_mud",
                       "utility": "minecraft:cobblestone"}
ERAS = {
    "medieval": {
        "ach": 1.6,            # air changes/hour (drafty)
        "glass_u": 5.5,        # single pane, drafty
        "heat_src_w": 3500,    # open hearth
        "beam": {"material": "atlc:oak_beam", "span": 5},
        "foundation": "minecraft:cobblestone",
        "chimney": "minecraft:cobblestone",
        "walls": {
            "poor":     [["atlc:cob", 2]],
            "standard": [["atlc:wattle_and_daub", 1]],
            "rich":     [["minecraft:stone_bricks", 1], ["atlc:daub", 1]],
        },
        "windows": {  # (count, width, height) per room type
            "living": [(1, 1, 1)], "bedroom": [(1, 1, 1)], "kitchen": [(1, 1, 1)],
            "hall": [(2, 1, 1)], "workshop": [(1, 1, 1)], "storage": [], "utility": [],
        },
        "floors": {"living": "minecraft:oak_planks", "hall": "minecraft:oak_planks",
                   "bedroom": "minecraft:oak_planks", "workshop": "minecraft:oak_planks",
                   "kitchen": "minecraft:bricks", "storage": "minecraft:packed_mud",
                   "utility": "minecraft:cobblestone"},
    },
    "renaissance": {
        "ach": 1.1, "glass_u": 3.0, "heat_src_w": 4500,
        "beam": {"material": "atlc:oak_beam", "span": 6},
        "foundation": "minecraft:stone_bricks",
        "chimney": "minecraft:stone_bricks",
        "walls": {
            "poor":     [["minecraft:mud_bricks", 1]],
            "standard": [["minecraft:bricks", 1], ["atlc:lath_plaster", 1]],
            "rich":     [["minecraft:bricks", 2], ["atlc:lath_plaster", 1]],
        },
        "windows": {
            "living": [(2, 2, 1)], "bedroom": [(1, 1, 1)], "kitchen": [(1, 1, 1)],
            "hall": [(2, 2, 1)], "workshop": [(1, 1, 1)], "storage": [], "utility": [],
        },
        "floors": ERAS_FLOORS_DEFAULT,
    },
    "modern": {
        "ach": 0.5, "glass_u": 1.2, "heat_src_w": 8000,
        "beam": {"material": "atlc:steel_beam", "span": 14},
        "foundation": "minecraft:gray_concrete",
        "chimney": "minecraft:gray_concrete",
        "walls": {
            "poor":     [["minecraft:gray_concrete", 1]],
            "standard": [["minecraft:gray_concrete", 1], ["atlc:insulation_board", 1], ["atlc:gypsum_board", 1]],
            "rich":     [["minecraft:gray_concrete", 2], ["atlc:insulation_board", 2], ["atlc:gypsum_board", 1]],
        },
        "windows": {
            "living": [(2, 2, 1)], "bedroom": [(1, 2, 1)], "kitchen": [(1, 2, 1)],
            "hall": [(2, 2, 1)], "workshop": [(1, 2, 1)], "storage": [(1, 1, 1)], "utility": [],
        },
        "floors": ERAS_FLOORS_DEFAULT,
    },
    "steampunk": {
        "ach": 0.9, "glass_u": 2.6, "heat_src_w": 6000,
        "beam": {"material": "atlc:steel_beam", "span": 10},
        "foundation": "minecraft:deepslate_tiles",
        "chimney": "minecraft:bricks",
        "walls": {
            "poor":     [["minecraft:exposed_copper", 1]],
            "standard": [["minecraft:cut_copper", 1], ["atlc:insulation_board", 1]],
            "rich":     [["minecraft:cut_copper", 2], ["atlc:insulation_board", 1],
                        ["atlc:gypsum_board", 1]],
        },
        "windows": {
            "living": [(2, 2, 1)], "bedroom": [(1, 2, 1)], "kitchen": [(1, 2, 1)],
            "hall": [(2, 2, 1)], "workshop": [(2, 2, 1)], "storage": [(1, 1, 1)],
            "utility": [],
        },
        "floors": ERAS_FLOORS_DEFAULT,
    },
}
ERAS["renaissance"]["floors"] = ERAS_FLOORS_DEFAULT

PUBLIC = {"living", "hall", "workshop"}
OPEN_SIZE = {"door": (1, 2), "arch": (2, 2), "open": (3, 2)}
SIDE_FULL = {"N": "north", "S": "south", "E": "east", "W": "west"}
OPP_SIDE = {"N": "S", "S": "N", "E": "W", "W": "E"}
DESIGN_DT = 25.0        # winter deltaT placeholder (DEC-020 Serene Seasons tuning)
PITCH_SLOPE = {"flat": 0.0, "shed_12": 0.35, "gable_30": 0.58, "gable_45": 1.0,
               "hip_30": 0.58, "dome": 0.58}


def mat_k(name):
    return MATERIALS.get(name, {}).get("k", 1.0)


def recipe_thickness(era, quality, recipe):
    return sum(t for _, t in recipe)


def shell_of(cfg):
    """Rendered wall shell thickness in blocks — decoupled from the thermal
    assembly. 1 = single-block walls (default, MC-standard); 2 = double-wall
    exterior detail. The layered stack stays in wall_assemblies for R/U
    physics; the future builder attaches it as block data (DEC-032)."""
    return max(1, min(2, int(cfg.get("shell_thickness", 1))))


def room_recipe(cfg, room):
    era = ERAS[cfg["era"]]
    q = cfg.get("wall_quality", "standard")
    return era["walls"][q]


def r_value(recipe):
    return sum(t / mat_k(m) for m, t in recipe)


def u_value(recipe):
    return 1.0 / r_value(recipe)


def insulation_quality(r):
    return min(100, round(100 * math.log1p(r) / math.log1p(30)))


# ---------------------------------------------------------------- placement
def rects_intersect(a, b):
    return a[0] < b[2] and b[0] < a[2] and a[1] < b[3] and b[1] < a[3]


def expand(rect, t):
    return (rect[0] - t, rect[1] - t, rect[2] + t, rect[3] + t)


def room_rect(room):
    return (room["x0"], room["z0"], room["x0"] + room["w"], room["z0"] + room["d"])


def shared_wall_length(rect, rooms, connect_gap=4):
    """Total wall length `rect` would share with any placed room (compactness).

    Two rooms share a wall when they face each other across a small gap
    (<= wall thickness + slack) and their projections overlap by >= 2 blocks
    (the minimum connectable segment)."""
    x0, z0, x1, z1 = rect
    total = 0
    for r in rooms:
        ox0, oz0, ox1, oz1 = room_rect(r)
        ov_x = min(x1, ox1) - max(x0, ox0)
        ov_z = min(z1, oz1) - max(z0, oz0)
        gap_x = max(ox0 - x1, x0 - ox1)   # separation along x (>0 = apart)
        gap_z = max(oz0 - z1, z0 - oz1)   # separation along z
        # facing along x (west/east walls), overlap measured along z
        if 0 <= gap_x <= connect_gap and ov_z >= 2:
            total += ov_z
        # facing along z (north/south walls), overlap measured along x
        if 0 <= gap_z <= connect_gap and ov_x >= 2:
            total += ov_x
    return total


def side_candidates(host, new, side, tp):
    """Candidate (x0, z0) for new room attaching to host's `side`, gap tp."""
    hx0, hz0 = host["x0"], host["z0"]
    hx1, hz1 = hx0 + host["w"], hz0 + host["d"]
    nw, nd = new["w"], new["d"]
    out = []
    if side == "N":
        z0 = hz0 - tp - nd
        cands = set()
        if nw <= host["w"]:
            cands.add((hx0 + (host["w"] - nw) // 2, z0))
            cands.add((hx0, z0)); cands.add((hx1 - nw, z0))
        else:
            for k in range(0, min(nw - 1, 7)):
                cands.add((hx0 - k, z0))
            cands.add((hx0 - (nw - host["w"]) // 2, z0))
        out = list(cands)
    elif side == "S":
        z0 = hz1 + tp
        cands = set()
        if nw <= host["w"]:
            cands.add((hx0 + (host["w"] - nw) // 2, z0))
            cands.add((hx0, z0)); cands.add((hx1 - nw, z0))
        else:
            for k in range(0, min(nw - 1, 7)):
                cands.add((hx0 - k, z0))
            cands.add((hx0 - (nw - host["w"]) // 2, z0))
        out = list(cands)
    elif side == "W":
        x0 = hx0 - tp - nw
        cands = set()
        if nd <= host["d"]:
            cands.add((x0, hz0 + (host["d"] - nd) // 2))
            cands.add((x0, hz0)); cands.add((x0, hz1 - nd))
        else:
            for k in range(0, min(nd - 1, 7)):
                cands.add((x0, hz0 - k))
            cands.add((x0, hz0 - (nd - host["d"]) // 2))
        out = list(cands)
    elif side == "E":
        x0 = hx1 + tp
        cands = set()
        if nd <= host["d"]:
            cands.add((x0, hz0 + (host["d"] - nd) // 2))
            cands.add((x0, hz0)); cands.add((x0, hz1 - nd))
        else:
            for k in range(0, min(nd - 1, 7)):
                cands.add((x0, hz0 - k))
            cands.add((x0, hz0 - (nd - host["d"]) // 2))
        out = list(cands)
    return out


def overlap_1d(a0, a1, b0, b1):
    lo, hi = max(a0, b0), min(a1, b1)
    return (lo, hi) if hi > lo else None


def place_rooms(cfg):
    """Deterministic adjacency placement. Returns rooms with x0/z0 set."""
    prog = cfg["program"]
    rooms = []
    order = sorted(range(len(prog)), key=lambda i: -(prog[i]["w"] * prog[i]["d"]))
    placed_idx = []
    for oi in order:
        p = prog[oi]
        room = {"id": p.get("id") or f"{p['type']}_{oi}", "type": p["type"],
                "w": p["w"], "d": p["d"], "h": p["h"],
                "entry": bool(p.get("entry")), "hearth": bool(p.get("hearth")),
                "open_concept": bool(p.get("open_concept"))}
        t = shell_of(cfg)   # spacing uses the rendered shell, not thermal thickness
        if not placed_idx:
            room["x0"], room["z0"] = 0, 0
        else:
            best = None
            for hi in placed_idx:
                host = rooms[hi]
                tp = max(t, shell_of(cfg))
                for side in ("N", "S", "W", "E"):
                    for x0, z0 in side_candidates(host, room, side, tp):
                        rect = (x0, z0, x0 + room["w"], z0 + room["d"])
                        ok = True
                        for other in rooms:
                            if rects_intersect(rect, expand(room_rect(other), t)):
                                ok = False; break
                        if not ok:
                            continue
                        # Compactness score: prefer placements that share the
                        # most wall with already-placed rooms (nestle into a
                        # cluster), then minimize bbox growth. This avoids the
                        # long "snake" rows a pure bbox-area metric produces.
                        shared = shared_wall_length(rect, rooms)
                        allr = [room_rect(r) for r in rooms] + [rect]
                        bx0 = min(r[0] for r in allr); bz0 = min(r[1] for r in allr)
                        bx1 = max(r[2] for r in allr); bz1 = max(r[3] for r in allr)
                        bw, bh = bx1 - bx0, bz1 - bz0
                        grow = bw * bh
                        # aspect ratio: a square-ish bbox = compact cluster, an
                        # elongated one = a "snake" row. Minimizing it fights rows.
                        aspect = max(bw, bh) / max(1, min(bw, bh))
                        host_area = host["w"] * host["d"]
                        score = (-shared, round(aspect, 2), grow, -host_area,
                                 abs(x0 - host["x0"]) + abs(z0 - host["z0"]))
                        if best is None or score < best[0]:
                            best = (score, x0, z0)
            if best is None:
                raise RuntimeError(f"cannot place room {room['id']} — plot exhausted")
            room["x0"], room["z0"] = best[1], best[2]
        rooms.append(room)
        placed_idx.append(len(rooms) - 1)
    return rooms


def find_connections(cfg, rooms):
    """Detect shared-wall segments between rooms (post-placement, robust to L-shapes)."""
    conns = []
    for i, a in enumerate(rooms):
        for b in rooms[i + 1:]:
            ra, rb = room_rect(a), room_rect(b)
            # a south of b? (b.z1 + gap == a.z0)
            for (top, bot) in ((a, b), (b, a)):
                gap = top["z0"] - (bot["z0"] + bot["d"])
                if 1 <= gap <= 3:
                    ov = overlap_1d(bot["x0"], bot["x0"] + bot["w"], top["x0"], top["x0"] + top["w"])
                    if ov and ov[1] - ov[0] >= 2:
                        conns.append({"a": bot["id"], "b": top["id"], "axis": "z",
                                      "segment": list(ov), "gap": gap,
                                      "side_of_a": "N" if top is a else "S"})
                gap = top["x0"] - (bot["x0"] + bot["w"])
                if 1 <= gap <= 3:
                    ov = overlap_1d(bot["z0"], bot["z0"] + bot["d"], top["z0"], top["z0"] + top["d"])
                    if ov and ov[1] - ov[0] >= 2:
                        conns.append({"a": bot["id"], "b": top["id"], "axis": "x",
                                      "segment": list(ov), "gap": gap,
                                      "side_of_a": "E" if top is a else "W"})
    # dedupe by pair
    seen = set()
    out = []
    for c in conns:
        key = tuple(sorted((c["a"], c["b"])))
        if key in seen:
            continue
        seen.add(key)
        out.append(c)
    return out


def connection_type(a, b):
    if a["open_concept"] or b["open_concept"]:
        return "open"
    if a["type"] in PUBLIC and b["type"] in PUBLIC:
        return "arch"
    return "door"


# ---------------------------------------------------------------- generation
def generate(cfg):
    rooms = place_rooms(cfg)
    by_id = {r["id"]: r for r in rooms}
    era = ERAS[cfg["era"]]
    conns = find_connections(cfg, rooms)
    notes = []

    # --- connections: type + opening element + downgrade if segment too narrow
    for c in conns:
        a, b = by_id[c["a"]], by_id[c["b"]]
        ctype = connection_type(a, b)
        ow, oh = OPEN_SIZE[ctype]
        seg_len = c["segment"][1] - c["segment"][0]
        while ow > seg_len:
            ctype = "arch" if ow > 2 else "door"
            ow, oh = OPEN_SIZE[ctype]
            notes.append(f"{a['id']}<->{b['id']}: opening downgraded to {ctype} (segment {seg_len})")
        c["type"] = ctype
        c["ow"], c["oh"] = ow, oh
        # opening center in global coords along the shared axis
        c["center"] = (c["segment"][0] + c["segment"][1]) // 2

    # --- exterior walls + entry door
    entry_room = next((r for r in rooms if r["entry"]), None)
    if entry_room is None and rooms:
        entry_room = rooms[0]
        entry_room["entry"] = True
        notes.append("no entry flagged — first room used as entry")
    conn_sides = {}  # (room_id, side) -> conn
    for c in conns:
        conn_sides[(c["a"], c.get("side_of_a"))] = c
        other = c["b"] if c["a"] == c["a"] else c["a"]
        opp = {"N": "S", "S": "N", "E": "W", "W": "E"}[c.get("side_of_a", "N")]
        conn_sides[(other, opp)] = c

    def exterior_sides(room):
        sides = []
        for side in ("N", "S", "E", "W"):
            if (room["id"], side) not in conn_sides:
                sides.append(side)
        return sides

    # entry door on the longest exterior side (prefer S)
    esides = exterior_sides(entry_room)
    if esides:
        prefer = {"S": 0, "E": 1, "W": 1, "N": 2}
        door_side = sorted(esides, key=lambda s: (prefer[s], -(entry_room["w"] if s in "NS" else entry_room["d"])))[0]
    else:
        door_side = None  # fully enclosed (invalid, validator will flag)

    # --- face grids + wall assemblies + roofs + supports
    face_grids, assemblies, roofs, supports = [], [], [], []
    room_stats = {}
    for room in rooms:
        recipe = room_recipe(cfg, room)
        R = r_value(recipe)
        U = u_value(recipe)
        thick = recipe_thickness(cfg["era"], cfg.get("wall_quality", "standard"), recipe)
        quality = insulation_quality(R)
        grid_h = room["h"]
        assemblies.append({
            "wall_id": f"{room['id']}:assembly",
            "layers": [{"material": m, "thickness": t, "thermal_conductivity": mat_k(m),
                        "structural": True} for m, t in recipe],
            "face_grids": [f"{room['id']}:{s}" for s in ("N", "S", "E", "W")],
            "computed": {"total_thickness": thick, "r_value": round(R, 2),
                         "u_value": round(U, 3), "insulation_quality": quality},
        })

        # windows per era/type
        wins_spec = era["windows"].get(room["type"], [])
        count, ww, wh = wins_spec[0] if wins_spec else (0, 0, 0)
        win_elems = []
        ext = exterior_sides(room)
        if count > 0 and ext:
            # pick exterior walls: distribute count across them
            lengths = {s: (room["w"] if s in "NS" else room["d"]) for s in ext}
            per_wall = {}
            remaining = count
            for s in sorted(ext, key=lambda s: -lengths[s]):
                fit = 0
                # k windows of width ww need k*ww + (k-1) spacing, within length-2 margin
                while fit < remaining and (fit + 1) * ww + fit <= lengths[s] - 2:
                    fit += 1
                if fit == 0 and remaining > 0 and ww <= lengths[s]:
                    fit = 1  # tight fit at wall edge (valid, less pretty)
                per_wall[s] = min(fit, remaining)
                remaining -= per_wall[s]
                if remaining <= 0:
                    break
            for s, k in per_wall.items():
                if k <= 0:
                    continue
                length = lengths[s]
                if k == 1:
                    xs = [(length - ww) // 2]
                else:
                    step = (length - 2 - ww) / (k - 1)
                    xs = [round(1 + i * step) for i in range(k)]
                for x in xs:
                    win_elems.append({"side": s, "x": x, "y": 0, "w": ww, "h": wh})
                    if room["h"] >= 5 and room["type"] in ("living", "hall"):
                        win_elems.append({"side": s, "x": x, "y": 2, "w": ww, "h": wh})
                        notes.append(f"{room['id']}: stacked window row (h={room['h']} >= 5)")
            if sum(per_wall.values()) < count:
                notes.append(f"{room['id']}: windows reduced {count}->{sum(per_wall.values())} to fit walls")

        # build the 4 face grids
        for side in ("N", "S", "E", "W"):
            gw = room["w"] if side in "NS" else room["d"]
            elems = []
            # windows on this side
            for we in [w for w in win_elems if w["side"] == side]:
                elems.append({"type": "window", "x": we["x"], "y": we["y"],
                              "width_blocks": we["w"], "height_blocks": we["h"],
                              "material": "minecraft:glass_pane"})
                if we["w"] >= 2:  # rule 14: lintel over wide openings
                    elems.append({"type": "lintel", "x": we["x"], "y": we["y"] + we["h"],
                                  "width_blocks": we["w"], "height_blocks": 1,
                                  "material": era["beam"]["material"],
                                  "requires_lintel": False})
            # connection opening on this side
            c = conn_sides.get((room["id"], side))
            if c:
                other = by_id[c["b"]] if c["a"] == room["id"] else by_id[c["a"]]
                if c["axis"] == "z":
                    gx = c["center"] - room["x0"] - c["ow"] // 2
                else:
                    gx = c["center"] - room["z0"] - c["ow"] // 2
                gx = max(0, min(gw - c["ow"], gx))
                elems.append({"type": "door", "x": gx, "y": 0,
                              "width_blocks": c["ow"], "height_blocks": c["oh"],
                              "material": "minecraft:oak_planks", "opening": c["type"]})
                if c["ow"] >= 2:
                    elems.append({"type": "lintel", "x": gx, "y": c["oh"],
                                  "width_blocks": c["ow"], "height_blocks": 1,
                                  "material": era["beam"]["material"], "requires_lintel": False})
            # entry door
            if room is entry_room and side == door_side and not c:
                gx = max(0, (gw - 1) // 2)
                elems.append({"type": "door", "x": gx, "y": 0, "width_blocks": 1,
                              "height_blocks": 2, "material": "minecraft:oak_planks",
                              "opening": "entry"})
            face_grids.append({"wall_id": f"{room['id']}:{side}", "width": gw,
                               "height": grid_h, "elements": elems})

        # supports: span check (rule 13)
        span = max(room["w"], room["d"])
        beam_span = era["beam"]["span"]
        if span > beam_span:
            n_div = math.ceil(span / beam_span)
            axis = "x" if room["w"] >= room["d"] else "z"
            for i in range(1, n_div):
                if axis == "x":
                    px = room["x0"] + round(i * room["w"] / n_div)
                    pz = room["z0"] + room["d"] // 2
                else:
                    px = room["x0"] + room["w"] // 2
                    pz = room["z0"] + round(i * room["d"] / n_div)
                supports.append({
                    "support_id": f"{room['id']}_pillar_{i}", "type": "pillar",
                    "material": era["beam"]["material"], "span": span, "load_capacity": 1200,
                    "quality_factor": 1.0,
                    "position": {"x": px, "y": 0, "z": pz, "orientation": "vertical"},
                    "occupies_slot": True,
                })
                # pillars live in the supports schema, not on face grids

        room_stats[room["id"]] = {"volume": room["w"] * room["d"] * room["h"],
                                  "r_value": round(R, 2), "u_value": round(U, 3),
                                  "insulation_quality": quality}

    # --- roofs: one section per distinct height group
    height_groups = {}
    for room in rooms:
        height_groups.setdefault(room["h"], []).append(room["id"])
    roof_cfg = cfg.get("roof", {})
    for h, members in sorted(height_groups.items()):
        rmat = roof_cfg.get("material", "atlc:thatch" if cfg["era"] == "medieval"
                             else "atlc:slate_shingle" if cfg["era"] == "renaissance"
                             else "minecraft:gray_concrete")
        pitch = roof_cfg.get("pitch", "gable_45" if h <= 4 else "gable_30")
        roofs.append({
            "roof_id": f"roof_h{h}",
            "pitch": pitch,
            "material": rmat,
            "stair_material": roof_cfg.get("stair_material") or MATERIALS.get(rmat, {}).get("stair"),
            "insulation_layer": None,
            "drainage": "none" if cfg["era"] == "medieval" else "gutters",
            # DEC-033: pitched roofs get a 1-block eave overhang past the wall
            # (the MineColonies signature); flat/modern roofs stay flush.
            "overhang": 0 if pitch == "flat" else 1,
            "connects_to_rooms": members,
        })

    # --- heating zones (rule 12): connected via ANY interior connection
    parent = {r["id"]: r["id"] for r in rooms}
    def find(x):
        while parent[x] != x:
            parent[x] = parent[parent[x]]; x = parent[x]
        return x
    def union(x, y):
        rx, ry = find(x), find(y)
        if rx != ry:
            parent[rx] = ry
    for c in conns:
        union(c["a"], c["b"])
    zones = {}
    for r in rooms:
        zones.setdefault(find(r["id"]), []).append(r["id"])

    zone_list = []
    for zi, (zid, members) in enumerate(sorted(zones.items())):
        demand = 0.0
        breakdown = []
        for rid in members:
            room = by_id[rid]
            st = room_stats[rid]
            ext = exterior_sides(room)
            a_total = sum((room["w"] if s in "NS" else room["d"]) * room["h"] for s in ext)
            a_win = 0
            for fg in face_grids:
                if fg["wall_id"].startswith(rid + ":"):
                    for e in fg["elements"]:
                        if e["type"] == "window":
                            a_win += e["width_blocks"] * e["height_blocks"]
            a_opaque = max(0, a_total - a_win)
            q_env = (st["u_value"] * a_opaque + era["glass_u"] * a_win) * DESIGN_DT
            q_vent = 0.335 * era["ach"] * st["volume"] * DESIGN_DT
            demand += q_env + q_vent
            breakdown.append({"room": rid, "envelope_w": round(q_env), "ventilation_w": round(q_vent),
                              "exterior_wall_area": a_total, "window_area": a_win})
        supply = sum(era["heat_src_w"] for rid in members if by_id[rid]["hearth"])
        zone_list.append({
            "zone_id": f"zone_{zi}", "room_ids": members,
            "heat_source_w": supply, "demand_w": round(demand),
            "status": "ok" if supply >= demand else "underheated",
            "ratio": round(supply / demand, 2) if demand else None,
            "breakdown": breakdown,
        })

    # --- building JSON
    building = {
        "schema_version": "0.1",
        "name": cfg["name"], "era": cfg["era"], "seed": cfg.get("seed", 1),
        "wall_quality": cfg.get("wall_quality", "standard"),
        "shell_thickness": shell_of(cfg),
        "rooms": [{
            "id": r["id"], "name": r["id"].replace("_", " ").title(), "room_type": r["type"],
            "dimensions": {"width": r["w"], "depth": r["d"], "height": r["h"]},
            "connections": [{"to_room": (c["b"] if c["a"] == r["id"] else c["a"]),
                             "connection_type": c["type"],
                             "position": SIDE_FULL[c.get("side_of_a", "N") if c["a"] == r["id"]
                                                   else OPP_SIDE[c.get("side_of_a", "N")]],
                             "open_concept": c["type"] == "open"}
                            for c in conns if r["id"] in (c["a"], c["b"])],
            "flooring": {"material": era["floors"].get(r["type"], "minecraft:oak_planks"),
                         "coverings": []},
            "furniture": [],
            "heat_zone_id": next((z["zone_id"] for z in zone_list if r["id"] in z["room_ids"]), None),
            "comfort_requirements": {"min_temperature": 18, "max_temperature": 26,
                                     "min_light": 8, "furniture_quality_min": 0},
            "_placement": {"x0": r["x0"], "z0": r["z0"], "hearth": r["hearth"],
                           "entry": r["entry"]},
        } for r in rooms],
        "face_grids": face_grids,
        "wall_assemblies": assemblies,
        "roofs": roofs,
        "supports": supports,
        "zones": zone_list,
        "connections": [{"a": c["a"], "b": c["b"], "type": c["type"], "axis": c["axis"],
                         "segment": c["segment"], "gap": c["gap"], "center": c["center"],
                         "ow": c["ow"], "oh": c["oh"], "side_of_a": c.get("side_of_a")}
                        for c in conns],
        "notes": notes,
    }

    report = validate(building, cfg)
    return building, report


# ---------------------------------------------------------------- validation
def validate(b, cfg):
    errors, warnings = [], []
    era = ERAS[b["era"]]
    rooms = {r["id"]: r for r in b["rooms"]}

    # rule 1: entry exists
    entry = [r for r in b["rooms"] if r["_placement"]["entry"]]
    if not entry:
        errors.append("R1: no entry room")
    else:
        has_door = any(e.get("opening") == "entry"
                       for fg in b["face_grids"] if fg["wall_id"].startswith(entry[0]["id"] + ":")
                       for e in fg["elements"])
        if not has_door:
            errors.append("R1: entry room has no exterior door")

    # rule 2: connectivity from entry
    adj = {rid: set() for rid in rooms}
    for c in b["connections"]:
        adj[c["a"]].add(c["b"]); adj[c["b"]].add(c["a"])
    if entry:
        seen = set(); stack = [entry[0]["id"]]
        while stack:
            x = stack.pop()
            if x in seen:
                continue
            seen.add(x); stack.extend(adj[x] - seen)
        unreachable = set(rooms) - seen
        if unreachable:
            errors.append(f"R2: unreachable rooms: {sorted(unreachable)}")

    # rule 8: no sealed habitation
    for r in b["rooms"]:
        if r["room_type"] in ("living", "hall", "bedroom", "workshop"):
            has_win = any(e["type"] == "window" for fg in b["face_grids"]
                          if fg["wall_id"].startswith(r["id"] + ":") for e in fg["elements"])
            if not has_win:
                warnings.append(f"R8: {r['id']} ({r['room_type']}) has no window")

    # rule 14: lintels over wide openings
    for fg in b["face_grids"]:
        lintels = {(e["x"], e["y"]) for e in fg["elements"] if e["type"] == "lintel"}
        for e in fg["elements"]:
            if e["type"] in ("window", "door") and e.get("width_blocks", 1) >= 2:
                if (e["x"], e["y"] + e["height_blocks"]) not in lintels:
                    errors.append(f"R14: {fg['wall_id']}: opening at ({e['x']},{e['y']}) w={e['width_blocks']} missing lintel")

    # rule 15: slot capacity — elements within grid bounds, no overlap
    for fg in b["face_grids"]:
        occupied = {}
        for e in fg["elements"]:
            for dx in range(e.get("width_blocks", 1)):
                for dy in range(e.get("height_blocks", 1)):
                    x, y = e["x"] + dx, e["y"] + dy
                    if not (0 <= x < fg["width"] and 0 <= y < fg["height"]):
                        errors.append(f"R15: {fg['wall_id']}: element {e['type']} at ({x},{y}) out of bounds")
                    if (x, y) in occupied:
                        warnings.append(f"R15: {fg['wall_id']}: {e['type']} overlaps {occupied[(x,y)]}")
                    occupied[(x, y)] = e["type"]

    # rule 13: span supports
    for r in b["rooms"]:
        span = max(r["dimensions"]["width"], r["dimensions"]["depth"])
        if span > era["beam"]["span"]:
            need = math.ceil(span / era["beam"]["span"]) - 1
            have = sum(1 for s in b["supports"] if s["support_id"].startswith(r["id"]))
            if have < need:
                errors.append(f"R13: {r['id']} span {span} > {era['beam']['span']} needs {need} pillar(s), has {have}")

    # rule 12: heat demand vs zone output
    for z in b["zones"]:
        if z["status"] != "ok":
            warnings.append(f"R12: {z['zone_id']} underheated: demand {z['demand_w']}W > source {z['heat_source_w']}W")
        if z["heat_source_w"] == 0:
            warnings.append(f"R4: {z['zone_id']} has no heat source room")

    return {"errors": errors, "warnings": warnings,
            "status": "PASS" if not errors else "FAIL",
            "rooms": len(b["rooms"]), "connections": len(b["connections"]),
            "zones": len(b["zones"]), "supports": len(b["supports"]),
            "era": b["era"], "wall_quality": b["wall_quality"]}


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)
    cfg_path = sys.argv[1]
    with open(cfg_path) as f:
        cfg = json.load(f)
    os.makedirs(OUTDIR, exist_ok=True)
    building, report = generate(cfg)
    out_json = os.path.join(OUTDIR, cfg["name"] + ".building.json")
    out_report = os.path.join(OUTDIR, cfg["name"] + ".report.json")
    with open(out_json, "w") as f:
        json.dump(building, f, indent=2)
    with open(out_report, "w") as f:
        json.dump(report, f, indent=2)
    print(f"=== {cfg['name']} ({report['status']}) ===")
    print(f"rooms={report['rooms']} connections={report['connections']} zones={report['zones']} supports={report['supports']}")
    for e in report["errors"]:
        print("  ERROR:", e)
    for w in report["warnings"]:
        print("  warn:", w)
    for n in building.get("notes", []):
        print("  note:", n)
    for z in building["zones"]:
        print(f"  zone {z['zone_id']}: demand {z['demand_w']}W vs source {z['heat_source_w']}W -> {z['status']}")
    print(f"wrote {out_json}")
    print(f"wrote {out_report}")


if __name__ == "__main__":
    main()

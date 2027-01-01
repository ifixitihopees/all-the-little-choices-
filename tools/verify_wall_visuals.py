#!/usr/bin/env python3
"""Verify (and preview) the composite-wall layered visuals WITHOUT a Minecraft client.

Why this exists: the visuals are plain blockstate + element models, and their correctness
lives entirely in *which edge of which face a strata band lands on*. That is invisible in
a JSON diff and cannot be proven by a server-side lab (the server never bakes a model).
The 2026-12-30 "I can't see the layers" round proved the gap: the strata were drawn on the
wrong axis on the cut ends, and nothing in the repo could have told us.

This script mirrors the vanilla baker:

* ``FaceInfo``     — the 4 corner vertices of each cube face, in model space (16³, y up,
                    +x east, +z south), read out of the 1.21.1 decompiled
                    ``net.minecraft.client.renderer.FaceInfo``.
* ``BlockFaceUV``  — how an element face's ``uv`` + ``rotation`` map those corners onto the
                    texture, read out of ``net.minecraft.client.renderer.block.model.BlockFaceUV``
                    (getU/getV/getShiftedIndex).
* blockstate ``y`` — the model-space Y rotation applied per variant (north→east for 90,
                    the same convention vanilla directional blocks use).

With that, for every generated model and every blockstate variant we can answer, in world
terms: **on each face, which world edge does the cladding band (texture v < 3) touch?**

Expected (and asserted):
  * the face the blockstate points at (`facing`) is the OUTER face — the vanilla material
    texture, i.e. the real cladding;
  * the opposite face is the INNER face (interior plaster);
  * the 4 remaining faces are the cross-section, and the cladding band must sit on the
    OUTER side of the block — so at a wall corner the top face, both end faces and the
    cladding face all agree on which side is outside.

It also writes a PNG "unfolded box" preview per material to
``tools/generator/output/wall_preview_*.png`` so a human can eyeball the same thing.

Run from the repo root:  python3 tools/verify_wall_visuals.py [--preview]
"""

import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "atlc_core")
TEX_DIR = os.path.join(ASSETS, "textures", "block")
MODEL_DIR = os.path.join(ASSETS, "models", "block")
BLOCKSTATE = os.path.join(ASSETS, "blockstates", "composite_wall.json")
OUT_DIR = os.path.join(ROOT, "tools", "generator", "output")

# --------------------------------------------------------------------------- vanilla math

# net.minecraft.client.renderer.FaceInfo — vertex order per face, model space, 0..16.
# (MIN_X=west, MAX_X=east, MIN_Y=down, MAX_Y=up, MIN_Z=north, MAX_Z=south)
FACE_VERTICES = {
    "down":  [(0, 0, 16), (0, 0, 0), (16, 0, 0), (16, 0, 16)],
    "up":    [(0, 16, 0), (0, 16, 16), (16, 16, 16), (16, 16, 0)],
    "north": [(16, 16, 0), (16, 0, 0), (0, 0, 0), (0, 16, 0)],
    "south": [(0, 16, 16), (0, 0, 16), (16, 0, 16), (16, 16, 16)],
    "west":  [(0, 16, 0), (0, 0, 0), (0, 0, 16), (0, 16, 16)],
    "east":  [(16, 16, 16), (16, 0, 16), (16, 0, 0), (16, 16, 0)],
}


def face_uv(uv, rotation, index):
    """BlockFaceUV.getU/getV/getShiftedIndex for vertex ``index``."""
    u0, v0, u1, v1 = uv
    shift = (index + rotation // 90) % 4
    u = u1 if shift in (2, 3) else u0
    v = v1 if shift in (1, 2) else v0
    return u, v


def rotate_y(vertex, steps):
    """Blockstate ``y`` rotation in 90-degree steps: north -> east for one step."""
    x, y, z = vertex
    for _ in range(steps % 4):
        x, z = 16 - z, x
    return x, y, z


def directions_rotated(facing):
    """The world direction a model-space direction ends up on for blockstate facing=``facing``."""
    steps = {"north": 0, "east": 1, "south": 2, "west": 3}[facing]
    return steps


# --------------------------------------------------------------------------- baking

def bake_model(model, facing):
    """Bake one variant to world-space quads: {world_face: [(u, v, (x, y, z)), ...]}."""
    steps = directions_rotated(facing)
    face_map = {"north": "north", "east": "east", "south": "south", "west": "west"}
    quads = {}
    for element in model["elements"]:
        for face_name, face in element["faces"].items():
            uv = face.get("uv", [0, 0, 16, 16])
            rotation = face.get("rotation", 0)
            corners = []
            for i, vertex in enumerate(FACE_VERTICES[face_name]):
                world = rotate_y(vertex, steps)
                corners.append((face_uv(uv, rotation, i), world))
            world_face = rotate_face_name(face_name, steps)
            quads[world_face] = {
                "texture": face["texture"],
                "corners": corners,
            }
    return quads


def rotate_face_name(face_name, steps):
    order = ["north", "east", "south", "west"]
    if face_name in order:
        return order[(order.index(face_name) + steps) % 4]
    return face_name  # up/down are invariant under a Y rotation


# --------------------------------------------------------------------------- checks

CLADDING_ROWS = 3  # rows 0..2 of the section texture are the cladding band


def cladding_edge(quad):
    """Which world edge of the block the cladding band sits on ('north', 'up', ...).

    The section texture is 16 rows; rows 0..CLADDING_ROWS-1 are cladding. A corner whose
    v is inside that band is painted as cladding, so the band's position in block space is
    the mean position of those corners — asked only along the two axes the face actually
    spans (the third is the face's own plane, where every corner is pinned).
    """
    cladding = [pos for (uv, pos) in quad["corners"] if uv[1] < CLADDING_ROWS]
    if not cladding:
        return None
    spans = []
    for axis in range(3):
        lo = min(pos[axis] for (_uv, pos) in quad["corners"])
        hi = max(pos[axis] for (_uv, pos) in quad["corners"])
        if hi > lo:
            spans.append(axis)
    if len(spans) != 2:
        return None
    mean = [sum(p[axis] for p in cladding) / len(cladding) for axis in range(3)]
    names = {0: ("west", "east"), 1: ("down", "up"), 2: ("north", "south")}
    for axis in spans:
        if mean[axis] < 4:
            return names[axis][0]
        if mean[axis] > 12:
            return names[axis][1]
    return None  # band spans the whole face: not a distinct edge


OPPOSITE = {"north": "south", "south": "north", "east": "west", "west": "east",
            "up": "down", "down": "up"}


def check_variant(model_path, facing, material):
    """Return a list of problem strings for one (model, facing) pair."""
    with open(model_path) as handle:
        model = json.load(handle)
    quads = bake_model(model, facing)
    problems = []

    outer_face = facing
    inner_face = OPPOSITE[facing]

    for world_face, quad in quads.items():
        tex = quad["texture"]
        if world_face == outer_face:
            if tex != "#outer":
                problems.append(f"outer face {world_face} uses {tex}, expected #outer")
        elif world_face == inner_face:
            if tex != "#inner":
                problems.append(f"inner face {world_face} uses {tex}, expected #inner")
        else:
            if tex != "#section":
                problems.append(f"section face {world_face} uses {tex}, expected #section")
                continue
            edge = cladding_edge(quad)
            if edge != outer_face:
                problems.append(
                    f"section face {world_face}: cladding band touches '{edge}', "
                    f"expected the outer side '{outer_face}'")
    return problems


# --------------------------------------------------------------------------- preview

def load_png(path):
    from PIL import Image
    return Image.open(path).convert("RGBA")


def resolve_texture(model, texture_ref):
    name = model["textures"][texture_ref.lstrip("#")]
    if ":" in name:
        namespace, path = name.split(":", 1)
    else:
        namespace, path = "minecraft", name
    if namespace == "atlc_core":
        return os.path.join(TEX_DIR, os.path.basename(path) + ".png")
    return None  # vanilla textures are not unpacked here


def solve_affine(points, values):
    """Solve u = a*sx + b*sy + c (same shape) through three (sx, sy) points."""
    (x0, y0), (x1, y1), (x2, y2) = points
    det = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
    if abs(det) < 1e-9:
        return None
    v0, v1, v2 = values
    a = ((v1 - v0) * (y2 - y0) - (v2 - v0) * (y1 - y0)) / det
    b = ((v2 - v0) * (x1 - x0) - (v1 - v0) * (x2 - x0)) / det
    c = v0 - a * x0 - b * y0
    return a, b, c


# Where each face's world corner lands on a 16x16 cell in a proper cube net that unfolds the
# block so the viewer always looks at the face from OUTSIDE. The net is laid out so that
# adjacency in the picture is adjacency on the block — which is the whole point: at the
# corner the strata must line up across the fold.
#
#        [up]
# [east][north][west]
#       [down]
#       [south]   (unfolded last, so it ends up upside down — it is the plaster face)
FACE_SCREEN = {
    # viewer north of the block looking south: right = west
    "north": lambda x, y, z: (16 - x, 16 - y),
    # unfolded off the far side of the down face: rotated 180 from its upright view
    "south": lambda x, y, z: (16 - x, y),
    # viewer east looking west: right = north
    "east": lambda x, y, z: (16 - z, 16 - y),
    # viewer west looking east: right = south
    "west": lambda x, y, z: (z, 16 - y),
    # unfolded up off the north face: 180 rotation of the map view, north edge at the bottom
    "up": lambda x, y, z: (16 - x, 16 - z),
    # unfolded down off the north face: north edge at the top, viewed from underneath
    "down": lambda x, y, z: (16 - x, z),
}

NET_SLOTS = {"up": (1, 0), "east": (0, 1), "north": (1, 1), "west": (2, 1),
             "down": (1, 2), "south": (1, 3)}


def write_preview(material, facing="north"):
    """Unfolded cube-net preview of one blockstate variant, as seen from outside.

    Each face is painted by sampling its texture through the *same* corner UVs the vanilla
    baker uses (FaceInfo vertex order + BlockFaceUV rotation + blockstate Y rotation), so
    the strata you see here are the strata a client bakes. Vanilla textures (the cladding
    face) are not unpacked in this tree, so that face shows a labelled swatch instead.

    Reading the net for the default (facing=north) variant: the cladding face is the grey
    "clad" cell, the plaster face is the white grid, and the cross-section on the top and
    both end faces should all put the cladding band on the same side — the cladding side.
    """
    from PIL import Image, ImageDraw

    model_path = os.path.join(MODEL_DIR, f"composite_wall_{material}.json")
    with open(model_path) as handle:
        model = json.load(handle)
    quads = bake_model(model, facing)

    cell = 16
    canvas = Image.new("RGBA", (cell * 3, cell * 4), (24, 24, 28, 255))

    for face, (grid_x, grid_y) in NET_SLOTS.items():
        quad = quads[face]
        tex_path = resolve_texture(model, quad["texture"])
        if tex_path is None:
            tex = Image.new("RGBA", (16, 16), (110, 110, 122, 255))
            ImageDraw.Draw(tex).text((0, 4), "clad", fill=(245, 245, 245, 255))
        else:
            tex = load_png(tex_path)

        corners = quad["corners"]
        screen = [FACE_SCREEN[face](pos[0], pos[1], pos[2]) for (_uv, pos) in corners]
        us = [uv[0] for (uv, _pos) in corners]
        vs = [uv[1] for (uv, _pos) in corners]

        # solve_affine gives screen_xy -> (u or v) directly, which is the direction PIL's
        # AFFINE transform wants (output pixel -> input texture coordinate).
        u_map = solve_affine(screen[:3], us[:3])
        v_map = solve_affine(screen[:3], vs[:3])
        if u_map is None or v_map is None:
            continue
        data = (u_map[0], u_map[1], u_map[2], v_map[0], v_map[1], v_map[2])
        face_img = tex.transform((16, 16), Image.AFFINE, data, resample=Image.NEAREST)
        canvas.paste(face_img, (grid_x * cell, grid_y * cell))

    canvas = canvas.resize((canvas.width * 4, canvas.height * 4), Image.NEAREST)
    os.makedirs(OUT_DIR, exist_ok=True)
    out = os.path.join(OUT_DIR, f"wall_preview_{material}.png")
    canvas.save(out)
    return out


# --------------------------------------------------------------------------- main

def main():
    preview = "--preview" in sys.argv
    with open(BLOCKSTATE) as handle:
        variants = json.load(handle)["variants"]

    checked = 0
    failures = []

    # (model, facing) is what matters — one entry per blockstate variant.
    seen = set()
    for key, entry in variants.items():
        props = dict(part.split("=") for part in key.split(","))
        facing = props["facing"]
        material = props["exterior"]
        model_id = entry["model"].split(":", 1)[1]
        model_path = os.path.join(MODEL_DIR, os.path.basename(model_id) + ".json")
        if not os.path.exists(model_path):
            failures.append(f"{key}: model file missing: {model_path}")
            continue
        # sanity: the blockstate's own y rotation must match our table
        expected_y = directions_rotated(facing) * 90
        actual_y = entry.get("y", 0)
        if actual_y != expected_y:
            failures.append(f"{key}: blockstate y={actual_y}, expected {expected_y}")
        problems = check_variant(model_path, facing, material)
        checked += 1
        for problem in problems:
            failures.append(f"{key}: {problem}")
        if preview and (model_id, facing) not in seen:
            seen.add((model_id, facing))

    print(f"checked {checked} blockstate variants")
    if failures:
        print(f"FAILED — {len(failures)} problem(s):")
        for problem in failures[:40]:
            print("  x " + problem)
        if len(failures) > 40:
            print(f"  ... and {len(failures) - 40} more")
    else:
        print("PASS — every variant: cladding face = outer, opposite = plaster,")
        print("        and every section face puts the cladding band on the outer side")

    if preview:
        # The three assemblies the Showcase Yard builds, plus the unstamped fallback.
        for material in ("gray_concrete", "bricks", "mud_bricks", "default"):
            out = write_preview(material)
            print("preview -> " + out)

    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())

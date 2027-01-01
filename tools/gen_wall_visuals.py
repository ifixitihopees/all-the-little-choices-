#!/usr/bin/env python3
"""Generate the layered composite-wall visual assets.

Phase 3D Stage 4 / DEC-053 committed follow-on (1): the composite wall used to render via
``cube_all`` — one texture on all six faces — so a wall run looked like a solid coloured
block and the layer stack existed only inside the BlockEntity. That is exactly the
"the walls are still a solid block" report.

These assets make the stack VISIBLE without adding geometry:

* the face normal to the wall plane shows **cladding** (outer) — the real vanilla texture of
  the outermost layer's material, so a cobblestone-cored wall reads as cobblestone;
* the opposite face shows **interior finish** (plaster board with seams);
* the four remaining faces show a **cross-section strip** — cladding / framing / insulation /
  framing / interior. Those faces are hidden by neighbouring blocks inside a run, so they only
  appear at wall ends, corners and the top course: "until the corner then you only should see
  the outside".

A ``facing`` blockstate property picks which axis is the wall plane. Rather than emit a model
per (facing x exterior), one base model per exterior is emitted with outer-on-north /
inner-on-south, and the blockstate applies a Y rotation per facing — the same trick vanilla
directional blocks use. That keeps the asset count at one model per material instead of four.

Run from the repo root:  python3 tools/gen_wall_visuals.py
"""

import json
import os
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "atlc_core")
TEX_DIR = os.path.join(ASSETS, "textures", "block")
MODEL_DIR = os.path.join(ASSETS, "models", "block")
BLOCKSTATE_DIR = os.path.join(ASSETS, "blockstates")

NS = "atlc_core"

# --------------------------------------------------------------------------- materials
#
# One entry per exterior material: (blockstate serial name, vanilla texture to render on the
# outer face, dominant cladding colour used for the cross-section band).
#
# The serial names MUST match ATLCCompositeWall.ExteriorMaterial's getSerializedName() and the
# blockstate variant keys; the vanilla texture ids MUST exist in 1.21.1. Colours are sampled
# approximations of the vanilla blocks — they only tint the 3px cladding band of the section
# strip, they are not used for rendering the outer face.

MATERIALS = [
    # (serial, vanilla texture, cladding colour)
    ("oak_planks",       "minecraft:block/oak_planks",        (162, 130, 78)),
    ("spruce_log",       "minecraft:block/spruce_log",        (102, 81, 49)),
    ("spruce_planks",    "minecraft:block/spruce_planks",     (114, 84, 48)),
    ("birch_planks",     "minecraft:block/birch_planks",      (192, 175, 121)),
    ("dark_oak_planks",  "minecraft:block/dark_oak_planks",   (66, 43, 20)),
    ("stone_bricks",     "minecraft:block/stone_bricks",      (159, 159, 159)),
    ("cobblestone",      "minecraft:block/cobblestone",       (127, 127, 127)),
    ("andesite",         "minecraft:block/andesite",          (136, 136, 136)),
    ("granite",          "minecraft:block/granite",           (154, 125, 110)),
    ("polished_andesite","minecraft:block/polished_andesite", (132, 134, 133)),
    ("deepslate",        "minecraft:block/deepslate",         (80, 80, 82)),
    ("deepslate_tiles",  "minecraft:block/deepslate_tiles",   (72, 72, 74)),
    ("tuff",             "minecraft:block/tuff",              (108, 111, 99)),
    ("calcite",          "minecraft:block/calcite",           (223, 224, 220)),
    ("packed_mud",       "minecraft:block/packed_mud",        (167, 135, 97)),
    ("mud_bricks",       "minecraft:block/mud_bricks",        (166, 134, 96)),
    ("bricks",           "minecraft:block/bricks",            (150, 97, 83)),
    ("gypsum_board",     "minecraft:block/white_concrete",    (225, 227, 227)),
    ("gray_concrete",    "minecraft:block/gray_concrete",     (138, 142, 141)),
    ("cut_copper",       "minecraft:block/cut_copper",        (192, 107, 79)),
]

# Fallback when no exterior is set (an unstamped block). Plain plaster, NOT flat grey noise —
# the old grey noise texture is what made a wall read as a solid block from the outside.
DEFAULT_CLADDING = (214, 210, 202)

FRAMING = (141, 102, 58)
FRAMING_STUD = (168, 126, 76)
INSULATION = (232, 226, 190)
INSULATION_FIBRE = (214, 207, 168)
INTERIOR = (236, 233, 226)
SEAM = (196, 192, 184)
EDGE = (58, 52, 46)


# --------------------------------------------------------------------------- png writer

def write_png(path, pixels):
    """Write an 8-bit RGBA PNG. ``pixels`` is a list of rows of (r, g, b, a)."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(
        b"\x00" + b"".join(struct.pack("BBBB", *px) for px in row) for row in pixels
    )

    def chunk(kind, data):
        body = kind + data
        return (
            struct.pack(">I", len(data))
            + body
            + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)
        )

    with open(path, "wb") as handle:
        handle.write(b"\x89PNG\r\n\x1a\n")
        handle.write(chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)))
        handle.write(chunk(b"IDAT", zlib.compress(raw, 9)))
        handle.write(chunk(b"IEND", b""))


def rgb(colour):
    return colour + (255,)


def shade(colour, factor):
    return tuple(min(255, max(0, int(c * factor))) for c in colour)


# --------------------------------------------------------------------------- textures

def section_texture(cladding_colour):
    """16x16 horizontal strata, outside (top) -> inside (bottom).

    Bands mirror the DEC-054 role order: exterior cladding, framing, insulation, framing,
    interior finish. A 1px dark edge marks each boundary so the bands stay legible at 16px,
    the framing bands carry vertical studs, and the insulation band carries vertical fibres.
    """
    rows = []

    def band(colour, height, edge=True, texture=None):
        for i in range(height):
            if i == 0 and edge:
                rows.append([rgb(shade(colour, 0.62))] * 16)
            else:
                rows.append([rgb(texture(i)) if texture else rgb(colour)] * 16)

    band(cladding_colour, 3)
    band(FRAMING, 3, texture=lambda i: FRAMING_STUD if i % 5 == 2 else FRAMING)
    band(INSULATION, 5, texture=lambda i: INSULATION_FIBRE if i % 3 == 1 else INSULATION)
    band(FRAMING, 3, texture=lambda i: FRAMING_STUD if i % 5 == 2 else FRAMING)
    band(INTERIOR, 2)

    # Pad/trim to exactly 16 rows.
    while len(rows) < 16:
        rows.append([rgb(INTERIOR)] * 16)
    return rows[:16]


def interior_texture():
    """Plaster/gypsum board face for the inside of the envelope, with faint board seams."""
    base = [[rgb(INTERIOR)] * 16 for _ in range(16)]
    for y in (5, 11):
        for x in range(16):
            base[y][x] = rgb(SEAM)
    for x in (8,):
        for y in range(16):
            base[y][x] = rgb(shade(SEAM, 1.06))
    return base


# --------------------------------------------------------------------------- models

FACES = ["north", "east", "south", "west", "up", "down"]

# Base model orientation: outer on north, inner on south. The blockstate rotates this about Y
# per `facing`, so east/west/up/down all carry the cross-section.
FACING_ROTATION = {
    "north": 0,
    "east": 90,
    "south": 180,
    "west": 270,
}

# Per-face UV orientation for the cross-section faces.
#
# The section texture is horizontal strata (row 0 = cladding, row 15 = interior finish). That
# is the right layout for the TOP face: its V axis runs north->south, so the cladding band
# lands on the outer (north) edge and lines up with the cladding face at the corner.
#
# The two END faces (east/west) span Y and Z, so a default UV puts the strata on the wrong
# axis: the bands stack top-to-bottom, which reads as "the wall is layered like a cake" and
# fails to line up with the top face at the corner. A 90/270 face rotation maps the texture's
# V onto the face's Z axis, giving vertical bands with the cladding on the outer edge — the
# real cross-section of a wall. The bottom face needs its V flipped so its band order matches
# the top. Verified mechanically by tools/verify_wall_visuals.py (mirrors vanilla FaceBakery
# vertex order + BlockFaceUV rotation; the 2026-12-30 assets FAIL its check, these pass).
SECTION_FACE_OVERRIDES = {
    "east": {"rotation": 90},
    "west": {"rotation": 270},
    "down": {"uv": [0, 16, 16, 0]},
}


def build_model(outer_texture, section_texture_name):
    face_textures = {}
    for face in FACES:
        if face == "north":
            face_textures[face] = "#outer"
        elif face == "south":
            face_textures[face] = "#inner"
        else:
            face_textures[face] = "#section"

    return {
        "textures": {
            "particle": outer_texture,
            "outer": outer_texture,
            "inner": f"{NS}:block/composite_wall_interior",
            "section": f"{NS}:block/composite_wall_section_{section_texture_name}",
        },
        "elements": [
            {
                "from": [0, 0, 0],
                "to": [16, 16, 16],
                "faces": {
                    face: {"uv": [0, 0, 16, 16], "texture": tex,
                           **SECTION_FACE_OVERRIDES.get(face, {})}
                    for face, tex in face_textures.items()
                },
            }
        ],
    }


# --------------------------------------------------------------------------- main

def main():
    for directory in (TEX_DIR, MODEL_DIR, BLOCKSTATE_DIR):
        os.makedirs(directory, exist_ok=True)

    write_png(os.path.join(TEX_DIR, "composite_wall_interior.png"), interior_texture())

    variants = {}

    # Fallback variant: an unstamped block renders plain plaster, never flat grey noise.
    write_png(
        os.path.join(TEX_DIR, "composite_wall_section_default.png"),
        section_texture(DEFAULT_CLADDING),
    )
    for facing, rotation in FACING_ROTATION.items():
        entry = {"model": f"{NS}:block/composite_wall_default"}
        if rotation:
            entry["y"] = rotation
        variants[f"facing={facing},exterior=default"] = entry
    with open(os.path.join(MODEL_DIR, "composite_wall_default.json"), "w") as handle:
        json.dump(build_model(f"{NS}:block/composite_wall_plaster", "default"), handle, indent=2)
        handle.write("\n")
    write_png(os.path.join(TEX_DIR, "composite_wall_plaster.png"),
              [[rgb(shade(DEFAULT_CLADDING, 0.97 if (x + y) % 7 else 1.0)) for x in range(16)]
               for y in range(16)])

    # One model per exterior material; the blockstate rotates it per facing.
    for serial, vanilla_texture, colour in MATERIALS:
        write_png(
            os.path.join(TEX_DIR, f"composite_wall_section_{serial}.png"),
            section_texture(colour),
        )
        name = f"composite_wall_{serial}"
        with open(os.path.join(MODEL_DIR, f"{name}.json"), "w") as handle:
            json.dump(build_model(vanilla_texture, serial), handle, indent=2)
            handle.write("\n")
        for facing, rotation in FACING_ROTATION.items():
            entry = {"model": f"{NS}:block/{name}"}
            if rotation:
                entry["y"] = rotation
            variants[f"facing={facing},exterior={serial}"] = entry

    blockstate = {"variants": variants}
    with open(os.path.join(BLOCKSTATE_DIR, "composite_wall.json"), "w") as handle:
        json.dump(blockstate, handle, indent=2)
        handle.write("\n")

    print(f"wrote {len(variants)} blockstate variants from {len(MATERIALS) + 1} models, "
          f"{len(MATERIALS) + 2} textures")


if __name__ == "__main__":
    main()
#!/usr/bin/env python3
"""Architect's Table client assets (Phase 3B Stage 2 visible labor, kill criterion 6).

DEVELOPMENT-TIME TOOL ONLY — the shipped mod is pure Java. This script DRAWS the
assets (PNG textures + blockstate/model JSON) once; the outputs are committed as
plain data files and shipped inside the mod jar. Players never run this.

Generates, deterministically (fixed seeds — same output every run):
  textures/block/atlc_architects_table_top.png    16x16 warm wood planks (work surface)
  textures/block/atlc_architects_table_side.png   16x16 wood grain (legs / edges)
  blockstates/atlc_architects_table.json          4 facing variants (AbstractBlockHut FACING)
  models/block/atlc_architects_table.json         workbench shape: top slab + 4 legs + shelf
  models/item/atlc_architects_table.json          item form -> block model

The table reads as a carpenter's/architect's workbench: a thick plank top at waist
height, four legs, and a lower shelf — so the citizen visibly shapes blocks AT it.

Usage: python3 tools/generator/architects_table_assets.py
Exit 0 + "TABLE ASSETS: PASS (n/n)" on success; exit 1 with FAIL lines otherwise.
"""
import json
import os
import random
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "atlc_core")

SEED_TOP = 41
SEED_SIDE = 57

CHECKS = []


def check(name, ok, detail=""):
    CHECKS.append((name, ok, detail))
    print(("PASS" if ok else "FAIL") + " | " + name + (" | " + detail if detail else ""))
    return ok


def clamp(v):
    return max(0, min(255, v))


def darken(rgb, factor):
    return tuple(clamp(int(c * factor)) for c in rgb)


# ---- textures (our own pixel art — GPL, not copies of vanilla) ----

def draw_table_top():
    """Warm wood planks running horizontally (the work surface)."""
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    rng = random.Random(SEED_TOP)
    base = (172, 133, 86)
    for y in range(16):
        for x in range(16):
            r, g, b = base
            if y % 4 == 3:  # plank seam (horizontal boards)
                r, g, b = darken(base, 0.60)
            streak = (x * 5 + y * 2) % 9
            if streak < 2 and y % 4 != 3:  # grain
                r, g, b = darken(base, 0.90)
            n = rng.randint(-6, 6)
            px[x, y] = (clamp(r + n), clamp(g + n), clamp(b + n), 255)
    return img


def draw_table_side():
    """Wood grain for the legs / edges — slightly darker than the top."""
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    rng = random.Random(SEED_SIDE)
    base = (140, 106, 66)
    for y in range(16):
        for x in range(16):
            r, g, b = base
            streak = (x * 3 + y * 7) % 11
            if streak < 2:  # vertical grain
                r, g, b = darken(base, 0.85)
            if y % 8 == 7:  # faint board band
                r, g, b = darken(base, 0.78)
            n = rng.randint(-6, 6)
            px[x, y] = (clamp(r + n), clamp(g + n), clamp(b + n), 255)
    return img


# ---- models ----

def faces_map(top, side):
    """A box's 6 faces: `up` uses the top texture, everything else the side texture."""
    return {
        "north": {"uv": [0, 0, 16, 16], "texture": side},
        "east": {"uv": [0, 0, 16, 16], "texture": side},
        "south": {"uv": [0, 0, 16, 16], "texture": side},
        "west": {"uv": [0, 0, 16, 16], "texture": side},
        "up": {"uv": [0, 0, 16, 16], "texture": top},
        "down": {"uv": [0, 0, 16, 16], "texture": side},
    }


def element(frm, to, top, side):
    return {"from": frm, "to": to, "faces": faces_map(top, side)}


def workbench_model():
    """Top slab (y=10..13) + four legs (y=0..10) + a lower shelf (y=3..5)."""
    legs = [
        element([1, 0, 1], [4, 10, 4], "#side", "#side"),
        element([12, 0, 1], [15, 10, 4], "#side", "#side"),
        element([1, 0, 12], [4, 10, 15], "#side", "#side"),
        element([12, 0, 12], [15, 10, 15], "#side", "#side"),
    ]
    return {
        "textures": {
            "top": "atlc_core:block/atlc_architects_table_top",
            "side": "atlc_core:block/atlc_architects_table_side",
        },
        "elements": [
            element([0, 10, 0], [16, 13, 16], "#top", "#side"),  # work surface
            *legs,
            element([3, 3, 3], [13, 5, 13], "#top", "#side"),    # lower shelf
        ],
    }


def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def generate():
    tex_dir = os.path.join(ASSETS, "textures", "block")
    os.makedirs(tex_dir, exist_ok=True)
    draw_table_top().save(os.path.join(tex_dir, "atlc_architects_table_top.png"))
    draw_table_side().save(os.path.join(tex_dir, "atlc_architects_table_side.png"))

    # blockstate: AbstractBlockHut exposes FACING (north/east/south/west), same rotation
    # mapping as the proven prototype-hut blockstate.
    write_json(os.path.join(ASSETS, "blockstates", "atlc_architects_table.json"), {
        "variants": {
            "facing=north": {"model": "atlc_core:block/atlc_architects_table", "y": 180},
            "facing=east": {"model": "atlc_core:block/atlc_architects_table", "y": 270},
            "facing=south": {"model": "atlc_core:block/atlc_architects_table", "y": 0},
            "facing=west": {"model": "atlc_core:block/atlc_architects_table", "y": 90},
        }
    })

    write_json(os.path.join(ASSETS, "models", "block", "atlc_architects_table.json"),
               workbench_model())
    write_json(os.path.join(ASSETS, "models", "item", "atlc_architects_table.json"),
               {"parent": "atlc_core:block/atlc_architects_table"})


# ---- validation ----

def validate():
    tex_dir = os.path.join(ASSETS, "textures", "block")
    for name in ["atlc_architects_table_top", "atlc_architects_table_side"]:
        img = Image.open(os.path.join(tex_dir, name + ".png"))
        check("texture %s is 16x16 RGBA" % name, img.size == (16, 16) and img.mode == "RGBA",
              "%s %s" % (img.size, img.mode))
        px = img.load()
        alphas = [px[x, y][3] for y in range(16) for x in range(16)]
        check("texture %s fully opaque" % name, all(a == 255 for a in alphas))

    # blockstate: 4 facing variants, every model file exists
    bs_path = os.path.join(ASSETS, "blockstates", "atlc_architects_table.json")
    with open(bs_path) as f:
        bs = json.load(f)
    check("blockstate has 4 facing variants", len(bs["variants"]) == 4,
          "%d variants" % len(bs["variants"]))
    all_exist = True
    for key, entry in bs["variants"].items():
        model_rel = entry["model"].split(":", 1)[1]
        if not os.path.exists(os.path.join(ASSETS, "models", model_rel + ".json")):
            all_exist = False
            check("model file for %s exists" % key, False, model_rel)
    check("every blockstate variant has a model file", all_exist)

    # block model: 6 elements (top + 4 legs + shelf), textures referenced exist on disk
    with open(os.path.join(ASSETS, "models", "block", "atlc_architects_table.json")) as f:
        model = json.load(f)
    check("block model has 6 elements (top+4 legs+shelf)", len(model.get("elements", [])) == 6,
          "%d elements" % len(model.get("elements", [])))
    tex_ok = True
    for tex_id, tex_path in model["textures"].items():
        rel = tex_path.split(":", 1)[1]  # block/atlc_architects_table_top
        if not os.path.exists(os.path.join(ASSETS, "textures", rel + ".png")):
            tex_ok = False
            check("texture %s exists on disk" % tex_id, False, rel)
    check("every model texture resolves to a PNG", tex_ok)

    # item model parents the block model
    with open(os.path.join(ASSETS, "models", "item", "atlc_architects_table.json")) as f:
        item = json.load(f)
    check("item model parents the block model",
          item.get("parent") == "atlc_core:block/atlc_architects_table", item.get("parent", ""))


def main():
    generate()
    validate()
    failed = sum(1 for _, ok, _ in CHECKS if not ok)
    passed = len(CHECKS) - failed
    print("TABLE ASSETS: %s (%d/%d checks passed)" % ("PASS" if failed == 0 else "FAIL", passed, len(CHECKS)))
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
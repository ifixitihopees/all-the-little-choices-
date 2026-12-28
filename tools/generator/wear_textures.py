#!/usr/bin/env python3
"""Wear textures + blockstate/model generator (Phase 3A visual wear, DEC-041).

DEVELOPMENT-TIME TOOL ONLY — the shipped mod is pure Java. This script DRAWS the
assets (PNG textures + blockstate/model JSON) once; the outputs are committed as
plain data files and shipped inside the mod jar. Players never run this.

Generates, deterministically (fixed seeds — same output every run):
  textures/block/wear/wall_oak.png        16x16 stylized oak plank base
  textures/block/wear/wall_stone.png      16x16 stylized stone-brick base
  textures/block/wear/wall_concrete.png   16x16 stylized concrete base
  textures/block/wear/crack_t1..t4.png    transparent crack overlays (tier 1-4)
  blockstates/wear_wall.json              15 variants (material x condition_tier)
  models/block/wear_wall/*.json           tier 0 = cube_all; tier 1-4 = base + crack overlay
  models/item/wear_wall.json

Usage: python3 tools/generator/wear_textures.py
Exit 0 + "WEAR TEXTURES: PASS (n/n)" on success; exit 1 with FAIL lines otherwise.
"""
import json
import os
import random
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "atlc_core")

MATERIALS = ["oak", "stone", "concrete"]
TIERS = [0, 1, 2, 3, 4]
CRACK_COUNTS = {1: 2, 2: 4, 3: 7, 4: 11}  # cracks per overlay tier

SEED_OAK = 11
SEED_STONE = 22
SEED_CONCRETE = 33

CHECKS = []


def check(name, ok, detail=""):
    CHECKS.append((name, ok, detail))
    print(("PASS" if ok else "FAIL") + " | " + name + (" | " + detail if detail else ""))
    return ok


def darken(rgb, factor):
    return tuple(max(0, int(c * factor)) for c in rgb) + (255,)


# ---- base textures (our own pixel art — GPL, not copies of vanilla) ----

def draw_oak():
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    rng = random.Random(SEED_OAK)
    base = (184, 148, 95)
    for y in range(16):
        for x in range(16):
            r, g, b = base
            if y % 4 == 3:  # plank seam
                r, g, b = darken(base[:3], 0.62)[:3]
            streak = (x * 7 + y * 3) % 11
            if streak < 2 and y % 4 != 3:  # vertical grain
                r, g, b = darken(base[:3], 0.88)[:3]
            n = rng.randint(-6, 6)
            px[x, y] = (max(0, min(255, r + n)), max(0, min(255, g + n)), max(0, min(255, b + n)), 255)
    return img


def draw_stone():
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    rng = random.Random(SEED_STONE)
    base = (125, 125, 125)
    block_shade = {}
    for y in range(16):
        row = y // 4
        offset = (row * 5) % 8
        for x in range(16):
            col = (x + offset) // 8
            key = (row, col)
            if key not in block_shade:
                block_shade[key] = rng.uniform(-12, 12)
            r, g, b = base
            if y % 4 == 3 or (x + offset) % 8 == 0:  # mortar lines
                r, g, b = darken(base[:3], 0.68)[:3]
            else:
                s = block_shade[key]
                r, g, b = int(r + s), int(g + s), int(b + s)
            n = rng.randint(-5, 5)
            px[x, y] = (max(0, min(255, r + n)), max(0, min(255, g + n)), max(0, min(255, b + n)), 255)
    return img


def draw_concrete():
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    rng = random.Random(SEED_CONCRETE)
    base = (142, 142, 142)
    for y in range(16):
        for x in range(16):
            r, g, b = base
            if y % 8 == 3:  # faint trowel band
                r, g, b = darken(base[:3], 0.94)[:3]
            n = rng.randint(-8, 8)
            if rng.random() < 0.02:  # occasional dark speck
                n -= 22
            px[x, y] = (max(0, min(255, r + n)), max(0, min(255, g + n)), max(0, min(255, b + n)), 255)
    return img


def draw_cracks(tier):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    rng = random.Random(1000 + tier)
    dirs = [(-1, -1), (-1, 0), (-1, 1), (0, -1), (0, 1), (1, -1), (1, 0), (1, 1)]
    for _ in range(CRACK_COUNTS[tier]):
        x, y = rng.randint(1, 14), rng.randint(1, 14)
        dx, dy = rng.choice(dirs)
        for _ in range(rng.randint(4, 5 + tier * 2)):
            if 0 <= x < 16 and 0 <= y < 16:
                px[x, y] = (35, 28, 24, rng.randint(150, 220))
            if rng.random() < 0.3:
                dx, dy = rng.choice(dirs)
            x += dx
            y += dy
    if tier >= 3:  # chips: small clustered patches
        for _ in range((tier - 2) * 4):
            cx, cy = rng.randint(0, 14), rng.randint(0, 14)
            for ddx in range(2):
                for ddy in range(2):
                    if rng.random() < 0.7 and 0 <= cx + ddx < 16 and 0 <= cy + ddy < 16:
                        px[cx + ddx, cy + ddy] = (30, 24, 20, rng.randint(180, 240))
    return img


# ---- blockstate + models ----

def faces(tex):
    return {side: {"uv": [0, 0, 16, 16], "texture": "#" + tex}
            for side in ["north", "east", "south", "west", "up", "down"]}


def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def generate():
    tex_dir = os.path.join(ASSETS, "textures", "block", "wear")
    os.makedirs(tex_dir, exist_ok=True)
    for name, img in [("wall_oak", draw_oak()), ("wall_stone", draw_stone()),
                      ("wall_concrete", draw_concrete())]:
        img.save(os.path.join(tex_dir, name + ".png"))
    for tier in [1, 2, 3, 4]:
        draw_cracks(tier).save(os.path.join(tex_dir, "crack_t%d.png" % tier))

    # blockstates: 15 variants, keys in property registration order (material, condition_tier)
    variants = {}
    for m in MATERIALS:
        for t in TIERS:
            variants["material=%s,condition_tier=%d" % (m, t)] = {
                "model": "atlc_core:block/wear_wall/%s_tier%d" % (m, t)}
    write_json(os.path.join(ASSETS, "blockstates", "wear_wall.json"), {"variants": variants})

    # models: tier 0 = cube_all base; tier 1-4 = base cube + slightly larger crack overlay cube
    for m in MATERIALS:
        base_tex = "atlc_core:block/wear/wall_%s" % m
        write_json(os.path.join(ASSETS, "models", "block", "wear_wall", "%s_tier0.json" % m),
                   {"parent": "minecraft:block/cube_all", "textures": {"all": base_tex}})
        for t in [1, 2, 3, 4]:
            write_json(os.path.join(ASSETS, "models", "block", "wear_wall", "%s_tier%d.json" % (m, t)), {
                "textures": {"all": base_tex, "crack": "atlc_core:block/wear/wall_crack_unused"
                             if False else "atlc_core:block/wear/crack_t%d" % t},
                "elements": [
                    {"from": [0, 0, 0], "to": [16, 16, 16], "faces": faces("all")},
                    {"from": [-0.01, -0.01, -0.01], "to": [16.01, 16.01, 16.01], "faces": faces("crack")},
                ]})
    write_json(os.path.join(ASSETS, "models", "item", "wear_wall.json"),
               {"parent": "atlc_core:block/wear_wall/oak_tier0"})


# ---- validation ----

def validate():
    tex_dir = os.path.join(ASSETS, "textures", "block", "wear")
    # PNGs: size + mode
    for name in ["wall_oak", "wall_stone", "wall_concrete"] + ["crack_t%d" % t for t in [1, 2, 3, 4]]:
        path = os.path.join(tex_dir, name + ".png")
        img = Image.open(path)
        check("texture %s is 16x16 RGBA" % name, img.size == (16, 16) and img.mode == "RGBA",
              "%s %s" % (img.size, img.mode))
    # bases fully opaque; cracks have both transparency and crack pixels; density grows with tier
    densities = []
    for name in ["wall_oak", "wall_stone", "wall_concrete"]:
        img = Image.open(os.path.join(tex_dir, name + ".png"))
        px = img.load()
        alphas = [px[x, y][3] for y in range(16) for x in range(16)]
        check("base %s fully opaque" % name, all(a == 255 for a in alphas))
    for t in [1, 2, 3, 4]:
        img = Image.open(os.path.join(tex_dir, "crack_t%d.png" % t))
        px = img.load()
        alphas = [px[x, y][3] for y in range(16) for x in range(16)]
        has_clear = any(a == 0 for a in alphas)
        has_crack = any(a > 100 for a in alphas)
        densities.append(sum(1 for a in alphas if a > 100))
        check("crack_t%d has transparency + crack pixels" % t, has_clear and has_crack)
    check("crack density grows with tier", all(densities[i] <= densities[i + 1] for i in range(3)),
          "densities=%s" % densities)
    # blockstate: 15 variants, every model file exists, JSON valid
    bs_path = os.path.join(ASSETS, "blockstates", "wear_wall.json")
    with open(bs_path) as f:
        bs = json.load(f)
    check("blockstate has 15 variants", len(bs["variants"]) == 15, "%d variants" % len(bs["variants"]))
    all_exist = True
    for key, entry in bs["variants"].items():
        model_rel = entry["model"].split(":", 1)[1]  # "block/wear_wall/oak_tier0"
        if not os.path.exists(os.path.join(ASSETS, "models", model_rel + ".json")):
            all_exist = False
            check("model file for %s exists" % key, False, model_rel)
    check("every blockstate variant has a model file", all_exist)
    # tier>0 models: two elements (base + overlay); tier0: parent cube_all
    two_elements = True
    for m in MATERIALS:
        for t in [1, 2, 3, 4]:
            with open(os.path.join(ASSETS, "models", "block", "wear_wall", "%s_tier%d.json" % (m, t))) as f:
                model = json.load(f)
            if len(model.get("elements", [])) != 2:
                two_elements = False
        with open(os.path.join(ASSETS, "models", "block", "wear_wall", "%s_tier0.json" % m)) as f:
            if json.load(f).get("parent") != "minecraft:block/cube_all":
                two_elements = False
    check("tier 1-4 models have base+overlay elements, tier0 parents cube_all", two_elements)


def main():
    generate()
    validate()
    failed = sum(1 for _, ok, _ in CHECKS if not ok)
    passed = len(CHECKS) - failed
    print("WEAR TEXTURES: %s (%d/%d checks passed)" % ("PASS" if failed == 0 else "FAIL", passed, len(CHECKS)))
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
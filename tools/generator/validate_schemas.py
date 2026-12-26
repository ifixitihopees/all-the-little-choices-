#!/usr/bin/env python3
"""Validate generated building JSONs against the Spec C JSON schemas.

Usage: python3 tools/generator/validate_schemas.py [output/*.building.json]
"""
import glob
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", ".."))
SCHEMA_DIR = os.path.join(REPO, "specs", "json-schemas")

# building JSON array  ->  schema file
MAP = {
    "rooms": "room.schema.json",
    "face_grids": "face_grid.schema.json",
    "wall_assemblies": "wall_assembly.schema.json",
    "roofs": "roof.schema.json",
    "supports": "support.schema.json",
    "zones": "zone.schema.json",
}


def main():
    try:
        import jsonschema
    except ImportError:
        print("jsonschema not installed — pip install jsonschema"); sys.exit(1)

    schemas = {}
    for key, fname in MAP.items():
        with open(os.path.join(SCHEMA_DIR, fname)) as f:
            schemas[key] = json.load(f)

    targets = sys.argv[1:] or sorted(glob.glob(os.path.join(HERE, "output", "*.building.json")))
    if not targets:
        print("no building JSONs found"); sys.exit(1)

    total_fail = 0
    for path in targets:
        with open(path) as f:
            b = json.load(f)
        name = b.get("name", os.path.basename(path))
        print(f"=== {name} ===")
        any_fail = False
        for key, schema in schemas.items():
            items = b.get(key, [])
            if key == "rooms" and not items:
                continue
            for i, item in enumerate(items):
                # strip generator-private fields the schemas don't describe
                probe = {k: v for k, v in item.items() if not k.startswith("_")}
                errs = list(jsonschema.Draft7Validator(schema).iter_errors(probe))
                if errs:
                    any_fail = True
                    total_fail += len(errs)
                    for e in errs[:3]:
                        loc = "/".join(str(p) for p in e.path) or "<root>"
                        print(f"  FAIL {key}[{i}] {loc}: {e.message[:110]}")
            if not any_fail:
                pass
        if not any_fail:
            print(f"  OK — {len(b.get('rooms', []))} rooms, {len(b.get('face_grids', []))} grids, "
                  f"{len(b.get('wall_assemblies', []))} assemblies, {len(b.get('roofs', []))} roofs, "
                  f"{len(b.get('supports', []))} supports, {len(b.get('zones', []))} zones")
    print()
    print("TOTAL FAILURES:", total_fail)
    sys.exit(1 if total_fail else 0)


if __name__ == "__main__":
    main()

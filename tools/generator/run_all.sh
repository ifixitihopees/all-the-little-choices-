#!/usr/bin/env bash
# Run the full Spec C prototype pipeline for every config:
#   generate -> flatten (NBT + viewer + round-trip) -> schema validation
set -e
cd "$(dirname "$0")"
for cfg in configs/*.json; do
  name=$(basename "$cfg" .json)
  echo "################ $name ################"
  python3 atlc_generator.py "$cfg"
  python3 flatten_viewer.py "output/$name.building.json"
  echo
 done
echo "################ schema validation ################"
python3 validate_schemas.py

echo "################ growth-house family (data-driven MineColonies tiers) ################"
python3 atlc_growth_house.py --no-deploy

echo "################ wear textures (Phase 3A) ################"
python3 wear_textures.py

echo "################ composite-wall layered visuals (Phase 3D Stage 4, DEC-058) ################"
# Mirrors vanilla FaceInfo + BlockFaceUV + the blockstate Y rotation and asserts, per
# blockstate variant, which world edge each face's strata band touches. Regenerate with
# `python3 ../gen_wall_visuals.py` first if you changed the wall models.
python3 ../verify_wall_visuals.py

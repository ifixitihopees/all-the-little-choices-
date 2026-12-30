# Wall Segment Crafting Recipes

This document describes the wall segment crafting system for Phase 3D Increment 2.

## Overview

Wall segments are crafted at the Architect's Table from role-components (structure + insulation + cladding). Each segment carries its full layer stack as data on the ItemStack via the `WALL_SEGMENT_LAYERS` data component.

## Recipe Structure

Each wall segment recipe takes:
- **1 structure block** (role: STRUCTURE) — e.g., cobblestone, andesite, granite
- **1 insulation block** (role: INSULATION) — e.g., white_wool (insulation_board material)
- **1 cladding block** (role: EXTERIOR_FINISH or INTERIOR_FINISH) — e.g., spruce_planks, bricks

Output: 1 `atlc_core:wall_segment` item with layer stack stamped via data component.

## Available Materials by Role

### Structure Role (from materials.json category="wall", high durability)
- atlc:cobblestone (minecraft:cobblestone, durability 60)
- atlc:andesite (minecraft:andesite, durability 65)
- atlc:granite (minecraft:granite, durability 70)
- atlc:deepslate (minecraft:deepslate, durability 72)
- atlc:tuff (minecraft:tuff, durability 60)
- atlc:packed_mud (minecraft:packed_mud, durability 55)

### Insulation Role (from materials.json category="insulation")
- atlc:insulation_board (minecraft:white_wool, conductivity_k=0.04, era_min=2)

### Exterior Finish Role (decorative/protective outer layers)
- atlc:spruce_planks (minecraft:spruce_planks, durability 25)
- atlc:birch_planks (minecraft:birch_planks, durability 25)
- atlc:dark_oak_planks (minecraft:dark_oak_planks, durability 25)
- atlc:bricks (minecraft:bricks, durability 70)
- atlc:gray_concrete (minecraft:gray_concrete, durability 85)

### Interior Finish Role (interior-facing layers)
- atlc:calcite (minecraft:calcite, durability 50)
- atlc:deepslate_tiles (minecraft:deepslate_tiles, durability 65)
- atlc:polished_andesite (minecraft:polished_andesite, durability 60)

## Crafting Flow

1. Player gathers role-components (structure + insulation + cladding blocks)
2. Worker takes components to Architect's Table
3. Table crafts wall_segment item with layer stack stamped on it
4. Player places segment in-world → composite block BE gets stamped with layers
5. Wall reader can reconstruct the layer stack from the placed block

## Batch Quality Integration

Each layer carries its own batch quality (from the worker who crafted that component). The segment item stores per-layer batchQuality values. When placed, these ride into the ATLCWallLedgerEntry for room quality calculations.

## Era Gating

Insulation requires era_min=2 (DEC-043 pattern). Recipes should be gated accordingly.

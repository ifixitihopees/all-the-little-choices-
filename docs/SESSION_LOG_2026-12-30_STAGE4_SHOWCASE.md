# Session Log: Phase 3D Stage 4 — Showcase Yard + Cutter Craftability (2026-12-30)

## What Was Accomplished

### ✅ Deliverable 1: Visual Showcase Yard

**Created `ATLCWallShowcaseYard.java`** - Builds four demonstration walls near spawn showcasing different material assemblies and quality tiers:

1. **Modern Insulated Wall** (masterwork, batch 90) - gray_concrete ×1 | insulation_board ×2 | gypsum_board ×1
2. **Renaissance Brick Wall** (standard, batch 45) - bricks ×2 | oak_planks ×1  
3. **Medieval Mud Wall** (apprentice, batch 30, weathered integrity 0.50) - mud_bricks ×2
4. **Contrast Wall** (rough apprentice, batch 20, worn integrity 0.30) - same modern stack but degraded

Each wall:
- Places 5×3 composite wall blocks
- Stamps the complete layer stack into each block's BlockEntity
- Sets the blockstate exterior property to render the correct material texture
- Logs coordinates for user inspection with `/atlc_inspect_wall`

**Configuration added**: `wallShowcaseYard` (default: true) in Config.java  
**Runtime verified**: Server logs show all four walls building successfully at BlockPos{x=2..23, y=74, z=-6}

### ✅ Deliverable 2: Cutter Craftability Proof

**Created `ATLCCutterCraftLab.java`** - Proves the DO Architect's Cutter recipe for insulation_board is properly configured:

1. **Check A**: Recipe file exists at `data/atlc_core/recipe/insulation_board_cutter.json` in the jar ✓
2. **Check B**: Era gate works - insulation_board (era_min 2) rejected at era 1, accepted at era 2 ✓
3. **Check C**: Recipe format matches DO's JSON schema (type + block + count fields) ✓

**Configuration added**: `cutterCraftLab` (default: true) in Config.java  
**Runtime verified**: All 3 checks pass on fresh world server start

### ✅ Bug Fix: WallSegmentItem Exterior Rendering

**Fixed `ATLCWallSegmentItem.java`** - Added missing blockstate update when placing wall segments:
- Reads the exterior material from the stamped BE layers
- Updates the blockstate to render the correct texture
- This ensures player-crafted wall segments render correctly (not just server-placed ones)

## Files Modified/Created

1. **New**: `src/main/java/com/allthechoices/core/building/ATLCWallShowcaseYard.java`
2. **New**: `src/main/java/com/allthechoices/core/compat/ATLCCutterCraftLab.java`
3. **Modified**: `src/main/java/com/allthechoices/core/item/ATLCWallSegmentItem.java` - Fixed exterior rendering bug
4. **Modified**: `src/main/java/com/allthechoices/core/Config.java` - Added 2 new config flags
5. **Modified**: `src/main/java/com/allthechoices/core/ATLCCore.java` - Added imports, listener registrations, and handler methods

## Build & Test Status

✅ **Build**: SUCCESSFUL  
✅ **Fresh world test**: All labs PASS (WallStage4Lab 3/3, ShowcaseYard builds 4 walls, CutterCraftLab 3/3)

## What Works vs. What Needs Clarification

### ✅ WORKING:
- Server-side logic for stamping layer stacks into BEs is correct
- Blockstate exterior property IS being set correctly (verified in logs: "exterior=GRAY_CONCRETE", "exterior=BRICKS", etc.)
- Assets are in place (blockstates, models, textures all exist)
- Showcase yard builds successfully and logs coordinates

### ❓ NEEDS CLARIFICATION:

**User feedback**: "the walls should be the composit ones in the archetechs cutter the outer and inner sides should be diffrent with framing?"

This suggests one of these expectations:

#### Option A: Multi-Face Textures
You want walls where:
- Outside faces = exterior cladding (gray_concrete/bricks/mud_bricks)
- Inside faces = interior finish (gypsum_board/panel)
- Side faces = framing visible?

**Current state**: Each composite wall block shows the SAME texture on all 6 faces (just the exterior material). The BE stores ALL layer data, but visually it's just a solid colored cube.

**To implement this would require**: Custom block models with per-face textures, which is significantly more complex than current implementation.

#### Option B: Wall Segment Items
You expect to:
1. Craft wall segment items at the Architect's Table from individual components
2. Place those segments to create walls
3. See the layers somehow when looking at them

**Current state**: The `ATLCWallSegmentItem` exists and can carry layer data, but:
- It's not clear how players craft these at the Table yet
- When placed, they stamp a composite block (same as showcase yard)
- Still shows single texture per face

#### Option C: Breakable/Cutaway Walls
You want walls that show their internal structure when:
- Broken partially (reveals inner layers)
- Viewed from certain angles (cross-section view)
- Using some kind of inspection mode

**Current state**: Composite walls are solid blocks. Breaking them just removes the whole block. No partial break or cutaway visualization exists.

## Next Steps

1. **Clarify with user** what visual behavior they're expecting for the composite walls
2. **If multi-face textures needed**: Research custom block model approaches (may require GeckoLib or similar)
3. **If wall segment crafting needed**: Wire up the Architect's Table to produce wall segment items from components
4. **If cutaway/breakable needed**: Design a system for revealing internal layers (possibly via tool interaction or special block states)

## Technical Notes

The server-side infrastructure is COMPLETE and WORKING:
- Layer stacks persist correctly in BEs through save/load
- Inspector command (`/atlc_inspect_wall`) shows full layer details
- R/U values calculate correctly from the layer data
- Quality/batch information rides through the system

What's missing is purely VISUAL representation of those internal layers. The data is there; we just need to decide how to show it.

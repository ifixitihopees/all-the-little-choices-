# Phase 3D Stage 4: Material-Aware Wall Rendering

**Goal:** Make the three showcase walls visually distinct based on their exterior material, so players can see the difference between modern_insulated (gray concrete), renaissance_brick (bricks), and medieval_mud (mud bricks).

## Current State
- All composite wall blocks use a single generic texture (`composite_wall.png` - 16x16 gray)
- Each wall cell's BlockEntity carries the full layer stack (material/thickness/integrity/batchQuality per layer)
- The three segments have different layer stacks but look identical visually

## Approach: Dynamic Model Selection

The composite wall block will inspect its BE's outermost layer (the exterior finish or structure layer, depending on orientation) and select a model that matches that material's physical block.

### Implementation Steps

1. **Create material-specific models** for the showcase walls:
   - `composite_wall_gray_concrete.json` → uses `minecraft:block/gray_concrete`
   - `composite_wall_bricks.json` → uses `minecraft:block/bricks`  
   - `composite_wall_mud_bricks.json` → uses `minecraft:block/mud_bricks`

2. **Create blockstate variants** that map each material to its model:
   ```json
   {
     "variants": {
       "exterior=gray_concrete": { "model": "atlc_core:block/composite_wall_gray_concrete" },
       "exterior=bricks": { "model": "atlc_core:block/composite_wall_bricks" },
       "exterior=mud_bricks": { "model": "atlc_core:block/composite_wall_mud_bricks" },
       "": { "model": "atlc_core:block/composite_wall" }
     }
   }
   ```

3. **Update ATLCCompositeWall** to:
   - Add a `BlockStateProperty<String> EXTERIOR_MATERIAL` 
   - Override `getStateForPlacement` or provide a method to set the property based on BE layers
   - The block will need to read the BE after placement to determine exterior material

4. **Update ATLCCompositeWallBE** to:
   - Add a method `getExteriorMaterial()` that returns the material id of the outermost layer
   - Call `level.sendBlockUpdated(pos, state, state, 3)` when layers change to trigger blockstate re-evaluation

5. **Update the wall assembly lab** to:
   - After stamping BE layers, extract the exterior material from each segment
   - Set the blockstate property on all cells in that segment
   - This ensures the visual matches the data

### Alternative Approach: Client-Side Rendering Only

Instead of blockstate properties, we could use a custom `IBakedModel` that inspects the BE at render time. However, this is more complex and requires client-side code that may not sync properly with dedicated servers.

**Decision:** Use blockstate properties (approach 1) — it's simpler, works with vanilla rendering, and persists correctly through save/load.

### Testing Plan

1. Build the mod
2. Run the wall assembly lab on a fresh world
3. Connect with dev client
4. Run `/atlc_wall` to teleport to the showcase walls
5. Verify all three segments look visually distinct:
   - Segment 0 (modern_insulated): gray concrete appearance
   - Segment 1 (renaissance_brick): brick texture
   - Segment 2 (medieval_mud): mud brick texture

### Files to Modify

- `src/main/java/com/allthechoices/core/building/ATLCCompositeWall.java` — add blockstate property
- `src/main/java/com/allthechoices/core/building/ATLCCompositeWallBE.java` — add getExteriorMaterial()
- `src/main/resources/assets/atlc_core/blockstates/composite_wall.json` — add variants
- `src/main/resources/assets/atlc_core/models/block/composite_wall_*.json` — create material models
- `src/main/java/com/allthechoices/core/compat/ATLCWallAssemblyLab.java` — set blockstate properties after stamping

### Risks & Mitigations

**Risk:** Blockstate properties don't sync properly to client in multiplayer  
**Mitigation:** Test with dedicated server + dev client; blockstate properties are vanilla-synced

**Risk:** Existing walls (from previous lab runs) won't have the property set  
**Mitigation:** The default variant (`""`) still works; new placements will set it correctly

**Risk:** Reading BE during blockstate evaluation could cause issues  
**Mitigation:** Set the property explicitly after BE stamping, not during state computation
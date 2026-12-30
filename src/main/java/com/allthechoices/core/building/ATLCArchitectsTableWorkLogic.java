package com.allthechoices.core.building;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.allthechoices.core.item.ATLCWallSegmentItem;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCMaterial;
import com.allthechoices.core.quality.ATLCRoomInstance;
import com.minecolonies.api.crafting.IGenericRecipe;
import com.minecolonies.api.crafting.ModCraftingTypes;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.Registry;

/**
 * Phase 3B Stage 1 (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 1,
 * DEC-045 D2 Option B): the api-clean crafter's work logic — pure server-side
 * computation that reads the Domum Ornamentum architect's-cutter recipes AS DATA
 * ({@link IGenericRecipe}), matches a set of available input stacks against a
 * recipe, consumes the inputs, and produces the outputs.
 *
 * <p>No MineColonies core classes, no inventory/request-system coupling: the
 * caller (the custom job's AI, or the dev lab) supplies the available stacks and
 * receives the produced outputs. Wiring the real colony stockpile ("the worker
 * shows up with materials") is a later stage — this class is the proven core.
 *
 * <p>Matching semantics: {@code recipe.getInputs()} is a list of slots; each slot
 * is a list of alternative stacks (any ONE alternative, in full, satisfies the
 * slot). Input matching compares items (not components/NBT) — the DO cutter
 * catalog is plain items (planks, logs, etc.); component-aware matching can come
 * with Stage 3's batch-quality work if a recipe ever needs it.
 *
 * <p>Only class-loaded inside the MineColonies + domum_ornamentum guards
 * (DEC-013) — it references {@link ModCraftingTypes}.
 */
public final class ATLCArchitectsTableWorkLogic {

    /** All cutter recipes the server currently knows (api: crafting type -> recipe manager). */
    public static List<IGenericRecipe> cutterRecipes(final ServerLevel level) {
        return ModCraftingTypes.ARCHITECTS_CUTTER.get()
                .findRecipes(level.getServer().getRecipeManager(), level);
    }

    /** First cutter recipe whose inputs are fully satisfied by {@code available}, or null. */
    public static IGenericRecipe findRecipeFor(final List<ItemStack> available, final ServerLevel level) {
        for (final IGenericRecipe recipe : cutterRecipes(level)) {
            if (canRun(recipe, available)) {
                return recipe;
            }
        }
        return null;
    }

    /**
     * First cutter recipe whose inputs are fully satisfied by {@code available} AND whose output
     * is era-legal for the given era. Era-gate: if a recipe's output block maps to a catalog material
     * with era_min > current era, that recipe is rejected (DEC-043 pattern).
     *
     * @param available Input stacks to match against recipes
     * @param level Server level for recipe lookup
     * @param catalogs Material catalogs for resolving output blocks to materials
     * @param era Current era (recipes producing over-era materials are skipped)
     * @return First era-legal, satisfiable recipe, or null if none found
     */
    public static IGenericRecipe findRecipeFor(final List<ItemStack> available, 
                                              final ServerLevel level,
                                              final ATLCCatalogs catalogs,
                                              final int era) {
        for (final IGenericRecipe recipe : cutterRecipes(level)) {
            if (!canRun(recipe, available)) {
                continue;
            }
            // Era-gate: check if the output block maps to an over-era material
            if (!isEraLegal(recipe, catalogs, era)) {
                continue;
            }
            return recipe;
        }
        return null;
    }

    /** True when every input slot of {@code recipe} can be fully satisfied by {@code available}. */
    public static boolean canRun(final IGenericRecipe recipe, final List<ItemStack> available) {
        for (final List<ItemStack> slot : recipe.getInputs()) {
            if (slot.isEmpty()) {
                continue; // no-input slot (nothing to provide)
            }
            boolean satisfied = false;
            for (final ItemStack option : slot) {
                if (countMatching(available, option) >= option.getCount()) {
                    satisfied = true;
                    break;
                }
            }
            if (!satisfied) {
                return false;
            }
        }
        return true;
    }

    /**
     * Check if a recipe's output is era-legal for the given era.
     * If the output block maps to a catalog material with era_min > current era, this returns false.
     *
     * @param recipe The cutter recipe to check
     * @param catalogs Material catalogs for resolving output blocks to materials
     * @param era Current era
     * @return true if the recipe's output is era-legal (or no material mapping exists), false otherwise
     */
    private static boolean isEraLegal(final IGenericRecipe recipe, 
                                      final ATLCCatalogs catalogs,
                                      final int era) {
        // Get the primary output stack
        ItemStack output = recipe.getPrimaryOutput();
        if (!(output.getItem() instanceof BlockItem blockItem)) {
            return true; // Not a block output — no era gate applies
        }
        
        // Resolve the block ID to a material
        String blockId = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).toString();
        
        // Check if this block maps to any catalog material
        for (ATLCMaterial material : catalogs.materials().values()) {
            if (material.physicalBlock().equals(blockId)) {
                // Found a matching material — check its era_min
                if (material.eraMin() > era) {
                    return false; // Over-era material, reject this recipe
                }
                break;
            }
        }
        
        // No material mapping found or era is legal — allow the recipe
        return true;
    }

    /**
     * Run one work cycle: consume the recipe's inputs from {@code available}
     * (mutated in place) and return the produced output stacks (copies).
     * Empty list when the inputs are not satisfiable — the caller must check
     * {@link #canRun} first if it wants to distinguish "no" from "done nothing".
     */
    public static List<ItemStack> runCycle(final IGenericRecipe recipe, final List<ItemStack> available) {
        if (!canRun(recipe, available)) {
            return List.of();
        }
        for (final List<ItemStack> slot : recipe.getInputs()) {
            if (slot.isEmpty()) {
                continue;
            }
            for (final ItemStack option : slot) {
                if (consume(available, option)) {
                    break; // this slot satisfied by the first fitting alternative
                }
            }
        }
        final List<ItemStack> outputs = new ArrayList<>();
        outputs.add(recipe.getPrimaryOutput().copy());
        for (final ItemStack extra : recipe.getAdditionalOutputs()) {
            outputs.add(extra.copy());
        }
        return outputs;
    }

    /** Total count of stacks in {@code available} whose item matches {@code wanted}'s item. */
    public static int countMatching(final List<ItemStack> available, final ItemStack wanted) {
        int total = 0;
        for (final ItemStack stack : available) {
            if (stack.getItem() == wanted.getItem()) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /**
     * Remove {@code wanted.getCount()} item-matching units from {@code available}.
     * True when the full amount was removed (and therefore consumed).
     */
    private static boolean consume(final List<ItemStack> available, final ItemStack wanted) {
        int needed = wanted.getCount();
        for (int i = 0; i < available.size() && needed > 0; ) {
            final ItemStack stack = available.get(i);
            if (stack.getItem() != wanted.getItem()) {
                i++;
                continue;
            }
            final int take = Math.min(needed, stack.getCount());
            if (take >= stack.getCount()) {
                available.remove(i); // stack fully consumed
            } else {
                stack.shrink(take); // partial — mutate in place
            }
            needed -= take;
        }
        return needed == 0;
    }

    /**
     * Phase 3D Increment 2: Craft a wall segment from role-components.
     * Takes structure + insulation + cladding blocks and produces a wall_segment item
     * with the layer stack stamped via data component.
     *
     * @param available List of input stacks (mutated in place — consumed on success)
     * @param catalogs The material catalogs for resolving block IDs to materials
     * @param batchQuality Batch quality to stamp on all layers (null = use per-layer defaults)
     * @return Wall segment ItemStack with layer data, or null if inputs don't match a valid recipe
     */
    public static ItemStack craftWallSegment(final List<ItemStack> available, 
                                              final ATLCCatalogs catalogs,
                                              final Double batchQuality) {
        // Step 1: Identify which materials are present by matching physical blocks
        Map<String, ATLCMaterial> foundMaterials = new LinkedHashMap<>();
        for (final ItemStack stack : available) {
            if (!(stack.getItem() instanceof BlockItem blockItem)) continue;
            
            String blockId = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).toString();
            // Find material that maps to this physical block
            for (ATLCMaterial material : catalogs.materials().values()) {
                if (material.physicalBlock().equals(blockId)) {
                    foundMaterials.put(material.id(), material);
                    break;
                }
            }
        }
        
        // Step 2: Check if we have at least one of each role type
        boolean hasStructure = false;
        boolean hasInsulation = false; 
        boolean hasCladding = false;
        
        for (ATLCMaterial material : foundMaterials.values()) {
            String category = material.category();
            if ("wall".equals(category) && material.durability() >= 50) {
                hasStructure = true;
            } else if ("insulation".equals(category)) {
                hasInsulation = true; 
            } else if ("wall".equals(category)) {
                hasCladding = true;
            }
        }
        
        // Need at least structure + one other layer type
        if (!hasStructure || !(hasInsulation || hasCladding)) {
            return null;
        }
        
        // Step 3: Build the wall segment layers (structure -> insulation/cladding)
        List<ATLCRoomInstance.WallLayer> layers = new ArrayList<>();
        
        // Add structure layer(s) first
        for (Map.Entry<String, ATLCMaterial> entry : foundMaterials.entrySet()) {
            ATLCMaterial material = entry.getValue();
            if ("wall".equals(material.category()) && material.durability() >= 50) {
                layers.add(new ATLCRoomInstance.WallLayer(
                    material.id(), 
                    1.0, // thickness default
                    batchQuality,
                    "structure"
                ));
            }
        }
        
        // Add insulation if present
        for (Map.Entry<String, ATLCMaterial> entry : foundMaterials.entrySet()) {
            ATLCMaterial material = entry.getValue();
            if ("insulation".equals(material.category())) {
                layers.add(new ATLCRoomInstance.WallLayer(
                    material.id(), 
                    1.0,
                    batchQuality,
                    "insulation"
                ));
            }
        }
        
        // Add cladding if present
        for (Map.Entry<String, ATLCMaterial> entry : foundMaterials.entrySet()) {
            ATLCMaterial material = entry.getValue();
            if ("wall".equals(material.category()) && material.durability() < 50) {
                layers.add(new ATLCRoomInstance.WallLayer(
                    material.id(), 
                    1.0,
                    batchQuality,
                    "exterior_finish"
                ));
            }
        }
        
        // Step 4: Create the segment item
        if (layers.isEmpty()) {
            return null;
        }
        
        ItemStack segment = ATLCWallSegmentItem.createSegment(layers, batchQuality != null ? batchQuality : 50.0);
        
        // Step 5: Consume the input blocks (match by item type from available list)
        for (Map.Entry<String, ATLCMaterial> entry : foundMaterials.entrySet()) {
            ATLCMaterial material = entry.getValue();
            ResourceLocation blockRes = ResourceLocation.tryParse(material.physicalBlock());
            if (blockRes != null) {
                net.minecraft.world.level.block.Block block = 
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(blockRes);
                if (block != null && block.asItem() != net.minecraft.world.item.Items.AIR) {
                    // Find and consume matching stacks from available
                    for (int i = 0; i < available.size(); i++) {
                        ItemStack stack = available.get(i);
                        if (stack.getItem() == block.asItem()) {
                            stack.shrink(1);
                            if (stack.isEmpty()) {
                                available.remove(i);
                            }
                            break;
                        }
                    }
                }
            }
        }
        
        return segment;
    }

    private ATLCArchitectsTableWorkLogic() {
    }
}

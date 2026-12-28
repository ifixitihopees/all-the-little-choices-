package com.allthechoices.core.building;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.crafting.IGenericRecipe;
import com.minecolonies.api.crafting.ModCraftingTypes;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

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

    private ATLCArchitectsTableWorkLogic() {
    }
}
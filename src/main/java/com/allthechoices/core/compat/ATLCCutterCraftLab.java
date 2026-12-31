package com.allthechoices.core.compat;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.allthechoices.core.building.ATLCArchitectsTableModule;
import com.allthechoices.core.building.ATLCArchitectsTableWorkLogic;
import com.allthechoices.core.item.ATLCItems;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCWallSegment;
import com.ldtteam.domumornamentum.recipe.ModRecipeTypes;
import com.minecolonies.api.crafting.IGenericRecipe;
import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * Phase 3D Stage 4 Cutter Craftability Lab: can a builder actually MAKE the layered wall at the
 * Architect's Table? Kill criterion 8.
 *
 * <p><b>These checks are real.</b> An earlier revision printed "Recipe format verified" from
 * methods that unconditionally {@code return true} — they checked nothing and manufactured a 3/3
 * PASS. A documented honest failure beats a fake pass. Both stubs were deleted on 2026-12-30 and
 * the honest replacement immediately found the real defect (see check 3).
 *
 * <p><b>What check 3 found (bytecode-verified, 2026-12-30):</b> our
 * {@code data/atlc_core/recipe/insulation_board_cutter.json} DOES load — DO's recipe manager holds
 * 81 architects-cutter recipes — but MineColonies'
 * {@code ArchitectsCutterCraftingType.findRecipes} only wraps recipes whose input block implements
 * {@code com.ldtteam.domumornamentum.block.IMateriallyTexturedBlock}, and silently drops every
 * other one. {@code minecraft:white_wool} is not such a block, so the table's path sees 80 and our
 * recipe is invisible to builders no matter how correct the JSON is. A data-only cutter recipe can
 * therefore NEVER be the route builders use; the ATLC role-stack fallback in
 * {@link ATLCArchitectsTableModule} is.
 *
 * <p>Four checks:
 * <ol>
 *   <li>1) The white_wool cutter recipe is loaded into DO's recipe manager (data-only path works).</li>
 *   <li>2) Era gate — insulation_board rejected at era 1, accepted at era 2.</li>
 *   <li>3) Builder reachability is correctly characterized: is the recipe visible through the
 *       table's path, and if not, is the ATLC fallback covering the same inputs?</li>
 *   <li>4) <b>The deliverable:</b> a full table work cycle driven exactly like the builder AI does
 *       it produces a {@code wall_segment} item whose layers run outside→inside.</li>
 * </ol>
 */
public final class ATLCCutterCraftLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC CutterCraftLab] ";
    private static final ResourceLocation WHITE_WOOL =
            ResourceLocation.parse("minecraft:white_wool");

    private ATLCCutterCraftLab() {
    }

    public static void run(final ServerLevel level) {
        if (!ModList.get().isLoaded("domum_ornamentum")) {
            LOGGER.warn(TAG + "Skipped — domum_ornamentum not loaded in the dev run.");
            return;
        }

        LOGGER.info(TAG + "Starting Phase 3D Stage 4 cutter craftability lab...");

        final boolean recipeLoaded = checkRecipeLoadedIntoDo(level);
        final boolean eraGateOk = checkEraGate(level);
        final boolean reachabilityOk = checkBuilderReachability(level);
        final boolean tableCraftsOk = checkTableCraftsWallSegment(level);

        final int passed = (recipeLoaded ? 1 : 0) + (eraGateOk ? 1 : 0)
                + (reachabilityOk ? 1 : 0) + (tableCraftsOk ? 1 : 0);
        final int total = 4;

        if (passed == total) {
            LOGGER.info(TAG + "=== RESULTS: PASS (" + passed + "/" + total + " checks passed) ===");
        } else {
            LOGGER.error(TAG + "=== RESULTS: FAIL (" + passed + "/" + total + " checks passed) ===");
        }
    }

    /**
     * Check 1: the data-only cutter recipe is loaded into DO's own recipe manager. This proves the
     * JSON's folder name, type id and codec keys are all correct — a player at a DO cutter block
     * can use it even when a builder cannot.
     */
    private static boolean checkRecipeLoadedIntoDo(final ServerLevel level) {
        int wool = 0;
        int totalRecipes = 0;
        try {
            for (final var holder : level.getServer().getRecipeManager()
                    .getAllRecipesFor(ModRecipeTypes.ARCHITECTS_CUTTER.get())) {
                totalRecipes++;
                if (WHITE_WOOL.equals(holder.value().getBlockName())) {
                    wool++;
                }
            }
        } catch (final RuntimeException e) {
            LOGGER.error(TAG + "✗ Check 1: DO recipe-manager query threw", e);
            return false;
        }

        LOGGER.info(TAG + "DO recipe manager holds " + totalRecipes + " architects-cutter recipes, "
                + wool + " of them for minecraft:white_wool");

        if (wool == 0) {
            LOGGER.error(TAG + "✗ Check 1: data/atlc_core/recipe/insulation_board_cutter.json did not "
                    + "load into DO's recipe manager at all.");
            return false;
        }
        LOGGER.info(TAG + "✓ Check 1: white_wool cutter recipe is loaded into DO's recipe manager");
        return true;
    }

    /** Check 2: Era gate works — insulation_board rejected at era 1, accepted at era 2. */
    private static boolean checkEraGate(final ServerLevel level) {
        try {
            ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();

            String rejectionMessage = null;
            try {
                catalogs.material("atlc:insulation_board", 1);
            } catch (IllegalArgumentException e) {
                rejectionMessage = e.getMessage();
            }

            if (rejectionMessage == null) {
                LOGGER.warn(TAG + "Era 1 did NOT reject insulation_board — era gate broken");
                return false;
            }

            try {
                catalogs.material("atlc:insulation_board", 2);
            } catch (IllegalArgumentException e) {
                LOGGER.warn(TAG + "Era 2 rejected insulation_board — era gate broken");
                return false;
            }

            LOGGER.info(TAG + "✓ Check 2: Insulation era-gate — era1 rejected=\""
                    + rejectionMessage + "\", era2 accepted");
            return true;
        } catch (Exception e) {
            LOGGER.error(TAG + "Exception checking era gate", e);
            return false;
        }
    }

    /**
     * Check 3: characterize builder reachability honestly.
     *
     * <p>PASSes when either (a) the recipe is visible through the table's crafting type, or
     * (b) it is confirmed absent there AND the ATLC role-stack fallback accepts the same physical
     * inputs — i.e. the limitation is real, understood, and covered. FAILs when the recipe is
     * absent and nothing covers it.
     */
    private static boolean checkBuilderReachability(final ServerLevel level) {
        final List<IGenericRecipe> tablePath = ATLCArchitectsTableWorkLogic.cutterRecipes(level);

        boolean visibleToBuilders = false;
        for (final IGenericRecipe recipe : tablePath) {
            if (recipe.getPrimaryOutput().getItem() == Items.WHITE_WOOL) {
                visibleToBuilders = true;
                break;
            }
        }

        if (visibleToBuilders) {
            LOGGER.info(TAG + "✓ Check 3: white_wool cutter recipe IS visible through the table's "
                    + "crafting type — builders reach it directly");
            return true;
        }

        LOGGER.warn(TAG + "Check 3: white_wool is NOT visible through the table's crafting type ("
                + tablePath.size() + " recipes there). MineColonies' ArchitectsCutterCraftingType "
                + "only wraps DO recipes whose input block implements IMateriallyTexturedBlock, so "
                + "plain-block cutter recipes are dropped for builders while remaining usable by a "
                + "player at the DO cutter block.");

        // The mitigation: the same physical stacks must be craftable through the role-stack path.
        final List<ItemStack> stacks = wallInputs();
        final boolean covered =
                ATLCArchitectsTableWorkLogic.isWallSegmentCraftable(stacks, ATLCCatalogs.loadFromJar());

        if (!covered) {
            LOGGER.error(TAG + "✗ Check 3: the cutter recipe is unreachable for builders AND the "
                    + "ATLC role-stack fallback does not cover the same inputs — builders cannot "
                    + "make an insulated wall at all");
            return false;
        }

        LOGGER.info(TAG + "✓ Check 3: limitation confirmed and covered — the ATLC role-stack "
                + "fallback accepts the same stacks (cobblestone + white_wool + oak_planks + calcite)");
        return true;
    }

    /**
     * Check 4 — the deliverable: drive the Architect's Table exactly the way the builder AI does
     * (beginWork → advanceWork until complete → completeWork) and assert it produces a
     * {@code wall_segment} whose layers run outside→inside with the cladding outermost.
     */
    private static boolean checkTableCraftsWallSegment(final ServerLevel level) {
        final ATLCArchitectsTableModule module = new ATLCArchitectsTableModule();
        module.setLevel(level);
        module.setInputs(wallInputs());

        try {
            module.beginWork();
            if (!module.isWallSegmentMode()) {
                LOGGER.error(TAG + "✗ Check 4: the table did not pick the wall-segment path for a "
                        + "valid role stack — describe()=\"" + module.describe() + "\"");
                return false;
            }

            while (!module.isWorkComplete()) {
                module.advanceWork();
            }
            final List<ItemStack> outputs = module.completeWork();

            if (outputs.size() != 1 || outputs.get(0).getItem() != ATLCItems.WALL_SEGMENT.get()) {
                LOGGER.error(TAG + "✗ Check 4: table produced " + outputs.size() + " stack(s): "
                        + outputs + " — expected exactly one wall_segment");
                return false;
            }

            final ItemStack segment = outputs.get(0);
            final ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            final ATLCWallSegment read = ATLCWallSegmentItem_read(segment, catalogs);
            if (read == null || read.layers().isEmpty()) {
                LOGGER.error(TAG + "✗ Check 4: produced wall_segment carries no readable layer stack");
                return false;
            }

            final String outermost = read.layers().get(0).materialId();
            if (!"atlc:oak_planks".equals(outermost)) {
                LOGGER.error(TAG + "✗ Check 4: outermost layer is " + outermost
                        + ", expected atlc:oak_planks (DEC-055 outside->inside)");
                return false;
            }

            LOGGER.info(TAG + "✓ Check 4: the Architect's Table crafts a wall segment — "
                    + read.layers().size() + " layers, outside->inside = " + materialIds(read)
                    + ", batch quality " + String.format("%.1f", module.getLastBatchQuality())
                    + " (" + module.getLastOutputDesc() + ")");
            return true;
        } catch (final RuntimeException e) {
            LOGGER.error(TAG + "✗ Check 4: table work cycle threw", e);
            return false;
        }
    }

    /** The physical stacks a builder would bring: frame, insulation, cladding, interior finish. */
    private static List<ItemStack> wallInputs() {
        final List<ItemStack> stacks = new ArrayList<>();
        stacks.add(new ItemStack(Items.COBBLESTONE, 4));   // atlc:cobblestone   -> structure
        stacks.add(new ItemStack(Items.WHITE_WOOL, 4));    // atlc:insulation_board
        stacks.add(new ItemStack(Items.OAK_PLANKS, 4));    // atlc:oak_planks    -> exterior_finish
        stacks.add(new ItemStack(Items.CALCITE, 4));       // atlc:calcite       -> interior_finish
        return stacks;
    }

    private static String materialIds(final ATLCWallSegment segment) {
        final StringBuilder sb = new StringBuilder();
        for (final com.allthechoices.core.quality.ATLCRoomInstance.WallLayer layer : segment.layers()) {
            if (sb.length() > 0) {
                sb.append(" -> ");
            }
            sb.append(layer.materialId());
        }
        return sb.toString();
    }

    /** Thin indirection so the read is easy to spot in the check above. */
    private static ATLCWallSegment ATLCWallSegmentItem_read(final ItemStack stack,
                                                            final ATLCCatalogs catalogs) {
        return com.allthechoices.core.item.ATLCWallSegmentItem.readSegment(stack, catalogs);
    }
}
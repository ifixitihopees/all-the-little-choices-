package com.allthechoices.core.compat;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.ldtteam.domumornamentum.recipe.ModRecipeTypes;
import com.minecolonies.api.colony.buildings.modules.IBuildingModule;
import com.minecolonies.api.colony.buildings.modules.ICraftingBuildingModule;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.crafting.IGenericRecipe;
import com.minecolonies.api.crafting.ModCraftingTypes;
import com.minecolonies.api.crafting.registry.CraftingType;
import com.minecolonies.api.util.OptionalPredicate;
import com.minecolonies.apiimp.CommonMinecoloniesAPIImpl;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingSawmill;
import com.mojang.logging.LogUtils;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Phase 3B runtime recon (docs/17_PHASE3B_CUTTER_RECON.md): proves that MineColonies'
 * native Domum Ornamentum (DO) cutter automation is LIVE on a running server — the
 * machinery the Architect's Table (DEC-038) will build on — before that building is
 * designed. Static recon (doc 17) proved the automation exists in code but runs
 * off-screen; this lab proves the runtime half: registry entries, loaded cutter
 * recipes, recipe discovery through the MC crafting type, and the sawmill DO crafting
 * module's live behavior.
 *
 * <p>Pure registry reads + in-memory module instantiation — no world writes, so re-running
 * at every server start is safe. MineColonies + DO-touching: only class-loaded inside the
 * ATLCCore class-presence guards (DEC-013).
 */
public final class ATLCDOReconLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC DO Recon] ";

    private final List<String> results = new ArrayList<>();
    private int passed;
    private int failed;

    /** First cutter recipe discovered, reused by the sawmill compatibility check (KILL 4). */
    private IGenericRecipe sampleRecipe;

    public static void run(final ServerLevel level) {
        new ATLCDOReconLab().execute(level);
    }

    private void execute(final ServerLevel level) {
        LOGGER.info(TAG + "=== Phase 3B DO cutter runtime recon starting ===");
        try {
            checkCutterCraftingTypeRegistered(level);
            checkCutterRecipesLoaded(level);
            checkCutterRecipesDiscoverable(level);
            checkSawmillDomumModule(level);
            checkAllFiveBuildings(level);
        } catch (final RuntimeException e) {
            fail("lab crashed: " + e.getMessage());
            LOGGER.error(TAG + "lab crashed", e);
        }
        report();
    }

    // ---- checks ----

    /**
     * KILL 1: the MC crafting-type registry carries the architects-cutter type.
     * Note: the registry is namespaced 'minecolonies' and entries are registered under the
     * crafting type id's PATH (e.g. 'minecolonies:architects_cutter'), not the full id
     * (which is 'domum_ornamentum:architects_cutter') — so scan by path, not by id.
     */
    private void checkCutterCraftingTypeRegistered(final ServerLevel level) {
        final Registry<CraftingType> registry = level.registryAccess()
                .registryOrThrow(CommonMinecoloniesAPIImpl.CRAFTING_TYPES);
        final String path = ModCraftingTypes.ARCHITECTS_CUTTER_ID.getPath();
        ResourceLocation found = null;
        for (final ResourceLocation key : registry.keySet()) {
            if (key.getPath().equals(path)) {
                found = key;
                break;
            }
        }
        final CraftingType type = found == null ? null : registry.get(found);
        check("KILL 1: cutter crafting type registered", type != null && type == ModCraftingTypes.ARCHITECTS_CUTTER.get(),
                found == null
                        ? "no registry entry with path '" + path + "'"
                        : "key=" + found + " (id=" + ModCraftingTypes.ARCHITECTS_CUTTER_ID + ")");
    }

    /** KILL 2: the server's recipe manager actually loaded DO cutter recipes. */
    private void checkCutterRecipesLoaded(final ServerLevel level) {
        final int recipeCount = level.getServer().getRecipeManager()
                .getAllRecipesFor(ModRecipeTypes.ARCHITECTS_CUTTER.get()).size();
        check("KILL 2: cutter recipes loaded by the server", recipeCount > 0,
                "recipe count=" + recipeCount);
    }

    /** KILL 3: the MC crafting type discovers those recipes as IGenericRecipe + DO-namespace outputs. */
    private void checkCutterRecipesDiscoverable(final ServerLevel level) {
        final List<IGenericRecipe> found = ModCraftingTypes.ARCHITECTS_CUTTER.get()
                .findRecipes(level.getServer().getRecipeManager(), level);
        int doOutputs = 0;
        final List<String> samples = new ArrayList<>();
        for (final IGenericRecipe recipe : found) {
            final ItemStack output = recipe.getPrimaryOutput();
            if (!output.isEmpty()
                    && "domum_ornamentum".equals(BuiltInRegistries.ITEM.getKey(output.getItem()).getNamespace())) {
                doOutputs++;
            }
            if (samples.size() < 3) {
                samples.add(recipe.getRecipeId() + " -> " + output.getItem());
            }
        }
        sampleRecipe = found.isEmpty() ? null : found.get(0);
        check("KILL 3: crafting type discovers cutter recipes", !found.isEmpty(),
                "found=" + found.size() + ", DO-namespace outputs=" + doOutputs
                        + ", samples=" + (samples.isEmpty() ? "none" : samples));
    }

    /** KILL 4: the sawmill's DO crafting module exists, supports the cutter type, accepts recipes, and gates planks. */
    private void checkSawmillDomumModule(final ServerLevel level) {
        final Registry<BuildingEntry> buildings = level.registryAccess()
                .registryOrThrow(CommonMinecoloniesAPIImpl.BUILDINGS);
        final BuildingEntry entry = buildings.getOptional(
                ResourceLocation.fromNamespaceAndPath("minecolonies", "sawmill")).orElse(null);
        if (entry == null) {
            fail("KILL 4: sawmill entry missing");
            return;
        }
        final List<String> keys = new ArrayList<>();
        for (final BuildingEntry.ModuleProducer<?, ?> producer : entry.getModuleProducers()) {
            keys.add(producer.key);
        }
        check("KILL 4a: sawmill has sawmill_do_craft producer", keys.contains("sawmill_do_craft"),
                "keys=" + keys);

        IBuildingModule module = null;
        try {
            module = BuildingEntry.produceModuleWithoutBuilding("sawmill_do_craft");
        } catch (final Throwable t) {
            LOGGER.warn(TAG + "produceModuleWithoutBuilding threw", t);
        }
        check("KILL 4b: sawmill DO module instantiates", module instanceof ICraftingBuildingModule,
                module == null ? "null" : module.getClass().getName());
        if (module instanceof final ICraftingBuildingModule icm) {
            check("KILL 4c: sawmill DO module supports the cutter type",
                    icm.getSupportedCraftingTypes().contains(ModCraftingTypes.ARCHITECTS_CUTTER.get()),
                    "supportedTypes=" + icm.getSupportedCraftingTypes().size());
            check("KILL 4d: sawmill DO module accepts a cutter recipe",
                    sampleRecipe != null && icm.isRecipeCompatible(sampleRecipe),
                    sampleRecipe == null ? "no sample recipe" : "recipe=" + sampleRecipe.getRecipeId());
        }

        final OptionalPredicate<ItemStack> validator = BuildingSawmill.DOCraftingModule.getStaticIngredientValidator();
        final boolean planks = validator.test(Items.OAK_PLANKS.getDefaultInstance()).orElse(false);
        final boolean cobble = validator.test(Items.COBBLESTONE.getDefaultInstance()).orElse(false);
        check("KILL 4e: cutter validator accepts oak planks", planks, "test(oak_planks)=" + planks);
        check("KILL 4f: cutter validator rejects cobblestone", !cobble, "test(cobblestone)=" + cobble);
    }

    /** KILL 5: all five buildings that carry DO automation have their entry + producer. */
    private void checkAllFiveBuildings(final ServerLevel level) {
        final Registry<BuildingEntry> buildings = level.registryAccess()
                .registryOrThrow(CommonMinecoloniesAPIImpl.BUILDINGS);
        final String[][] expected = {
            {"minecolonies:sawmill", "sawmill_do_craft"},
            {"minecolonies:stonemason", "stonemason_do_craft"},
            {"minecolonies:fletcher", "fletcher_do_craft"},
            {"minecolonies:glassblower", "glassblower_do_craft"},
            {"minecolonies:mechanic", "mechanic_do_craft"},
        };
        for (final String[] pair : expected) {
            final BuildingEntry entry = buildings.getOptional(ResourceLocation.parse(pair[0])).orElse(null);
            boolean ok = entry != null;
            final List<String> keys = new ArrayList<>();
            if (entry != null) {
                for (final BuildingEntry.ModuleProducer<?, ?> producer : entry.getModuleProducers()) {
                    keys.add(producer.key);
                }
                ok = keys.contains(pair[1]);
            }
            check("KILL 5: " + pair[0] + " has " + pair[1] + " producer", ok,
                    entry == null ? "no entry" : "keys=" + keys);
        }
    }

    // ---- report ----

    private void check(final String name, final boolean ok, final String detail) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        results.add((ok ? "PASS" : "FAIL") + " | " + name + " | " + detail);
        LOGGER.info(TAG + (ok ? "PASS" : "FAIL") + " | " + name + " | " + detail);
    }

    private void fail(final String name) {
        failed++;
        results.add("FAIL | " + name);
    }

    private void report() {
        LOGGER.info(TAG + "---------------------------------------------");
        for (final String line : results) {
            LOGGER.info(TAG + line);
        }
        LOGGER.info(TAG + "DO RECON: " + (failed == 0 ? "PASS" : "FAIL")
                + " (" + passed + "/" + (passed + failed) + " checks passed)");
        LOGGER.info(TAG + "=== Phase 3B DO cutter runtime recon complete ===");
    }

    private ATLCDOReconLab() {
    }
}
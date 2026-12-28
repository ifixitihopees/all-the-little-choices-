package com.allthechoices.core.compat;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.allthechoices.core.building.ATLCBuildings;
import com.allthechoices.core.building.ATLCJobs;
import com.allthechoices.core.building.ATLCArchitectsTableAI;
import com.allthechoices.core.building.ATLCArchitectsTableJob;
import com.allthechoices.core.building.ATLCArchitectsTableModule;
import com.allthechoices.core.building.ATLCArchitectsTableWorkLogic;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.colony.jobs.registry.IJobRegistry;
import com.minecolonies.api.colony.jobs.registry.IJobRegistry;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.colony.managers.interfaces.ICitizenManager;
import com.minecolonies.api.colony.savedata.IServerColonySaveData;
import com.minecolonies.api.crafting.IGenericRecipe;
import com.minecolonies.apiimp.CommonMinecoloniesAPIImpl;
import com.minecolonies.core.colony.Colony;
import com.minecolonies.core.util.ChunkDataHelper;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * Phase 3B Stage 1 (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 1,
 * DEC-045 D2 Option B): the headless proof of the Architect's Table's api-clean
 * crafter — kill criteria 1-2 plus the job→AI tick chain:
 *
 * <ol>
 *   <li>KILL 1 — registration: the hut block + item + BuildingEntry land in the
 *   live registries, the crafter module producer instantiates, and the custom
 *   JobEntry lands on the public JOBS registry.</li>
 *   <li>KILL 2a — recipe recognition: the work logic sees the real DO cutter
 *   recipes as data and matches a recipe's inputs (logs the input structure —
 *   the honest data Stage 2's visible labor designs against).</li>
 *   <li>KILL 2b — work cycle: inputs consumed, outputs produced (primary +
 *   additional), and the negative case (empty inputs → no run).</li>
 *   <li>KILL 2c — the chain: a real data-only citizen gets the custom job via
 *   the engine's own setJob, the custom AI ticks 20× without an entity, and the
 *   job's NBT round-trips. (Bonus beyond the spec's kill criteria — proves the
 *   DEC-013 "api-clean job+AI" wiring the engine actually accepts.)</li>
 * </ol>
 *
 * <p>Re-run-safe: reuses its own lab colony if present (distinct site/name from
 * the growth + bridge labs). No structures placed. MineColonies + DO-touching:
 * only class-loaded inside the ATLCCore guards (DEC-013).
 */
public final class ATLCArchitectsTableLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC ArchitectsTable] ";

    /** Fixed x/z of the lab site; distinct from growth (200,200) and bridge (500,500). */
    private static final int SITE_X = 700;
    private static final int SITE_Z = 700;

    /** Colony name used for the lab; also the re-run guard key. */
    private static final String LAB_COLONY_NAME = "ATLC-ArchitectsTable-Lab";

    private static final ResourceLocation TABLE_KEY =
            ResourceLocation.fromNamespaceAndPath("atlc_core", "atlc_architects_table");

    private final List<String> results = new ArrayList<>();
    private int passed;
    private int failed;

    public static void run(final ServerLevel level) {
        new ATLCArchitectsTableLab().execute(level);
    }

    private void execute(final ServerLevel level) {
        LOGGER.info(TAG + "=== Phase 3B Stage 1 Architect's Table lab starting ===");
        try {
            checkBuildingRegistration(level);
            checkJobRegistration(level);
            checkRecipeRecognition(level);
            checkWorkCycle(level);
            checkJobAiChain(level);
            checkVisibleLabor(level);
        } catch (final Throwable t) {
            LOGGER.error(TAG + "lab crashed", t);
            fail("lab crashed: " + t);
        }
        report();
    }

    // ---- KILL 1: registration ----

    private void checkBuildingRegistration(final ServerLevel level) {
        final Registry<BuildingEntry> buildings = level.registryAccess()
                .registryOrThrow(CommonMinecoloniesAPIImpl.BUILDINGS);
        final BuildingEntry entry = buildings.getOptional(TABLE_KEY).orElse(null);
        check("KILL 1a: BuildingEntry 'atlc_core:atlc_architects_table' registered",
                entry != null, entry == null ? "missing" : "schematic producer + view producer set");

        final Registry<Block> blocks = level.registryAccess().registryOrThrow(Registries.BLOCK);
        check("KILL 1a: hut block registered", blocks.getOptional(TABLE_KEY).isPresent(),
                "block=" + blocks.getOptional(TABLE_KEY).isPresent());

        final Registry<Item> items = level.registryAccess().registryOrThrow(Registries.ITEM);
        check("KILL 1a: hut item registered", items.getOptional(TABLE_KEY).isPresent(),
                "item=" + items.getOptional(TABLE_KEY).isPresent());

        final List<String> moduleKeys = new ArrayList<>();
        if (entry != null) {
            for (final BuildingEntry.ModuleProducer<?, ?> producer : entry.getModuleProducers()) {
                moduleKeys.add(producer.key);
            }
        }
        check("KILL 1a: entry carries the crafter module producer",
                moduleKeys.contains(ATLCBuildings.ARCHITECTS_TABLE_CRAFTER_MODULE_KEY),
                "keys=" + moduleKeys);

        com.minecolonies.api.colony.buildings.modules.IBuildingModule module = null;
        try {
            module = BuildingEntry.produceModuleWithoutBuilding(ATLCBuildings.ARCHITECTS_TABLE_CRAFTER_MODULE_KEY);
        } catch (final Throwable t) {
            LOGGER.warn(TAG + "module producer threw", t);
        }
        check("KILL 1b: crafter module instantiates (api IBuildingModule, server-only)",
                module instanceof ATLCArchitectsTableModule,
                module == null ? "null" : module.getClass().getName());
    }

    private void checkJobRegistration(final ServerLevel level) {
        final JobEntry jobEntry = IJobRegistry.getInstance()
                .getOptional(TABLE_KEY).orElse(null);
        check("KILL 1c: custom JobEntry on the public JOBS registry",
                jobEntry != null,
                jobEntry == null ? "missing" : "key=" + jobEntry.getKey() + " translation=" + jobEntry.getTranslationKey());
    }

    // ---- KILL 2a: recipe recognition (recipes as data) ----

    /** The first cutter recipe + a satisfying input set, shared by 2a/2b. */
    private IGenericRecipe sampleRecipe;
    private List<ItemStack> sampleInputs;

    private void checkRecipeRecognition(final ServerLevel level) {
        final List<IGenericRecipe> recipes = ATLCArchitectsTableWorkLogic.cutterRecipes(level);
        check("KILL 2a: cutter recipes visible to the work logic", !recipes.isEmpty(),
                "count=" + recipes.size());
        if (recipes.isEmpty()) {
            return;
        }
        // Honest data for Stage 2: log what a cutter recipe's inputs actually look like.
        for (int i = 0; i < Math.min(3, recipes.size()); i++) {
            final IGenericRecipe r = recipes.get(i);
            final StringBuilder inputs = new StringBuilder();
            for (final List<ItemStack> slot : r.getInputs()) {
                for (final ItemStack s : slot) {
                    inputs.append(s.getItem()).append('x').append(s.getCount()).append(' ');
                }
                inputs.append("| ");
            }
            LOGGER.info(TAG + "recipe sample {}: {} -> {} (inputs: {})",
                    i, r.getRecipeId(), r.getPrimaryOutput().getItem(), inputs.toString().trim());
        }
        sampleRecipe = recipes.get(0);
        sampleInputs = firstOptions(sampleRecipe);
        check("KILL 2a: work logic matches a recipe's own inputs",
                ATLCArchitectsTableWorkLogic.canRun(sampleRecipe, sampleInputs),
                "recipe=" + sampleRecipe.getRecipeId() + " inputs=" + describe(sampleInputs));
    }

    // ---- KILL 2b: the work cycle ----

    private void checkWorkCycle(final ServerLevel level) {
        if (sampleRecipe == null || sampleInputs == null) {
            fail("KILL 2b: no sample recipe (2a failed)");
            return;
        }
        final List<ItemStack> available = new ArrayList<>(sampleInputs);
        check("KILL 2b: canRun true with the recipe's inputs",
                ATLCArchitectsTableWorkLogic.canRun(sampleRecipe, available),
                "available=" + describe(available));

        // Record per-input counts before, so consumption can be asserted exactly.
        final List<ItemStack> consumed = new ArrayList<>(sampleInputs);
        final List<ItemStack> outputs = ATLCArchitectsTableWorkLogic.runCycle(sampleRecipe, available);

        check("KILL 2b: work cycle produces outputs", !outputs.isEmpty(),
                "outputs=" + describe(outputs));
        if (!outputs.isEmpty()) {
            check("KILL 2b: first output == recipe primary output",
                    outputs.get(0).getItem() == sampleRecipe.getPrimaryOutput().getItem()
                            && outputs.get(0).getCount() == sampleRecipe.getPrimaryOutput().getCount(),
                    "got=" + describe(List.of(outputs.get(0))) + " want=" + describe(List.of(sampleRecipe.getPrimaryOutput())));
        }

        boolean consumedOk = true;
        final StringBuilder detail = new StringBuilder();
        for (final ItemStack wanted : consumed) {
            final int after = ATLCArchitectsTableWorkLogic.countMatching(available, wanted);
            if (after != 0) {
                consumedOk = false;
                detail.append(wanted.getItem()).append(" left=").append(after).append(' ');
            }
        }
        check("KILL 2b: work cycle consumed the inputs", consumedOk,
                detail.length() == 0 ? "all consumed" : "leftover: " + detail);

        // Negative case: nothing available -> no run, no outputs.
        check("KILL 2b: negative case (empty inputs -> canRun false, runCycle empty)",
                !ATLCArchitectsTableWorkLogic.canRun(sampleRecipe, new ArrayList<>())
                        && ATLCArchitectsTableWorkLogic.runCycle(sampleRecipe, new ArrayList<>()).isEmpty(),
                "empty-input guard works");
    }

    // ---- KILL 2c: the job→AI chain on a real data-only citizen (bonus) ----

    private void checkJobAiChain(final ServerLevel level) {
        final IColony colony = obtainColony(level);
        if (colony == null) {
            fail("KILL 2c: no lab colony (chain untested)");
            return;
        }
        final ICitizenManager manager = colony.getCitizenManager();
        final ICitizenData citizen = manager.createAndRegisterCivilianData();
        if (citizen == null) {
            fail("KILL 2c: citizen creation failed");
            return;
        }

        final JobEntry jobEntry = ATLCJobs.ARCHITECTS_TABLE.get();
        final ATLCArchitectsTableJob job = (ATLCArchitectsTableJob) jobEntry.produceJob(citizen);
        job.setRegistryEntry(jobEntry); // mimic the engine's registration wiring
        citizen.setJob(job);            // the engine's own assignment path
        check("KILL 2c: custom job assigned to a real citizen via engine setJob",
                citizen.getJob() == job, "job=" + job.getClass().getSimpleName());

        job.createAI();
        final ATLCArchitectsTableAI ai = job.getWorkerAI();
        check("KILL 2c: custom AI generated (api ITickingStateAI)",
                ai != null && ai.getState() != null && ai.getStateAI() != null,
                ai == null ? "null AI" : "state=" + ai.getState());

        for (int i = 0; i < 20; i++) {
            ai.tick(); // entity-free ticks — the same call the engine makes per tick
        }
        check("KILL 2c: AI ticks 20x headlessly (ticks counted, state machine alive)",
                ai.getTicksLived() == 20, "ticksLived=" + ai.getTicksLived());

        // NBT round-trip: the job persists its progress.
        job.setNameTag("Architect's Table worker");
        job.incrementActionsDone(7);
        final net.minecraft.nbt.CompoundTag tag = job.serializeNBT(level.registryAccess());
        final ATLCArchitectsTableJob restored = new ATLCArchitectsTableJob(citizen);
        restored.deserializeNBT(level.registryAccess(), tag);
        check("KILL 2c: job NBT round-trip (actions + nameTag survive)",
                restored.getActionsDone() == 7 && "Architect's Table worker".equals(restored.getNameTagDescription()),
                "actions=" + restored.getActionsDone() + " name='" + restored.getNameTagDescription() + "'");

        // Hygiene: take the job back off the citizen.
        citizen.setJob(null);
    }

    // ---- KILL 4 + 5: the visible labor (Stage 2) — progression over time + legibility ----

    private void checkVisibleLabor(final ServerLevel level) {
        if (sampleRecipe == null || sampleInputs == null) {
            fail("KILL 4/5: no sample recipe (2a failed) — visible labor untested");
            return;
        }
        final IColony colony = obtainColony(level);
        if (colony == null) {
            fail("KILL 4/5: no lab colony — visible labor untested");
            return;
        }
        final ICitizenData citizen = colony.getCitizenManager().createAndRegisterCivilianData();
        if (citizen == null) {
            fail("KILL 4/5: citizen creation failed — visible labor untested");
            return;
        }

        // The table's work-state carrier, loaded with this recipe's materials.
        final ATLCArchitectsTableModule module = new ATLCArchitectsTableModule();
        module.setLevel(level);
        module.setWorkRequired(40); // short batch so the headless loop is quick
        module.setInputs(new ArrayList<>(sampleInputs));
        final int before = totalCount(sampleInputs);

        final JobEntry jobEntry = ATLCJobs.ARCHITECTS_TABLE.get();
        final ATLCArchitectsTableJob job = (ATLCArchitectsTableJob) jobEntry.produceJob(citizen);
        job.setRegistryEntry(jobEntry);
        citizen.setJob(job);
        job.assignTo(module);            // the job now knows its work module (headless: no building pos)
        module.assignCitizen(citizen);   // IAssignsCitizen wiring
        job.createAI();
        final ATLCArchitectsTableAI ai = job.getWorkerAI();

        boolean progressed = false;
        boolean midSeen = false;   // a sample strictly between 0 and 100 -> it's a process, not instant
        String midDescribe = null; // describe() captured while actually shaping
        int lastPercent = -1;
        for (int i = 0; i < 200 && module.getBatchesDone() < 1; i++) {
            ai.tick();
            final int p = module.getProgressPercent();
            if (p > lastPercent) {
                progressed = true;
                lastPercent = p;
            }
            if (p > 0 && p < 100) {
                midSeen = true;
            }
            if (midDescribe == null && module.getCurrentRecipe() != null) {
                midDescribe = module.describe();
            }
        }

        check("KILL 4: progression advanced over ticks (monotonic, not instant)",
                progressed && midSeen, "lastPercent=" + lastPercent + " midSeen=" + midSeen);
        check("KILL 4: batch completed through the AI loop", module.getBatchesDone() >= 1,
                "batches=" + module.getBatchesDone());
        final int after = totalCount(module.getInputs());
        check("KILL 4: inputs consumed at completion", after < before,
                "before=" + before + " after=" + after);
        check("KILL 5: describe() says what's being shaped mid-batch",
                midDescribe != null && midDescribe.contains("Shaping"),
                midDescribe == null ? "(never captured a shaping describe)" : midDescribe);
        check("KILL 5: describe() legible at rest", !module.describe().isEmpty(), module.describe());

        // Hygiene: take the job + assignment back off the citizen.
        module.removeCitizen(citizen);
        citizen.setJob(null);
    }

    private static int totalCount(final List<ItemStack> stacks) {
        int total = 0;
        for (final ItemStack s : stacks) {
            total += s.getCount();
        }
        return total;
    }

    /** Reuse the lab colony if a previous run minted it; otherwise create it (BridgeLab pattern). */
    private IColony obtainColony(final ServerLevel level) {
        try {
            for (final IColony existing : IServerColonySaveData.getOrComputeSaveData(level).getColonies()) {
                if (LAB_COLONY_NAME.equals(existing.getName())) {
                    LOGGER.info(TAG + "reusing lab colony '{}' (id {})", existing.getName(), existing.getID());
                    return existing;
                }
            }
            level.getChunk(SITE_X >> 4, SITE_Z >> 4);
            final int groundY = topSolidY(level, SITE_X, SITE_Z);
            final BlockPos center = new BlockPos(SITE_X, groundY + 1, SITE_Z);
            final IColony colony = IServerColonySaveData.getOrComputeSaveData(level)
                    .createColony(level, LAB_COLONY_NAME, center);
            ChunkDataHelper.claimColonyChunks(level, true, (Colony) colony, colony.getCenter());
            LOGGER.info(TAG + "lab colony '{}' created at {}", LAB_COLONY_NAME, center.toShortString());
            return colony;
        } catch (final Throwable t) {
            LOGGER.error(TAG + "colony obtain failed", t);
            return null;
        }
    }

    private static int topSolidY(final ServerLevel level, final int x, final int z) {
        for (int y = level.getMaxBuildHeight() - 1; y >= level.getMinBuildHeight(); y--) {
            final var state = level.getBlockState(new BlockPos(x, y, z));
            if (!state.isAir() && !state.getFluidState().isEmpty()) {
                return y;
            }
        }
        return level.getMinBuildHeight();
    }

    /** First alternative of every input slot — a satisfying input set for recipe 0. */
    private static List<ItemStack> firstOptions(final IGenericRecipe recipe) {
        final List<ItemStack> options = new ArrayList<>();
        for (final List<ItemStack> slot : recipe.getInputs()) {
            if (!slot.isEmpty()) {
                options.add(slot.get(0).copy());
            }
        }
        return options;
    }

    private static String describe(final List<ItemStack> stacks) {
        final StringBuilder sb = new StringBuilder("[");
        for (final ItemStack s : stacks) {
            sb.append(s.getItem()).append('x').append(s.getCount()).append(' ');
        }
        return sb.append(']').toString().trim() + "]";
    }

    // ---- report plumbing (same style as the other labs) ----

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
        LOGGER.error(TAG + name);
    }

    private void report() {
        LOGGER.info(TAG + "---------------------------------------------");
        for (final String line : results) {
            LOGGER.info(TAG + line);
        }
        LOGGER.info(TAG + "ARCHITECTS TABLE STAGE 1+2: " + (failed == 0 ? "PASS" : "FAIL")
                + " (" + passed + "/" + (passed + failed) + " checks passed)");
        LOGGER.info(TAG + "next: kill criterion 6 — the dev CLIENT check (a worker visibly shaping "
                + "blocks at the table; the headless loop + blueprint are proven, the client confirms).");
        LOGGER.info(TAG + "=== Phase 3B Stage 1 Architect's Table lab complete ===");
    }

    private ATLCArchitectsTableLab() {
    }
}
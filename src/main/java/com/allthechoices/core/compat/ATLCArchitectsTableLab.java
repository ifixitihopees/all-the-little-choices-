package com.allthechoices.core.compat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;

import com.allthechoices.core.building.ATLCBlocks;
import com.allthechoices.core.building.ATLCBuildings;
import com.allthechoices.core.building.ATLCJobs;
import com.allthechoices.core.building.ATLCArchitectsTableAI;
import com.allthechoices.core.building.ATLCArchitectsTableJob;
import com.allthechoices.core.building.ATLCArchitectsTableModule;
import com.allthechoices.core.building.ATLCArchitectsTableWorkLogic;
import com.allthechoices.core.building.ATLCTableWorkState;
import com.allthechoices.core.colony.ATLCStatusSavedData;
import com.allthechoices.core.item.ATLCDataComponents;
import com.allthechoices.core.quality.ATLCBatchQuality;
import com.allthechoices.core.quality.ATLCCitizenStats;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blockentities.interfaces.IBlueprintDataProviderBE;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.placement.BlockPlacementResult;
import com.ldtteam.structurize.placement.StructurePhasePlacementResult;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.CreativeStructureHandler;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.colony.jobs.registry.IJobRegistry;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.colony.managers.interfaces.ICitizenManager;
import com.minecolonies.api.colony.savedata.IServerColonySaveData;
import com.minecolonies.api.crafting.IGenericRecipe;
import com.minecolonies.api.util.constant.ColonyConstants;
import com.minecolonies.apiimp.CommonMinecoloniesAPIImpl;
import com.minecolonies.core.colony.Colony;
import com.minecolonies.core.colony.jobs.AbstractJob;
import com.minecolonies.core.entity.ai.workers.AbstractEntityAIBasic;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import com.minecolonies.core.util.ChunkDataHelper;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Phase 3B Stage 1-4 (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 1-4,
 * DEC-045 D2 Option B): the headless proof of the Architect's Table crafter, the
 * in-world visible-labor proof (kill criterion 6), batch quality on output (kill 3),
 * and the layered-component catalog coverage map (kill 8):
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
 *   <li>KILL 2c — the chain: a real data-only citizen gets the engine-native
 *   custom job (a core {@link AbstractJob} subclass — Stage 2 finding: the
 *   engine only ticks an AI that is a core {@link AbstractEntityAIBasic} via the
 *   WORK-state instanceof gate) via the engine's own setJob, and the job's NBT
 *   round-trips (nameTag is NOT engine-persisted — checked honestly).</li>
 *   <li>KILL 4/5 — the visible labor: the module work loop progresses over
 *   ticks (monotonic, not instant), completes a batch, consumes inputs, and
 *   describes itself legibly mid-batch and at rest. The engine-driven AI path
 *   (job→AI→citizen walking) is proven in-world by {@link #tickInWorldVerify()}.
 *   </li>
 *   <li>KILL 3 — batch quality (Stage 3, DEC-043/051): a master worker's batch
 *   outscores an apprentice's (skill drives quality, stamped on the output stack
 *   as a data component); mid-batch {@code describe()} names the quality tier;
 *   and labor grows skill (batches earn woodwork xp in the ledger).</li>
 *   <li>KILL 8 — layered-component coverage (Stage 4, DEC-037 §2): every producible
 *   DO cutter output maps onto a wall-assembly layer (framing, shingles, panels,
 *   openings, masonry, lighting, vanilla shapes); the insulation GAP (0 producible)
 *   is confirmed and the data-only plan committed in docs/18.</li>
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

    /** Max ring radius for the dry-site scan around the fixed lab site (see findDrySite). */
    private static final int LAB_SITE_MAX_RADIUS = 32;

    /** Colony name used for the lab; also the re-run guard key. */
    private static final String LAB_COLONY_NAME = "ATLC-ArchitectsTable-Lab";

    private static final ResourceLocation TABLE_KEY =
            ResourceLocation.fromNamespaceAndPath("atlc_core", "atlc_architects_table");

    /**
     * A never-timeout chunk ticket whose only job is to keep the lab's chunks in
     * entity-ticking range so the worker never freezes mid-labor. Unknown to MineColonies
     * (its colony-chunk unloader only removes its own KEEP_LOADED tickets) and timeout 0
     * (vanilla never purges it). See {@link #ensureEntityTickTicket}.
     */
    private static final TicketType<ChunkPos> ATLC_ENTITY_TICKET_TYPE = TicketType.create(
            "atlc:entity_tick", Comparator.comparingLong(ChunkPos::toLong));

    private final List<String> results = new ArrayList<>();
    private int passed;
    private int failed;

    // ---- Stage 2 deferred citizen spawn (kill criterion 6) ----
    // The entity spawn is gated by the colony chunk being entity-ticking
    // (WorldUtil.isEntityBlockLoaded -> ServerLevel.isPositionEntityTicking), which is
    // NOT true at ServerStarted for a far-away lab colony on a playerless server: there
    // is no player ticket, and MineColonies only applies its keep-loaded ticket on later
    // ticks. Hold the scene context here and retry on server ticks until the chunk ticks
    // — which happens when a player connects (dev client) or the keep-loaded ticket we
    // add is processed. Static: one lab scene at a time; driven by ATLCCore's
    // ServerTickEvent.Post listener (inside the MineColonies + DO guard).

    private static ServerLevel pendingLevel;
    private static IColony pendingColony;
    private static ICitizenData pendingData;
    private static IBuilding pendingBuilding;
    private static BlockPos pendingSite;
    private static int pendingGroundY;
    private static List<ItemStack> pendingInputs;
    private static int pendingTicks;
    private static boolean pendingActive;

    private static final int SPAWN_RETRY_INTERVAL = 40;     // ticks between spawn attempts
    private static final int SPAWN_WAIT_LOG_INTERVAL = 600; // ticks between "still waiting" logs
    private static final int SPAWN_GIVEUP_TICKS = 24000;    // ~20 min at 20 tps

    // ---- Stage 2 in-world verification (kill criterion 6, server-side proof) ----
    // After the worker is assigned (engine-native order), the engine's citizen state
    // machine should reach WORK (AI instanceof AbstractEntityAIBasic gate) and tick our
    // AI. Measured cadence 2026-12-28: ~1 AI tick per ~141 server ticks. This phase logs
    // the proof milestones ONCE each — "AI alive", "walking", "arrived — shaping", "batch
    // complete" — plus telemetry every 200 ticks, and holds the day/weather back so the
    // engine's sleep/rain gates cannot interrupt the labor mid-proof. If the window
    // expires, the give-up diagnostic reports the measured cadence + ETA.

    private static ATLCArchitectsTableModule verifyModule;
    private static ATLCArchitectsTableAI verifyAI;
    private static ICitizenData verifyTarget;
    private static int verifyTicks;
    private static boolean verifyActive;
    private static boolean verifyAliveLogged;
    private static boolean verifyWalkingLogged;
    private static boolean verifyArrivedLogged;
    private static boolean verifyBatchLogged;
    private static int verifyMidPercent;
    private static int verifyLastAiTicks; // telemetry delta baseline
    private static int reassertCount;     // how many times the entity-tick ticket was re-asserted

    // Measured 2026-12-28: the engine ticks our AI ~1 time per ~141 server ticks, so a
    // 60-step batch needs ~8500 ticks of shaping on top of the walk. The window covers
    // that with margin (~11.7 min at 20 tps).
    private static final int VERIFY_WINDOW_TICKS = 14000;

    // How often (server ticks) the verifier re-asserts the entity-tick ticket for the
    // worker's current chunk, so a chunk-ticket removal can never freeze the labor for long.
    private static final int TICKET_REASSERT_INTERVAL = 20;

    public static void run(final ServerLevel level) {
        new ATLCArchitectsTableLab().execute(level);
    }

    private void execute(final ServerLevel level) {
        LOGGER.info(TAG + "=== Phase 3B Architect's Table lab (Stage 1-4) starting ===");
        try {
            checkBuildingRegistration(level);
            checkJobRegistration(level);
            checkRecipeRecognition(level);
            checkWorkCycle(level);
            checkJobAiChain(level);
            checkVisibleLabor(level);
            checkBatchQuality(level);
            checkLayeredComponentCoverage(level);
            setupInWorldScene(level);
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
        check("KILL 2c: job is engine-native (core AbstractJob subclass)",
                job instanceof AbstractJob, "class=" + job.getClass().getSimpleName());
        citizen.setJob(job);            // the engine's own assignment path
        check("KILL 2c: custom job assigned to a real citizen via engine setJob",
                citizen.getJob() == job, "job=" + job.getClass().getSimpleName());

        // NBT round-trip: the job persists its progress. NOTE (bytecode-verified
        // 2026-12-28): AbstractJob does NOT persist nameTag, and workBuildingPos is
        // null on a fresh job — serializeNBT null-checks it and deserializeNBT
        // contains-checks the tag, so the round-trip is safe either way.
        job.setNameTag("Architect's Table worker");
        job.incrementActionsDone(7);
        final net.minecraft.nbt.CompoundTag tag = job.serializeNBT(level.registryAccess());
        final ATLCArchitectsTableJob restored = new ATLCArchitectsTableJob(citizen);
        restored.deserializeNBT(level.registryAccess(), tag);
        check("KILL 2c: job NBT round-trip (actionsDone survives; nameTag is engine-dropped)",
                restored.getActionsDone() == 7 && restored.getNameTagDescription().isEmpty(),
                "actions=" + restored.getActionsDone() + " name='" + restored.getNameTagDescription() + "'");

        // The AI-creation + engine-tick path (the real kill 2c) needs a live entity:
        // the core AI base class throws without one (AbstractAISkeleton ctor), so the
        // headless lab cannot create it. It is proven in-world instead (kill 6):
        // assignWorker -> engine AI attach -> the WORK-state gate -> AI ticks.

        // Hygiene: take the job back off the citizen.
        citizen.setJob(null);
    }

    // ---- KILL 4 + 5: the visible labor (Stage 2) — progression over time + legibility ----

    private void checkVisibleLabor(final ServerLevel level) {
        if (sampleRecipe == null || sampleInputs == null) {
            fail("KILL 4/5: no sample recipe (2a failed) — visible labor untested");
            return;
        }

        // Drive the table's work-state carrier directly — the same loop the AI's
        // tick() drives in-world (INIT -> beginWork -> advanceWork x N ->
        // completeWork). The engine-driven AI path is proven in-world (kill 6);
        // this headless proof isolates the progression logic itself.
        final ATLCArchitectsTableModule module = new ATLCArchitectsTableModule();
        module.setLevel(level);
        module.setWorkRequired(40); // short batch so the headless loop is quick
        module.setInputs(new ArrayList<>(sampleInputs));
        final int before = totalCount(sampleInputs);

        module.beginWork();
        check("KILL 4/5: recipe matched for the sample inputs",
                module.getCurrentRecipe() != null,
                module.getCurrentRecipe() == null ? "no recipe matched" : module.describe());

        boolean progressed = false;
        boolean midSeen = false;   // a sample strictly between 0 and 100 -> it's a process, not instant
        String midDescribe = null; // describe() captured while actually shaping
        int lastPercent = -1;
        for (int i = 0; i < module.getWorkRequired() + 10; i++) {
            module.advanceWork();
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
        check("KILL 4: batch complete after workRequired ticks", module.isWorkComplete(),
                "progress=" + module.getWorkProgress() + "/" + module.getWorkRequired());
        final List<ItemStack> outputs = module.completeWork();
        check("KILL 4: batch completed through the work loop", module.getBatchesDone() >= 1,
                "batches=" + module.getBatchesDone() + " outputs=" + describe(outputs));
        final int after = totalCount(module.getInputs());
        check("KILL 4: inputs consumed at completion", after < before,
                "before=" + before + " after=" + after);
        // Stage 3 (kill 3, untracked path): no citizen assigned -> honest default batch
        // (skill 0 + neutral tools/facility/era 50 = 30.0, DEC-043/051). Untracked labor
        // still carries a batch, so downstream room quality never sees a null by accident.
        final Float untrackedQ = outputs.isEmpty() ? null
                : outputs.get(0).get(ATLCDataComponents.batchQuality());
        check("KILL 3: untracked batch carries the honest default quality (30.0)",
                untrackedQ != null && Math.abs(untrackedQ - 30.0f) < 0.01f,
                "component=" + untrackedQ);
        check("KILL 5: describe() says what's being shaped mid-batch",
                midDescribe != null && midDescribe.contains("Shaping"),
                midDescribe == null ? "(never captured a shaping describe)" : midDescribe);
        check("KILL 5: describe() legible at rest", !module.describe().isEmpty(), module.describe());
    }

    // ---- KILL 3: batch quality on output (Stage 3, DEC-043/DEC-051) ----

    /**
     * The batch quality a master worker's batch must beat an apprentice's by (kill 3).
     * With neutral tools/facility/era, DEC-043 predicts ~34.0 (L1) vs ~70.0 (L10), Δ36 —
     * a +10 threshold is robust to the exact skill curve.
     */
    private static final double BATCH_SKILL_SEPARATION = 10.0;

    private void checkBatchQuality(final ServerLevel level) {
        if (sampleInputs == null) {
            fail("KILL 3: no sample inputs (2a failed) — batch quality untested");
            return;
        }
        final IColony colony = obtainColony(level);
        if (colony == null) {
            fail("KILL 3: no lab colony — batch quality untested");
            return;
        }
        final ICitizenManager manager = colony.getCitizenManager();
        final ICitizenData apprentice = manager.createAndRegisterCivilianData();
        final ICitizenData master = manager.createAndRegisterCivilianData();
        if (apprentice == null || master == null) {
            fail("KILL 3: citizen creation failed — batch quality untested");
            return;
        }

        // Seed known woodwork xp: apprentice 100 (-> L1), master 5000 (-> L10).
        final ATLCStatusSavedData saved = ATLCStatusSavedData.get(level);
        seedWoodworkXp(saved, colony.getID(), apprentice.getId(), 100.0);
        seedWoodworkXp(saved, colony.getID(), master.getId(), 5000.0);

        final double apprenticeQ = runTrackedBatch(level, apprentice);
        final double masterQ = runTrackedBatch(level, master);
        check("KILL 3: master batch outscores apprentice batch (skill drives batch quality)",
                masterQ > apprenticeQ + BATCH_SKILL_SEPARATION,
                String.format("apprentice=%.1f master=%.1f delta=%.1f (expect ~34.0 vs ~70.0, DEC-043)",
                        apprenticeQ, masterQ, masterQ - apprenticeQ));

        // Kill 5 extension: mid-batch describe() names the quality tier.
        final ATLCArchitectsTableModule module = new ATLCArchitectsTableModule();
        module.setLevel(level);
        module.setWorkRequired(20);
        module.setInputs(copyStacks(sampleInputs));
        module.assignCitizen(master);
        module.beginWork();
        module.advanceWork();
        final ATLCBatchQuality batch = module.getCurrentBatch();
        final String midDesc = module.describe();
        check("KILL 5: mid-batch describe() names the batch quality tier",
                batch != null && midDesc.contains("Shaping")
                        && midDesc.contains(ATLCBatchQuality.tierName(batch.quality())),
                midDesc);

        // Bonus: labor grows skill — 10 more batches raise the apprentice's ledger xp by +100.
        final double xpBefore = saved.store().getCitizenStats(colony.getID(), apprentice.getId())
                .skillXp(ATLCCitizenStats.SKILL_WOODWORK);
        for (int i = 0; i < 10; i++) {
            runTrackedBatch(level, apprentice);
        }
        final double xpAfter = saved.store().getCitizenStats(colony.getID(), apprentice.getId())
                .skillXp(ATLCCitizenStats.SKILL_WOODWORK);
        check("KILL 3 bonus: labor grows skill (10 batches -> +100 woodwork xp in the ledger)",
                Math.abs((xpAfter - xpBefore) - 100.0) < 0.001,
                "xp " + xpBefore + " -> " + xpAfter);
    }

    /**
     * Run one full tracked batch (worker assigned) on a fresh module and return the batch
     * quality that landed on the first output stack (kill 3). Deep-copies the sample inputs
     * so consumption never mutates the shared sample.
     */
    private double runTrackedBatch(final ServerLevel level, final ICitizenData worker) {
        final ATLCArchitectsTableModule module = new ATLCArchitectsTableModule();
        module.setLevel(level);
        module.setWorkRequired(20);
        module.setInputs(copyStacks(sampleInputs));
        module.assignCitizen(worker);
        module.beginWork();
        for (int i = 0; i < module.getWorkRequired(); i++) {
            module.advanceWork();
        }
        final List<ItemStack> outputs = module.completeWork();
        if (outputs.isEmpty()) {
            return -1.0;
        }
        final Float q = outputs.get(0).get(ATLCDataComponents.batchQuality());
        return q == null ? -1.0 : q;
    }

    private static List<ItemStack> copyStacks(final List<ItemStack> stacks) {
        final List<ItemStack> copies = new ArrayList<>();
        for (final ItemStack s : stacks) {
            copies.add(s.copy());
        }
        return copies;
    }

    private static void seedWoodworkXp(final ATLCStatusSavedData saved, final int colonyId,
            final int citizenId, final double xp) {
        final ATLCCitizenStats stats = new ATLCCitizenStats();
        stats.addSkillXp(ATLCCitizenStats.SKILL_WOODWORK, xp);
        saved.store().putCitizenStats(colonyId, citizenId, stats);
    }

    // ---- KILL 8: layered-component catalog coverage (Stage 4, DEC-037 §2) ----

    /**
     * Map every producible DO cutter output onto its DEC-037 §2 wall-assembly layer and
     * prove the catalog covers the layered-blocks direction (kill 8). The insulation GAP
     * (0 producible) is asserted and the data-only plan committed in docs/18; the
     * unclassified==0 check is the drift tripwire — if DO ever adds (or renames) an output
     * this doesn't recognize, the lab fails loudly and forces a doc/keyword update.
     */
    private void checkLayeredComponentCoverage(final ServerLevel level) {
        final List<IGenericRecipe> recipes = ATLCArchitectsTableWorkLogic.cutterRecipes(level);
        if (recipes.isEmpty()) {
            fail("KILL 8: no cutter recipes — coverage untested");
            return;
        }
        final Map<String, List<String>> byLayer = new LinkedHashMap<>();
        final List<String> unclassified = new ArrayList<>();
        for (final IGenericRecipe recipe : recipes) {
            final String path = BuiltInRegistries.ITEM
                    .getKey(recipe.getPrimaryOutput().getItem()).getPath();
            final String layer = classifyLayer(path);
            if (layer == null) {
                unclassified.add(path);
            } else {
                byLayer.computeIfAbsent(layer, k -> new ArrayList<>()).add(path);
            }
        }
        final StringBuilder map = new StringBuilder();
        for (final Map.Entry<String, List<String>> e : byLayer.entrySet()) {
            map.append(e.getKey()).append('=').append(e.getValue().size()).append(' ');
        }
        LOGGER.info(TAG + "layer coverage map (recipes per DEC-037 §2 layer): {} | unclassified={}",
                map.toString().trim(), unclassified.size());

        final int framing = byLayer.getOrDefault("FRAMING_STRUCTURE", List.of()).size();
        final int shingles = byLayer.getOrDefault("SHINGLES_ROOF", List.of()).size();
        final int insulation = byLayer.getOrDefault("INSULATION", List.of()).size();

        check("KILL 8a: framing components are producible (the wall skeleton)",
                framing > 0, "framing recipes=" + framing);
        check("KILL 8b: shingle/roof components are producible",
                shingles > 0, "shingle recipes=" + shingles);
        check("KILL 8c: insulation GAP confirmed (0 producible — data-only plan in docs/18)",
                insulation == 0,
                insulation == 0
                        ? "no insulation in the DO cutter catalog — era-gated datapack plan in docs/18"
                        : "DO now ships insulation (" + insulation + ") — update the docs/18 gap plan");
        check("KILL 8d: every cutter output maps to a layer (no drift)",
                unclassified.isEmpty(),
                unclassified.isEmpty() ? "all " + recipes.size() + " recipes classified"
                        : "UNCLASSIFIED: " + unclassified);
    }

    /**
     * Map a registered cutter-output item path onto its DEC-037 §2 wall-assembly layer.
     * Order matters (first match wins); keywords verified against the live 80-recipe DO
     * cutter catalog 2026-12-28. LIGHTING uses the "_light" fixture suffix so colored
     * bricks (light_brick = "Light %s Brick") stay MASONRY. Returns null when nothing
     * matches — the drift tripwire.
     */
    private static String classifyLayer(final String path) {
        if (path.endsWith("_light")) {
            return "LIGHTING";
        }
        if (path.contains("shingle")) {
            return "SHINGLES_ROOF";
        }
        if (path.contains("frame") || path.contains("post") || path.contains("pillar")
                || path.contains("crossed")) {
            return "FRAMING_STRUCTURE";
        }
        if (path.contains("panel") || path.contains("paper") || path.contains("plain")) {
            return "WALL_INTERIOR_FINISH";
        }
        if (path.contains("door") || path.contains("gate") || path.contains("fence")) {
            return "OPENINGS";
        }
        if (path.contains("brick")) {
            return "MASONRY_STOCK";
        }
        if (path.contains("stairs") || path.contains("slab") || path.contains("wall")) {
            return "VANILLA_SHAPE_STOCK";
        }
        if (path.contains("insul")) {
            return "INSULATION";
        }
        return null;
    }

    // ---- Stage 2 in-world scene (kill criterion 6 setup): place the table + spawn a worker ----

    /**
     * Best-effort, dev-only: place the Architect's Table structure in-world (the proven
     * growth-lab single-placement flow) and spawn + assign a citizen entity so the dev
     * CLIENT can show a worker visibly shaping blocks at the table (kill criterion 6).
     * Re-run-safe: skips placement if the anchor is already present. Never throws —
     * a failure here is logged, not fatal to the headless checks.
     */
    private void setupInWorldScene(final ServerLevel level) {
        try {
            final IColony colony = obtainColony(level);
            if (colony == null) {
                LOGGER.info(TAG + "in-world scene: no colony — skipped");
                return;
            }
            // Single-player fix: Structurize never starts server-side pack loading on an
            // integrated server (dedicated-server-only event), so the blocking read below
            // would wait forever on the server thread and freeze world load. See helper.
            ATLCStructurePackBootstrap.ensureServerPackLoading();
            final Blueprint bp = StructurePacks.getBlueprint(
                    ATLCBuildings.ARCHITECTS_TABLE_SCHEMATIC,
                    "structures/" + ATLCBuildings.ARCHITECTS_TABLE_SCHEMATIC + "1.blueprint",
                    level.registryAccess());
            if (bp == null) {
                LOGGER.warn(TAG + "in-world scene: blueprint pack not found — skipped");
                return;
            }
            bp.setRotationMirror(RotationMirror.NONE, level);

            // Site: a cleared pad offset from the colony center. Anchor local y=3 over a
            // foundation at local y=0, so anchor world y = ground + 1 + 3.
            final BlockPos c = colony.getCenter();
            final int gx = c.getX() + 14;
            final int gz = c.getZ() + 14;
            final int groundY = topSolidY(level, gx, gz);
            final BlockPos site = new BlockPos(gx, groundY + 4, gz);
            LOGGER.info(TAG + "in-world scene: colony center " + c.toShortString()
                    + ", ground " + groundY + ", site " + site.toShortString());
            if (level.getBlockState(site).is(ATLCBlocks.ARCHITECTS_TABLE.get())) {
                if (level.getBlockEntity(site) instanceof AbstractTileEntityColonyBuilding) {
                    LOGGER.info(TAG + "in-world scene: table already at " + site.toShortString()
                            + " (re-run) — skipping placement/spawn");
                    return;
                }
                // Leftover from a failed placement (block state without a TE) — clear it.
                level.setBlockAndUpdate(site,
                        net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                LOGGER.warn(TAG + "in-world scene: stale TE-less table block at "
                        + site.toShortString() + " — cleared, placing fresh");
            }
            clearPad(level, gx, gz, groundY, 7);

            // Place the anchor block (mints the TE via our BlockEntityType) + wire the blueprint data.
            final BlockPos anchorLocal = bp.getPrimaryBlockOffset();
            level.setBlockAndUpdate(site, bp.getBlockState(anchorLocal));
            final AbstractTileEntityColonyBuilding te =
                    (AbstractTileEntityColonyBuilding) level.getBlockEntity(site);
            if (te == null) {
                LOGGER.warn(TAG + "in-world scene: anchor placed but no TE — skipped");
                return;
            }
            te.setRotationMirror(RotationMirror.NONE);
            te.setPackName(ATLCBuildings.ARCHITECTS_TABLE_SCHEMATIC);
            te.setBlueprintPath("structures/" + ATLCBuildings.ARCHITECTS_TABLE_SCHEMATIC + "1.blueprint");
            final CompoundTag teData = bp.getTileEntityData(site, anchorLocal);
            if (teData != null && te instanceof IBlueprintDataProviderBE provider) {
                provider.readSchematicDataFromNBT(teData);
                te.setChanged();
            }
            final IBuilding building = colony.getServerBuildingManager().addNewBuilding(te, level);
            if (building == null) {
                LOGGER.warn(TAG + "in-world scene: addNewBuilding returned null — skipped");
                return;
            }

            // Place the remaining structure blocks with the engine's creative placer.
            final CreativeStructureHandler handler =
                    new CreativeStructureHandler(level, site, bp, RotationMirror.NONE, false);
            final StructurePlacer placer = new StructurePlacer(handler, "default");
            final int steps = placeStructure(level, placer);
            LOGGER.info(TAG + "in-world scene: table placed at " + site.toShortString()
                    + " (level " + building.getBuildingLevel() + ", " + steps + " placer steps)");

            // Create the citizen data now; the entity spawn is DEFERRED to server ticks
            // (see tickPendingSpawn). The spawn is gated by the colony chunk being
            // entity-ticking, which is not true at ServerStarted for a far-away lab colony
            // on a playerless server. Deferring lets the spawn fire as soon as the chunk
            // ticks — when a player connects (dev client) or the keep-loaded ticket we add
            // in tickPendingSpawn is processed.
            final ICitizenManager manager = colony.getCitizenManager();
            final ICitizenData data = manager.createAndRegisterCivilianData();
            if (data == null) {
                LOGGER.warn(TAG + "in-world scene: citizen data creation failed");
                return;
            }
            beginPendingSpawn(level, colony, data, building, site, groundY, sampleInputs);
        } catch (final Throwable t) {
            LOGGER.error(TAG + "in-world scene failed (non-fatal)", t);
        }
    }

    // ---- Stage 2 deferred spawn: retry the entity spawn on server ticks until it sticks ----

    /** Store the scene context and arm the deferred spawn (called once from setupInWorldScene). */
    private static void beginPendingSpawn(final ServerLevel level, final IColony colony,
            final ICitizenData data, final IBuilding building, final BlockPos site,
            final int groundY, final List<ItemStack> inputs) {
        pendingLevel = level;
        pendingColony = colony;
        pendingData = data;
        pendingBuilding = building;
        pendingSite = site;
        pendingGroundY = groundY;
        pendingInputs = (inputs != null) ? new ArrayList<>(inputs) : null;
        pendingTicks = 0;
        pendingActive = true;
        LOGGER.info(TAG + "in-world scene: table placed + citizen data created — entity spawn "
                + "deferred to server ticks (waiting for the colony chunk to entity-tick).");
    }

    /**
     * Retry the deferred citizen entity spawn on server ticks. Driven by ATLCCore's
     * ServerTickEvent.Post listener (inside the MineColonies + DO guard). The spawn is
     * gated by the colony chunk being entity-ticking; it succeeds once a player brings the
     * chunk into tick range (dev client) or the keep-loaded ticket is processed. On success
     * the labor module + job + AI are wired up and the worker is live at the table (kill 6).
     */
    public static void tickPendingSpawn() {
        if (!pendingActive || pendingLevel == null) {
            return;
        }
        // THE Stage-2 freeze fix (found via vanilla source, not chunk ticketing): a
        // playerless headless server stops ticking ALL entities once it has been "empty"
        // (no players, no NeoForge forced chunks) for 300 ticks — ServerLevel's
        // `if (flag1 || this.emptyTime++ < 300)` gate around the entity loop. That is what
        // stalled the worker at entityTickCount~220 (it spawns ~80 ticks in, ticks until
        // emptyTime hits 300, then freezes with every AI gate still green). Reset the empty
        // timer every tick so the entity loop keeps running for the whole proof.
        pendingLevel.resetEmptyTime();
        pendingTicks++;
        if (pendingTicks > SPAWN_GIVEUP_TICKS) {
            pendingActive = false;
            LOGGER.warn(TAG + "deferred spawn: gave up after " + (SPAWN_GIVEUP_TICKS / 20)
                    + "s — colony chunk never entity-ticked. Expected on a playerless server; "
                    + "connect the dev client near the colony and the worker will spawn + work.");
            return;
        }
        if (pendingTicks % SPAWN_RETRY_INTERVAL != 0) {
            return;
        }
        final ServerLevel level = pendingLevel;
        final IColony colony = pendingColony;
        final ICitizenData data = pendingData;
        if (colony == null || data == null) {
            pendingActive = false;
            return;
        }
        // Already spawned (e.g. the engine's own path got there first)? Wire up + done.
        if (data.getEntity().isPresent()) {
            assignWorker(level, data);
            pendingActive = false;
            return;
        }
        try {
            final BlockPos center = colony.getCenter();
            final BlockPos padSpot =
                    new BlockPos(pendingSite.getX() + 6, pendingGroundY + 1, pendingSite.getZ());
            // Keep the spawn + table chunks entity-ticking (MineColonies' keep-loaded
            // ticket), force-loading them first. Without this the spawn gate
            // (isPositionEntityTicking) stays false on a playerless server.
            ensureChunkTicking(level, center);
            ensureChunkTicking(level, padSpot);
            ensureChunkTicking(level, pendingSite);
            // force=true bypasses the colony's MOVE_IN setting (false for a lab colony
            // with no town hall) while keeping the engine's full entity wiring
            // (UUID/position/colony handler/registerCivilian, which links the entity
            // back to the citizen data). Spawn at the colony center so the worker has a
            // visible walk to the table; fall back to the cleared pad beside it.
            final ICitizenManager manager = colony.getCitizenManager();
            for (final BlockPos spot : new BlockPos[] {center, padSpot}) {
                final ICitizenData spawned =
                        manager.spawnOrCreateCivilian(data, level, List.of(spot), true);
                if (spawned != null && spawned.getEntity().isPresent()) {
                    assignWorker(level, spawned);
                    pendingActive = false;
                    return;
                }
            }
            if (pendingTicks % SPAWN_WAIT_LOG_INTERVAL == 0) {
                LOGGER.info(TAG + "deferred spawn: still waiting for the colony chunk to "
                        + "entity-tick (" + (pendingTicks / 20) + "s) — no player near the lab "
                        + "colony yet.");
            }
        } catch (final Throwable t) {
            LOGGER.warn(TAG + "deferred spawn attempt failed (will retry): " + t);
        }
    }

    /** Force-load a chunk and add tickets so it stays entity-ticking. */
    private static void ensureChunkTicking(final ServerLevel level, final BlockPos pos) {
        level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        final ChunkPos chunkPos = new ChunkPos(pos);
        try {
            level.getChunkSource().addRegionTicket(
                    ColonyConstants.KEEP_LOADED_TYPE, chunkPos, 2, chunkPos, true);
        } catch (final Throwable t) {
            // Best-effort: the spawn may still succeed via a player's ticket (dev client).
            LOGGER.debug(TAG + "keep-loaded ticket failed for {} — {}", pos.toShortString(), t.toString());
        }
        // Belt-and-suspenders: also add the never-timeout, MineColonies-immune ticket so the
        // chunk keeps entity-ticking even if MineColonies unloads it (see below).
        ensureEntityTickTicket(level, chunkPos);
    }

    /**
     * Add a never-timeout ticket that keeps this chunk in entity-ticking range
     * (DistanceManager level <= 31). MineColonies removes its own KEEP_LOADED tickets when
     * it unloads colony chunks, and vanilla purges timed-out tickets — either silently stops
     * the chunk entity-ticking and freezes the worker mid-labor (entity.tickCount stops while
     * every AI gate stays fine). This ticket type is unknown to MineColonies (its unloader
     * never removes it) and has timeout 0 (vanilla never purges it), so the chunk keeps
     * ticking no matter what. Idempotent: re-adding the same ticket is a no-op.
     */
    private static void ensureEntityTickTicket(final ServerLevel level, final ChunkPos chunkPos) {
        try {
            level.getChunkSource().addRegionTicket(
                    ATLC_ENTITY_TICKET_TYPE, chunkPos, 2, chunkPos, true);
        } catch (final Throwable t) {
            LOGGER.debug(TAG + "entity-tick ticket failed for {} — {}", chunkPos, t.toString());
        }
    }

    /**
     * Wire the labor module + job + AI onto the spawned citizen so it works at the
     * table (kill 6). Engine-native order (bytecode-verified 2026-12-28):
     *
     * <ol>
     *   <li>module: setBuilding + level + inputs + batch size</li>
     *   <li>produceJob + setRegistryEntry</li>
     *   <li><b>job.assignTo(module) FIRST</b> — it sets the job's work building,
     *   then calls citizen.setJob(this), which (entity present) runs
     *   CitizenJobHandler.onJobChanged -> job.createAI() -> our AI's core base
     *   class sees a valid DefaultBuildingInstance work building and registers
     *   cleanly. A manual setJob BEFORE assignTo would leave workBuilding null ->
     *   the core AI base class unassigns the job (its ctor error path).</li>
     *   <li>module.assignCitizen(target) — IAssignsCitizen wiring</li>
     * </ol>
     */
    private static void assignWorker(final ServerLevel level, final ICitizenData target) {
        // Dodge the engine's night-sleep + rain gates during the proof window
        // (citizen AI: SLEEP when dayTime%24000 > 10600; IDLE while raining).
        level.setDayTime(1000);
        // A long clear spell: clearTime=0 lets the engine re-roll the weather almost
        // immediately (possibly rain), and the citizen idles in rain.
        level.setWeatherParameters(24000 * 30, 0, false, false); // ~30 days clear, no thunder

        final ATLCArchitectsTableModule module = new ATLCArchitectsTableModule();
        module.setBuilding(pendingBuilding);
        module.setLevel(level);
        module.setWorkRequired(60);
        if (pendingInputs != null) {
            module.setInputs(new ArrayList<>(pendingInputs));
        }
        final JobEntry jobEntry = ATLCJobs.ARCHITECTS_TABLE.get();
        final ATLCArchitectsTableJob job = (ATLCArchitectsTableJob) jobEntry.produceJob(target);
        job.setRegistryEntry(jobEntry);
        if (!job.assignTo(module)) {
            LOGGER.error(TAG + "worker assign: assignTo refused (job/module entry mismatch?) — kill 6 unproven");
            return;
        }
        module.assignCitizen(target);

        verifyModule = module;
        verifyAI = job.getWorkerAI();
        verifyTarget = target;
        verifyTicks = 0;
        verifyActive = true;
        verifyAliveLogged = false;
        verifyWalkingLogged = false;
        verifyArrivedLogged = false;
        verifyBatchLogged = false;
        verifyMidPercent = 0;
        verifyLastAiTicks = 0;
        LOGGER.info(TAG + "in-world scene: worker assigned at the table (entity present="
                + target.getEntity().isPresent() + ", engine AI attached="
                + (verifyAI instanceof AbstractEntityAIBasic) + ") — the dev client shows the labor (kill 6). "
                + "Day time + clear weather set to dodge the engine's sleep/rain gates.");
    }

    /**
     * The in-world kill-6 proof (server-side): after {@link #assignWorker}, watch
     * the engine's citizen state machine drive OUR AI — log the milestones once
     * each ("AI alive", "walking", "arrived — shaping", "batch complete") or an
     * honest give-up diagnostic if the window expires. Driven by ATLCCore's
     * ServerTickEvent.Post listener (inside the MineColonies + DO guard).
     */
    public static void tickInWorldVerify() {
        if (!verifyActive) {
            return;
        }
        verifyTicks++;
        if (verifyTicks > VERIFY_WINDOW_TICKS) {
            verifyActive = false;
            LOGGER.warn(TAG + "in-world verify: gave up after " + (VERIFY_WINDOW_TICKS / 20)
                    + "s — " + describeVerifyState());
            return;
        }
        final ICitizenData target = verifyTarget;
        if (target == null || target.getEntity().isEmpty()) {
            verifyActive = false;
            LOGGER.warn(TAG + "in-world verify: worker entity gone — " + describeVerifyState());
            return;
        }

        // 0. Keep the proof continuous: the engine's citizen sleeps once the day passes
        //    ~10600 and idles in rain, and at the measured AI cadence a 60-step batch
        //    outlasts one day. Hold the day + clear weather back so the engine's gates
        //    do not interrupt the visible labor mid-proof.
        final ServerLevel vlevel = verifyModule == null ? null : verifyModule.getLevel();
        if (vlevel != null) {
            // Keep the playerless world's entity loop running (see tickPendingSpawn):
            // reset the empty-time counter every tick so the 300-tick "empty server"
            // freeze cannot stall the worker mid-labor.
            vlevel.resetEmptyTime();
            if (vlevel.getDayTime() % 24000L > 8000L) {
                vlevel.setDayTime(1000L);
                LOGGER.info(TAG + "in-world verify: day-time guard — held the day back so the "
                        + "engine's night-sleep gate does not interrupt the labor.");
            }
            if (vlevel.isRaining()) {
                vlevel.setWeatherParameters(24000 * 30, 0, false, false);
                LOGGER.info(TAG + "in-world verify: weather guard — cleared rain so the "
                        + "engine's rain gate does not interrupt the labor.");
            }
        }

        // 0b. Keep the worker's chunk entity-ticking (the Stage-2 freeze fix). MineColonies
        //     removes its KEEP_LOADED tickets when it unloads colony chunks — on a playerless
        //     server that fires a short while after spawn — dropping the chunk above the
        //     entity-ticking level and freezing the worker mid-labor (entity.tickCount stops
        //     growing while every engine gate stays fine). Re-assert a never-timeout ticket
        //     that MineColonies never touches, for the citizen's CURRENT chunk, so the labor
        //     cannot stall on chunk-ticking again.
        if (vlevel != null && verifyTicks % TICKET_REASSERT_INTERVAL == 0) {
            final ICitizenData reassertTarget = verifyTarget;
            if (reassertTarget != null && reassertTarget.getEntity().isPresent()) {
                ensureEntityTickTicket(vlevel,
                        new ChunkPos(reassertTarget.getEntity().get().blockPosition()));
                reassertCount++;
            }
        }

        // 1. Proof of life: the engine reached WORK and is ticking our AI.
        final int ticksLived = verifyAI.getTicksLived();
        if (ticksLived > 0 && !verifyAliveLogged) {
            verifyAliveLogged = true;
            LOGGER.info(TAG + "in-world verify: engine-driven AI alive (ticksLived=" + ticksLived
                    + ") — the WORK-state gate passed; the engine is ticking our AI.");
        }

        // 2. The visible labor states, once each + mid-progress updates.
        final ATLCTableWorkState ws = verifyAI.getWorkState();
        if (ws == ATLCTableWorkState.WALKING_TO_TABLE && !verifyWalkingLogged) {
            verifyWalkingLogged = true;
            LOGGER.info(TAG + "in-world verify: citizen walking to the table (state=" + ws + ")");
        }
        final int percent = verifyModule.getProgressPercent();
        if (ws == ATLCTableWorkState.SHAPING_BLOCKS) {
            if (!verifyArrivedLogged) {
                verifyArrivedLogged = true;
                LOGGER.info(TAG + "in-world verify: arrived — shaping blocks (" + percent + "%)");
            } else if (percent >= verifyMidPercent + 25) {
                verifyMidPercent = percent;
                LOGGER.info(TAG + "in-world verify: shaping progress " + percent + "%");
            }
        }

        // 3. The kill criterion: a batch actually completed through the engine.
        if (verifyModule.getBatchesDone() >= 1 && !verifyBatchLogged) {
            verifyBatchLogged = true;
            verifyActive = false;
            LOGGER.info(TAG + "in-world verify: batch complete — " + verifyModule.describe()
                    + " (batches=" + verifyModule.getBatchesDone() + ", AI ticks="
                    + verifyAI.getTicksLived() + ") — kill criterion 6 PROVEN server-side.");
        }

        // 4. Rich telemetry: every 200 server ticks, log every engine gate that can
        //    stop the labor — the entity's own tick counter, the entity state machine
        //    (isActive), the citizenAI work machine's state, the job link, and the
        //    leisure/hunger/sick/sleep flags — so the next run pinpoints exactly which
        //    gate fires instead of guessing.
        if (verifyTicks % 200 == 0) {
            final int delta = ticksLived - verifyLastAiTicks;
            verifyLastAiTicks = ticksLived;
            LOGGER.info(TAG + "in-world verify telemetry: serverTick=" + verifyTicks
                    + ", aiTicks=" + ticksLived + " (delta " + delta + ")"
                    + ", workState=" + ws + ", progress=" + percent + "%"
                    + ", batches=" + verifyModule.getBatchesDone()
                    + " | " + describeEngineGates());
        }
    }

    /**
     * The engine-side gates that can stop the labor, read through public API only:
     * the entity's own tick counter (frozen = the entity stopped ticking at all),
     * isActive() (the entity state machine), the citizenAI work machine's state,
     * noAi, the sleep flags, the job link (NULL = the engine dropped our job), and
     * the leisure/hunger/sick flags used by CitizenAI.calculateNextState().
     */
    private static String describeEngineGates() {
        final StringBuilder sb = new StringBuilder();
        final ICitizenData target = verifyTarget;
        if (target == null) {
            return "target=n/a";
        }
        final var entityOpt = target.getEntity();
        if (entityOpt.isPresent()) {
            final var ent = entityOpt.get();
            sb.append("entityTickCount=").append(ent.tickCount);
            if (ent instanceof EntityCitizen ec) {
                sb.append(", isActive=").append(ec.isActive())
                        .append(", citizenAIState=")
                        .append(ec.getCitizenAI() == null ? "n/a"
                                : String.valueOf(ec.getCitizenAI().getState()))
                        .append(", noAi=").append(ec.isNoAi());
                final var sleep = ec.getCitizenSleepHandler();
                if (sleep != null) {
                    sb.append(", asleep=").append(sleep.isAsleep())
                            .append(", shouldGoSleep=").append(sleep.shouldGoSleep());
                }
            }
            sb.append(", pos=").append(ent.blockPosition().toShortString());
            final ServerLevel cl = verifyModule == null ? null : verifyModule.getLevel();
            if (cl != null) {
                sb.append(", chunkPos=").append(ent.chunkPosition())
                        .append(", chunkTickable=")
                        .append(cl.getChunkSource().chunkMap.getDistanceManager()
                                .inEntityTickingRange(ent.chunkPosition().toLong()));
            }
        } else {
            sb.append("entity=absent");
        }
        final var jobNow = target.getJob();
        sb.append(", job=").append(jobNow == null ? "NULL" : jobNow.getClass().getSimpleName())
                .append(", leisureTime=").append(target.getLeisureTime())
                .append(", justAte=").append(target.justAte());
        if (target.getCitizenDiseaseHandler() != null) {
            sb.append(", sick=").append(target.getCitizenDiseaseHandler().isSick());
        }
        sb.append(", reasserts=").append(reassertCount);
        return sb.toString();
    }

    /** One-line diagnostics for the in-world verifier's give-up path. */
    private static String describeVerifyState() {
        final StringBuilder sb = new StringBuilder();
        final int aiTicks = verifyAI == null ? 0 : verifyAI.getTicksLived();
        sb.append("ticksLived=").append(aiTicks);
        if (verifyTicks > 0 && aiTicks > 0) {
            sb.append(", measuredCadence=1 AI tick per ~")
                    .append(Math.round((double) verifyTicks / aiTicks)).append(" server ticks");
        }
        sb.append(", workState=").append(verifyAI == null ? "n/a" : verifyAI.getWorkState());
        if (verifyModule != null) {
            final int remaining = Math.max(0,
                    verifyModule.getWorkRequired() - verifyModule.getWorkProgress());
            sb.append(", progress=").append(verifyModule.getProgressPercent()).append("%")
                    .append(", batches=").append(verifyModule.getBatchesDone())
                    .append(", stepsRemaining=").append(remaining);
            if (verifyTicks > 0 && aiTicks > 0) {
                final long etaTicks = (long) remaining * verifyTicks / aiTicks;
                sb.append(", etaTicks=").append(etaTicks).append(" (~").append(etaTicks / 20).append("s)");
            }
        } else {
            sb.append(", progress=n/a, batches=n/a");
        }
        if (verifyTarget != null && verifyTarget.getEntity().isPresent()) {
            sb.append(", entityPos=")
                    .append(verifyTarget.getEntity().get().blockPosition().toShortString());
        } else {
            sb.append(", entity=absent");
        }
        final ServerLevel vl = verifyModule == null ? null : verifyModule.getLevel();
        if (vl != null) {
            sb.append(", raining=").append(vl.isRaining())
                    .append(", dayTime=").append(vl.getDayTime() % 24000L);
        }
        sb.append(" | ").append(describeEngineGates());
        return sb.toString();
    }

    /** Clear blocks above ground within a radius so the pad isn't buried in terrain. */
    private static void clearPad(final ServerLevel level, final int cx, final int cz,
            final int groundY, final int radius) {
        final net.minecraft.world.level.block.state.BlockState air =
                net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int y = groundY + 1; y <= groundY + 9; y++) {
                    level.setBlockAndUpdate(new BlockPos(cx + dx, y, cz + dz), air);
                }
            }
        }
    }

    /** Drive the creative placer to completion (same loop as the growth lab). */
    private static int placeStructure(final ServerLevel level, final StructurePlacer placer) {
        BlockPos progress = BlockPos.ZERO;
        int steps = 0;
        BlockPlacementResult.Result result;
        do {
            final StructurePhasePlacementResult res = placer.executeStructureStep(level, null, progress,
                    StructurePlacer.Operation.BLOCK_PLACEMENT,
                    () -> placer.getIterator().increment((info, pos, handler) -> false),
                    false);
            result = res.getBlockResult().getResult();
            progress = res.getIteratorPos();
            steps++;
            if (result == BlockPlacementResult.Result.FAIL
                    || result == BlockPlacementResult.Result.BREAK_BLOCK
                    || result == BlockPlacementResult.Result.MISSING_ITEMS) {
                LOGGER.error(TAG + "placer aborted: {} at {}", result, progress.toShortString());
                break;
            }
        } while (result != BlockPlacementResult.Result.FINISHED && steps < 200_000);
        return steps;
    }

    private static int totalCount(final List<ItemStack> stacks) {
        int total = 0;
        for (final ItemStack s : stacks) {
            total += s.getCount();
        }
        return total;
    }

    /**
     * Keep the dev-client demo watchable (kill 6): the crafter consumes its materials
     * per batch, so after one batch the table is empty and the worker idles. Here we top
     * the table back up from the lab's input template whenever it runs dry, so the worker
     * keeps the visible-labor loop going and the user can watch the shaping any time they
     * arrive. Outputs are only logged (never spawned into the world), so this does not
     * pollute or duplicate items. Dev-lab behavior; gated by the architectsTableLab config.
     */
    public static void tickDemoLoop() {
        if (verifyModule == null || pendingInputs == null || pendingInputs.isEmpty()) {
            return;
        }
        if (!verifyModule.hasInputs()) {
            verifyModule.setInputs(new ArrayList<>(pendingInputs));
        }
    }

    /**
     * Register /atlc_table (dev command): teleport the player to the lab's Architect's
     * Table colony so they can watch the visible labor (kill 6). The colony sits at a
     * fixed lab site far from spawn, so without this the user would have to travel
     * ~700 blocks. Call only inside the MineColonies class-presence guard (see ATLCCore).
     */
    public static void registerCommand(final RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("atlc_table")
                        .executes(ctx -> teleportToTable(ctx.getSource())));
        LOGGER.info(TAG + "registered /atlc_table (teleport to the Architect's Table lab colony)");
    }

    private static int teleportToTable(final CommandSourceStack src) {
        try {
            if (!(src.getEntity() instanceof final ServerPlayer player)) {
                src.sendFailure(Component.literal("/atlc_table must be run by a player."));
                return 0;
            }
            final ServerLevel level = player.serverLevel();
            IColony colony = null;
            for (final IColony existing
                    : IServerColonySaveData.getOrComputeSaveData(level).getColonies()) {
                if (LAB_COLONY_NAME.equals(existing.getName())) {
                    colony = existing;
                    break;
                }
            }
            if (colony == null) {
                src.sendFailure(Component.literal(
                        "Architect's Table lab colony not found — is the architectsTableLab config enabled?"));
                return 0;
            }
            final BlockPos center = colony.getCenter();
            // The lab places the table at center + (14, _, 14). Stand ~6 blocks short of it
            // on the diagonal, above ground, facing the table — a clear view of the worker.
            final int tx = center.getX() + 14;
            final int tz = center.getZ() + 14;
            final int vx = center.getX() + 8;
            final int vz = center.getZ() + 8;
            final int groundY = topSolidY(level, vx, vz);
            final double dx = tx - vx;
            final double dz = tz - vz;
            final float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
            player.teleportTo(level, vx + 0.5, groundY + 2.0, vz + 0.5, yaw, 0.0f);
            src.sendSuccess(() -> Component.literal(
                    "Teleported to the Architect's Table lab — look for the worker shaping blocks."),
                    true);
            LOGGER.info(TAG + "/atlc_table: teleported {} to the lab colony (center {})",
                    player.getName().getString(), center.toShortString());
            return 1;
        } catch (final Throwable t) {
            LOGGER.error(TAG + "/atlc_table failed", t);
            src.sendFailure(Component.literal("/atlc_table failed: " + t));
            return 0;
        }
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
            final BlockPos center = findDrySite(level);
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

    /**
     * Scan outward in rings from the fixed lab site for a DRY colony center: the first spot
     * where the center, the table site (+14,+14) and the viewing spot (+8,+8) are all above
     * sea level. Without this, a world whose (700,700) happens to be ocean generates the
     * whole demo underwater (observed in the first dev-client run, 2026-12-28) —
     * topSolidY skips fluids, so over an ocean it returns the seafloor. Falls back to the
     * old fixed site if no dry spot is found within the radius (never fails the lab).
     */
    private static BlockPos findDrySite(final ServerLevel level) {
        final int sea = level.getSeaLevel();
        for (int radius = 0; radius <= LAB_SITE_MAX_RADIUS; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    // Only the ring boundary (Chebyshev distance == radius) — no column checked twice.
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                        continue;
                    }
                    final int cx = SITE_X + dx;
                    final int cz = SITE_Z + dz;
                    level.getChunk(cx >> 4, cz >> 4);
                    final int groundY = topSolidY(level, cx, cz);
                    if (groundY < sea) {
                        continue;
                    }
                    level.getChunk((cx + 14) >> 4, (cz + 14) >> 4);
                    if (topSolidY(level, cx + 14, cz + 14) < sea) {
                        continue;
                    }
                    level.getChunk((cx + 8) >> 4, (cz + 8) >> 4);
                    if (topSolidY(level, cx + 8, cz + 8) < sea) {
                        continue;
                    }
                    if (radius > 0) {
                        LOGGER.info(TAG + "lab site: fixed site ({},{}) is not dry land — using "
                                + "dry site ({},{}) instead ({} blocks away)",
                                SITE_X, SITE_Z, cx, cz, radius);
                    }
                    return new BlockPos(cx, groundY + 1, cz);
                }
            }
        }
        LOGGER.warn(TAG + "lab site: no dry spot within " + LAB_SITE_MAX_RADIUS
                + " blocks of ({},{}) — falling back to the fixed site (may be underwater)",
                SITE_X, SITE_Z);
        level.getChunk(SITE_X >> 4, SITE_Z >> 4);
        return new BlockPos(SITE_X, topSolidY(level, SITE_X, SITE_Z) + 1, SITE_Z);
    }

    /** Topmost non-air, non-fluid block y of a column, or the build floor when empty. */
    private static int topSolidY(final ServerLevel level, final int x, final int z) {
        for (int y = level.getMaxBuildHeight() - 1; y >= level.getMinBuildHeight(); y--) {
            final var state = level.getBlockState(new BlockPos(x, y, z));
            if (!state.isAir() && !state.getFluidState().isEmpty()) {
                continue; // fluid (water/lava) is not solid ground
            }
            if (!state.isAir()) {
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
        LOGGER.info(TAG + "ARCHITECTS TABLE STAGE 1-4: " + (failed == 0 ? "PASS" : "FAIL")
                + " (" + passed + "/" + (passed + failed) + " checks passed)");
        LOGGER.info(TAG + "stage 3 = batch quality rides the output (skill-driven, labor grows skill); "
                + "stage 4 = the producible cutter catalog is mapped onto the DEC-037 §2 wall-assembly "
                + "layers (insulation GAP confirmed, data-only plan in docs/18).");
        LOGGER.info(TAG + "next: kill criterion 6 — the in-world verify phase logs the milestones "
                + "(AI alive -> walking -> shaping -> batch complete) as the server ticks; the dev "
                + "CLIENT confirms the worker visibly shaping blocks at the table.");
        LOGGER.info(TAG + "=== Phase 3B Architect's Table lab complete ===");
    }

    private ATLCArchitectsTableLab() {
    }
}
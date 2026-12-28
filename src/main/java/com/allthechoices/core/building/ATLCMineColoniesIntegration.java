package com.allthechoices.core.building;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;

import com.allthechoices.core.ATLCCore;
import com.allthechoices.core.bridge.ATLCBridgeLab;
import com.allthechoices.core.compat.ATLCDOBlockSanityLab;
import com.allthechoices.core.compat.ATLCDOReconLab;
import com.allthechoices.core.compat.ATLCArchitectsTableLab;
import com.allthechoices.core.colony.ATLCStatusCollector;
import com.allthechoices.core.colony.ATLCStatusLab;
import com.allthechoices.core.colony.ATLCStatusSavedData;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.sounds.EventType;
import com.minecolonies.api.sounds.ModSoundEvents;
import com.minecolonies.api.util.Tuple;
import com.minecolonies.apiimp.CommonMinecoloniesAPIImpl;
import com.mojang.logging.LogUtils;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Class-presence-gated entry point for MineColonies content. This class references
 * MineColonies classes directly, so it must ONLY be loaded when MineColonies is on
 * the classpath (same guard pattern as the blueprint lab) — atlc_core has to boot
 * without MC (DEC-013: no hard coupling to MineColonies internals).
 */
public final class ATLCMineColoniesIntegration {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final ResourceLocation PROTOTYPE_HUT_KEY =
            ResourceLocation.fromNamespaceAndPath(ATLCCore.MODID, "atlc_prototype_hut");
    public static final ResourceLocation GROWTH_HOUSE_KEY =
            ResourceLocation.fromNamespaceAndPath(ATLCCore.MODID, "atlc_growth_house_hut");
    public static final ResourceLocation ARCHITECTS_TABLE_KEY =
            ResourceLocation.fromNamespaceAndPath(ATLCCore.MODID, "atlc_architects_table");

    /** Register block/item/building-entry content. Call from the mod constructor. */
    public static void registerBuildingContent(final IEventBus modEventBus) {
        ATLCBlocks.BLOCKS.register(modEventBus);
        ATLCBlocks.ITEMS.register(modEventBus);
        ATLCBuildings.BUILDINGS.register(modEventBus);
        // Phase 3B Stage 1 (DEC-045 D2): the api-clean crafter's job on the public JOBS registry.
        ATLCJobs.JOBS.register(modEventBus);
        // BlockEntityTypes reference MineColonies classes — safe only inside this guard.
        ATLCBlockEntities.BLOCK_ENTITIES.register(modEventBus);
        // Custom-job citizen sounds (crash fix, DEC-049): the engine's sound map only knows
        // its own jobs — register ours so player-bumping the worker doesn't NPE the server.
        // DEFERRED to FMLLoadCompleteEvent (DEC-050): calling this from the mod constructor
        // triggers ModSoundEvents.<clinit> before MineColonies has assigned ModJobs.placeHolder
        // → NPE inside <clinit> → the JVM permanently marks the class failed → MineColonies'
        // own constructor then dies with NoClassDefFoundError and mod loading crashes
        // (observed 2026-12-28 12:57). By FMLLoadComplete every mod is constructed and
        // registered — the engine has already built the map — so we only add our key.
        modEventBus.addListener(FMLLoadCompleteEvent.class, event -> registerCustomJobCitizenSounds());
        LOGGER.info("[ATLC Core] MineColonies integration: registering custom building content '{}' + '{}' + '{}' + crafter job '{}'.",
                PROTOTYPE_HUT_KEY, GROWTH_HOUSE_KEY, ARCHITECTS_TABLE_KEY, ATLCJobs.ARCHITECTS_TABLE.getKey());
    }

    /**
     * Custom-job citizen sound entry (crash fix, DEC-049). MineColonies builds
     * {@code ModSoundEvents.CITIZEN_SOUND_EVENTS} from its OWN job list
     * ({@code ModJobs.getJobs()}) plus unemployed/visitor/child — and
     * {@code SoundUtils.playSoundAtCitizenWith} (called from
     * {@code AbstractCivilianEntity.onPlayerCollide} when a PLAYER bumps a citizen) does
     * {@code map.get(jobPath).get(eventType)} with NO null guard. A citizen with a custom
     * job (ours: atlc_architects_table) has no entry → NullPointerException → server
     * crash (observed twice in the dev client, 2026-12-28: the user walked into the
     * worker). Fix: register our job key with the engine's "unemployed" sound set —
     * built by the same loop, complete across all EventTypes + voice profiles, and
     * guaranteed present regardless of job-registry timing. Read-only sharing of the
     * engine's inner map; no engine code modified, no mixins (DEC-013-clean: public
     * static field, public API). TIMING (DEC-050): must NEVER be called from the mod
     * constructor — that triggers the engine's &lt;clinit&gt; before ModJobs.placeHolder is
     * assigned, and a failed &lt;clinit&gt; poisons the class for the whole session. Registered
     * on FMLLoadCompleteEvent instead (all mods constructed + registered by then).
     */
    private static void registerCustomJobCitizenSounds() {
        try {
            final String jobPath = ATLCJobs.ARCHITECTS_TABLE.getKey().location().getPath();
            final Map<String, Map<EventType, List<Tuple<SoundEvent, SoundEvent>>>> map =
                    ModSoundEvents.CITIZEN_SOUND_EVENTS;
            if (map.containsKey(jobPath)) {
                return; // idempotent
            }
            String source = "unemployed";
            Map<EventType, List<Tuple<SoundEvent, SoundEvent>>> sounds = map.get(source);
            if (sounds == null) {
                source = "visitor";
                sounds = map.get(source);
            }
            if (sounds == null && !map.isEmpty()) {
                source = "any existing entry";
                sounds = map.values().iterator().next();
            }
            if (sounds == null) {
                LOGGER.warn("[ATLC Core] citizen sound map is empty — custom-job sounds NOT "
                        + "registered (player bumping the custom-job worker may crash the server).");
                return;
            }
            map.put(jobPath, sounds);
            LOGGER.info("[ATLC Core] registered citizen sounds for custom job '{}' (copied the "
                    + "engine's '{}' set) — player-bump crash fixed.", jobPath, source);
        } catch (final Throwable t) {
            LOGGER.error("[ATLC Core] custom-job citizen sound registration failed (non-fatal)", t);
        }
    }

    /** Post-startup verification: the entry must exist in the live BUILDINGS registry. */
    public static void verifyBuildingRegistration(final ServerLevel level) {
        try {
            final Registry<BuildingEntry> registry =
                    level.registryAccess().registryOrThrow(CommonMinecoloniesAPIImpl.BUILDINGS);
            final BuildingEntry entry = registry.getOptional(PROTOTYPE_HUT_KEY).orElse(null);
            final Registry<Block> blockRegistry = level.registryAccess().registryOrThrow(Registries.BLOCK);
            final boolean blockRegistered = blockRegistry.getOptional(PROTOTYPE_HUT_KEY).isPresent();
            if (entry == null || !blockRegistered) {
                LOGGER.error("[ATLC Core] BUILDING VERIFY: FAIL — entry={} blockRegistered={}",
                        entry != null, blockRegistered);
                return;
            }
            LOGGER.info("[ATLC Core] BUILDING VERIFY: PASS — '{}' registered: block in BLOCK registry={}, "
                    + "hutName={}, translationKey={}",
                    PROTOTYPE_HUT_KEY, blockRegistered,
                    entry.getBuildingBlock() instanceof ATLCPrototypeHut hut ? hut.getHutName() : "?",
                    entry.getTranslationKey());

            // Growing Croft: entry + block + BlockEntityType + TE type validity.
            final BuildingEntry growth = registry.getOptional(GROWTH_HOUSE_KEY).orElse(null);
            final boolean growthBlock = blockRegistry.getOptional(GROWTH_HOUSE_KEY).isPresent();
            final boolean teType = level.registryAccess().registryOrThrow(Registries.BLOCK_ENTITY_TYPE)
                    .getOptional(ResourceLocation.fromNamespaceAndPath(ATLCCore.MODID, "atlc_growth_house"))
                    .isPresent();
            // The exact predicate LevelChunk uses to gate TE ticking/state changes.
            final boolean teValid = growth != null && growth.getBuildingBlock() != null
                    && ATLCBlockEntities.GROWTH_HOUSE_TYPE.get().isValid(
                            growth.getBuildingBlock().defaultBlockState());
            LOGGER.info("[ATLC Core] GROWTH VERIFY: entry={} block={} blockEntityType={} teTypeValid={}",
                    growth != null, growthBlock, teType, teValid);
            if (growth == null || !growthBlock || !teType || !teValid) {
                LOGGER.error("[ATLC Core] GROWTH VERIFY: FAIL — growth-house registration incomplete");
            }

            // Architect's Table (Phase 3B Stage 1, DEC-045): entry + block + crafter job
            // on the JOBS registry + the module producer instantiates.
            final BuildingEntry table = registry.getOptional(ARCHITECTS_TABLE_KEY).orElse(null);
            final boolean tableBlock = blockRegistry.getOptional(ARCHITECTS_TABLE_KEY).isPresent();
            final JobEntry tableJob = com.minecolonies.api.colony.jobs.registry.IJobRegistry.getInstance()
                    .getOptional(ResourceLocation.fromNamespaceAndPath(ATLCCore.MODID, "atlc_architects_table"))
                    .orElse(null);
            com.minecolonies.api.colony.buildings.modules.IBuildingModule tableModule = null;
            try {
                tableModule = BuildingEntry.produceModuleWithoutBuilding(
                        ATLCBuildings.ARCHITECTS_TABLE_CRAFTER_MODULE_KEY);
            } catch (final Throwable t) {
                LOGGER.warn("[ATLC Core] architects-table module producer threw", t);
            }
            LOGGER.info("[ATLC Core] TABLE VERIFY: entry={} block={} job={} module={}",
                    table != null, tableBlock, tableJob != null, tableModule != null);
            if (table == null || !tableBlock || tableJob == null || tableModule == null) {
                LOGGER.error("[ATLC Core] TABLE VERIFY: FAIL — architects-table registration incomplete");
            }
        } catch (final Throwable t) {
            LOGGER.error("[ATLC Core] BUILDING VERIFY: ERROR — {}", t.toString(), t);
        }
    }

    /**
     * Run the Growing Croft in-world ladder lab (docs 00 §NEXT-P0 / 05 / 13). Call only
     * inside the MineColonies+Structurize class-presence guard (see ATLCCore).
     */
    public static void runGrowthLab(final ServerLevel level) {
        ATLCGrowthLab.run(level);
    }

    /**
     * Run the Phase 1b live-citizen happiness bridge lab
     * (docs/07_PHASE_SPECS/phase1b_live_citizen_bridge.md). Call only inside the
     * MineColonies class-presence guard (see ATLCCore).
     */
    public static void runBridgeLab(final ServerLevel level) {
        ATLCBridgeLab.run(level);
    }

    /**
     * Run the Phase 2A status-cascade lab
     * (docs/07_PHASE_SPECS/phase2_status_and_skills.md §2A). Call only inside the
     * MineColonies class-presence guard (see ATLCCore).
     */
    public static void runStatusLab(final ServerLevel level) {
        ATLCStatusLab.run(level);
    }

    /**
     * Run the Phase 3B DO cutter runtime recon (docs/17_PHASE3B_CUTTER_RECON.md).
     * Call only inside the MineColonies + domum_ornamentum class-presence guard (see ATLCCore).
     */
    public static void runDOReconLab(final ServerLevel level) {
        ATLCDOReconLab.run(level);
    }

    /**
     * Run the Phase 3B Stage 0 DO block sanity lab (docs/07_PHASE_SPECS/
     * phase3b_architects_table.md §Stage 0, DEC-045 D4). Call only inside the
     * MineColonies + domum_ornamentum class-presence guard (see ATLCCore).
     */
    public static void runDOBlockSanityLab(final ServerLevel level) {
        ATLCDOBlockSanityLab.run(level);
    }

    /**
     * Run the Phase 3B Stage 1 Architect's Table lab (docs/07_PHASE_SPECS/
     * phase3b_architects_table.md §Stage 1, DEC-045 D2 Option B): registration +
     * api-clean crafter (recipe recognition, work cycle, job→AI tick chain).
     * Call only inside the MineColonies + domum_ornamentum class-presence guard.
     */
    public static void runArchitectsTableLab(final ServerLevel level) {
        ATLCArchitectsTableLab.run(level);
    }

    /**
     * Drive the deferred Architect's Table worker entity spawn on server ticks (Stage 2,
     * kill criterion 6). The spawn is gated by the colony chunk being entity-ticking, which
     * isn't true at ServerStarted; this fires it as soon as a player (dev client) or a
     * keep-loaded ticket brings the chunk into tick range. Call only inside the MineColonies
     * + domum_ornamentum class-presence guard.
     */
    public static void tickArchitectsTableSpawn() {
        ATLCArchitectsTableLab.tickPendingSpawn();
    }

    /**
     * Drive the in-world kill-6 verification phase (Stage 2): after the worker is
     * assigned, log the engine-driven milestones (AI alive -> walking -> shaping ->
     * batch complete) as the server ticks. Call only inside the MineColonies +
     * domum_ornamentum class-presence guard.
     */
    public static void tickArchitectsTableVerify() {
        ATLCArchitectsTableLab.tickInWorldVerify();
    }

    /**
     * Keep the Stage 2 demo watchable: re-supply the lab's pending inputs whenever the
     * worker finishes a batch, so the citizen loops walk-to-table -> shape -> repeat forever.
     * Call only inside the MineColonies + domum_ornamentum class-presence guard.
     */
    public static void tickArchitectsTableDemoLoop() {
        ATLCArchitectsTableLab.tickDemoLoop();
    }

    /** Register the /atlc_table teleport command for the lab colony. Call only inside the guard. */
    public static void registerArchitectsTableCommand(final RegisterCommandsEvent event) {
        ATLCArchitectsTableLab.registerCommand(event);
    }

    /**
     * Production re-attach on server load (DEC-039 carry-over / Phase 2A): the engine drops
     * the ATLC housing modifier on its own save/load, so rebuild one per citizen from the
     * persistent ledger. No-op when the ledger has no citizen stats (influence engine is not
     * yet production-wired). Call only inside the MineColonies class-presence guard.
     */
    public static void reattachHousingModifiers(final ServerLevel level) {
        try {
            final ATLCStatusSavedData savedData = ATLCStatusSavedData.get(level);
            final ATLCStatusCollector collector = new ATLCStatusCollector(savedData);
            int total = 0;
            for (final com.minecolonies.api.colony.IColony colony
                    : com.minecolonies.api.colony.savedata.IServerColonySaveData
                            .getOrComputeSaveData(level).getColonies()) {
                total += collector.reAttachHappinessModifiers(colony);
            }
            if (total > 0) {
                LOGGER.info("[ATLC Core] re-attached {} housing happiness modifier(s) from the persistent ledger.", total);
            }
        } catch (final Throwable t) {
            LOGGER.error("[ATLC Core] housing modifier re-attach failed", t);
        }
    }

    private ATLCMineColoniesIntegration() {
    }
}

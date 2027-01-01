package com.allthechoices.core;

import org.slf4j.Logger;

import com.allthechoices.core.building.ATLCCompositeBlocks;
import com.allthechoices.core.building.ATLCMineColoniesIntegration;
import com.allthechoices.core.building.ATLCWallShowcaseYard;
import com.allthechoices.core.building.ATLCWearBlocks;
import com.allthechoices.core.building.ATLCWearYard;
import com.allthechoices.core.compat.ATLCCutterCraftLab;
import com.allthechoices.core.compat.ATLCCompositeWallSpikeLab;
import com.allthechoices.core.compat.ATLCThickWallSpikeLab;
import com.allthechoices.core.compat.ATLCWallAssemblyLab;
import com.allthechoices.core.compat.ATLCWallLedgerIntegrationLab;
import com.allthechoices.core.compat.ATLCWallSegmentCraftingLab;
import com.allthechoices.core.compat.ATLCWallStage4Lab;
import com.allthechoices.core.ATLCWallInspectorCommand;
import com.allthechoices.core.item.ATLCBatchLab;
import com.allthechoices.core.item.ATLCDataComponents;
import com.allthechoices.core.item.ATLCItems;
import com.allthechoices.core.item.ATLCWearLab;
import com.allthechoices.core.quality.ATLCQualityLab;
import com.allthechoices.core.quality.ATLCWallSegmentLab;
import com.allthechoices.core.wall.ATLCWallReaderLab;
import com.mojang.logging.LogUtils;

import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * All the Little Choices — core module.
 * Foundation for the pack's custom systems: parametric metallurgy data components,
 * realistic material properties, colony segments, citizen stats, background sim.
 * Other ATLC addons will depend on this jar.
 */
@Mod(ATLCCore.MODID)
public class ATLCCore {
    public static final String MODID = "atlc_core";
    private static final Logger LOGGER = LogUtils.getLogger();

    public ATLCCore(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(this::commonSetup);
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        // Phase 2B data components (DEC-037): the batch-quality tag that rides on produced
        // stacks. Vanilla NeoForge data components — registered before any stack is built.
        ATLCDataComponents.COMPONENTS.register(modEventBus);
        // Phase 3A wear content (DEC-041): the tiered wear_wall block + item. Vanilla-only —
        // registered unconditionally (no MineColonies guard needed; DEC-013 safe).
        ATLCWearBlocks.register(modEventBus);
        // Phase 3D Stage 0b composite wall (DEC-053 D1 a'): the composite wall block + item +
        // layer-stack BlockEntity type. Vanilla-only — registered unconditionally (DEC-013 safe).
        ATLCCompositeBlocks.register(modEventBus);
        // Phase 3D increment 2 (DEC-055): wall segment items — craftable data-carrier items
        // produced at the Architect's Table, consumed at placement. Vanilla-only.
        ATLCItems.register(modEventBus);
        // Spike A prototype lab (bible doc 13): blueprint round-trip at server start, dev-only.
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        // P0 milestone (bible doc 13 §BuildingEntry recon): custom MineColonies building
        // content. Class-presence guard — atlc_core must boot without MineColonies.
        if (hasMineColonies()) {
            ATLCMineColoniesIntegration.registerBuildingContent(modEventBus);
            // Phase 3B Stage 2 demo: /atlc_table teleports the player to the lab colony's
            // Architect's Table. Class-presence guard (DEC-013) — the lab references MC classes.
            NeoForge.EVENT_BUS.addListener(ATLCMineColoniesIntegration::registerArchitectsTableCommand);
        }
        NeoForge.EVENT_BUS.addListener(this::onServerStartedVerify);
        NeoForge.EVENT_BUS.addListener(this::onServerStartedGrowthLab);
        // Phase 1 quality slice (docs/07_PHASE_SPECS/phase1_quality_slice.md, DEC-035):
        // vanilla-only, no MineColonies guard needed.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedQualityLab);
        // Phase 1b live-citizen happiness bridge (docs/07_PHASE_SPECS/phase1b_live_citizen_bridge.md):
        // MineColonies-touching — only class-loaded inside the hasMineColonies() guard.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedBridgeLab);
        // Phase 2A status cascade (docs/07_PHASE_SPECS/phase2_status_and_skills.md): the
        // production re-attach-on-load hook + the dev status lab. MineColonies-touching —
        // only class-loaded inside the hasMineColonies() guard.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedReattach);
        NeoForge.EVENT_BUS.addListener(this::onServerStartedStatusLab);
        // Phase 2B batch-quality lab (docs/07_PHASE_SPECS/phase2_status_and_skills.md §2B):
        // vanilla NeoForge (ItemStack data components) — no MineColonies guard needed.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedBatchLab);
        // DEC-055 wall-segment lab (docs/07_PHASE_SPECS/phase3d_layered_wall_assembly.md):
        // pure data + registry reads — no MineColonies/Structurize, never halts.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedWallSegmentLab);
        // Phase 3D Increment 2 wall segment crafting + placement verification lab.
        // Pure computation, no world writes, never halts, re-run-safe.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedWallSegmentCraftingLab);
        // Phase 3D Stage 3 wall batch-quality ledger integration lab.
        // Tests master vs apprentice divergence, persistence, and backward compatibility.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedWallLedgerIntegrationLab);
        // Phase 3D Stage 4 lab: inspector legibility + insulation recipe era-gate.
        // Pure computation, never halts, re-run-safe.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedWallStage4Lab);
        // Phase 3D Stage 4 wall showcase yard (DEC-052 D4): visual proof of layered composite rendering.
        // Vanilla-only; try/catch so a yard failure never kills server start.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedWallShowcaseYard);
        // Phase 3D Stage 4 cutter craftability lab: proves DO Architect's Cutter recipe loads + era gate works.
        // Guarded by MineColonies + domum_ornamentum check inside the method.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedCutterCraftLab);
        // Phase 3A wear & degradation (docs/07_PHASE_SPECS/phase3a_degradation.md, DEC-041):
        // vanilla-only. The yard listener is registered BEFORE the wear lab — the lab reads
        // the yard's blocks back from the world (kill criterion 6c), so the yard must build first.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedWearYard);
        NeoForge.EVENT_BUS.addListener(this::onServerStartedWearLab);
        NeoForge.EVENT_BUS.addListener(this::onServerTickWearYard);
        NeoForge.EVENT_BUS.addListener(ATLCWearCommand::register);
        // Phase 3D Stage 4 wall inspector command.
        NeoForge.EVENT_BUS.addListener(ATLCWallInspectorCommand::register);
        // Phase 3D Stage 4 showcase-yard teleport ("I was unable to see it in world").
        NeoForge.EVENT_BUS.addListener(ATLCWallYardCommand::register);
        // Phase 3B DO cutter runtime recon (docs/17_PHASE3B_CUTTER_RECON.md, DEC-038):
        // MineColonies + domum_ornamentum-touching — only class-loaded inside the guards.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedDOReconLab);
        // Phase 3B Stage 0 DO block sanity (docs/07_PHASE_SPECS/phase3b_architects_table.md,
        // DEC-045 D4): flags buggy DO pieces before the build depends on them. Guarded the same way.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedDOBlockSanityLab);
        // Phase 3B Stage 1 Architect's Table lab (docs/07_PHASE_SPECS/phase3b_architects_table.md,
        // DEC-045 D2 Option B): registration + api-clean crafter proof. Guarded the same way.
        NeoForge.EVENT_BUS.addListener(this::onServerStartedArchitectsTableLab);
        // Phase 3B Stage 2 visible labor (kill criterion 6): retry the deferred worker
        // entity spawn on server ticks until the colony chunk entity-ticks, then run the
        // in-world verification phase (AI alive -> walking -> shaping -> batch complete).
        // Guarded the same way.
        NeoForge.EVENT_BUS.addListener(this::onServerTickArchitectsTableSpawn);
        // Phase 3D Stage 0 thick-wall fallback spike (docs/07_PHASE_SPECS/
        // phase3d_layered_wall_assembly.md Stage 0, DEC-052 D1): proves option (b) true
        // multi-block end-to-end. Registered LAST among the ServerStartedEvent handlers so
        // every other lab completes before run 1 halts the dedicated server for the save proof.
        // Needs only Structurize (pure Structurize + vanilla lab — no MineColonies classes).
        NeoForge.EVENT_BUS.addListener(this::onServerStartedThickWallSpikeLab);
        // Phase 3D Stage 0b composite-wall spike (docs/07_PHASE_SPECS/
        // phase3d_layered_wall_assembly.md Stage 0b, DEC-053 D1 a'): proves ATLC's OWN composite
        // wall block (block + BE layer stack) survives the blueprint->StructurePlacer pipeline AND
        // a full server stop/restart. Registered after the thick-wall lab; both labs run in the
        // same ServerStartedEvent pass, so only ONE may be enabled at a time (disable the other
        // in runs/server/config/atlc_core-common.toml before launching).
        NeoForge.EVENT_BUS.addListener(this::onServerStartedCompositeWallSpikeLab);
        // Phase 3D Stage 1 wall-reader lab (docs/07_PHASE_SPECS/
        // phase3d_layered_wall_assembly.md Stage 1, DEC-053): the expandable world->data
        // reader framework (composite BE reader + voxel-scan fallback). Vanilla-only lab —
        // NO ModList/class-load guard needed (unlike the spike handlers above, which need
        // Structurize). Registered LAST: run 1 halts the dedicated server, so only ONE
        // halting lab may be enabled at a time (disable the spikes in the config).
        NeoForge.EVENT_BUS.addListener(this::onServerStartedWallReaderLab);
        // Phase 3D Stage 2 physical layered blueprint lab (docs/07_PHASE_SPECS/
        // phase3d_layered_wall_assembly.md Stage 2, DEC-054): authored multi-layer wall
        // assemblies -> structure pack -> blueprint->StructurePlacer pipeline -> per-cell BE
        // layer stacks, then (dedicated) halt for the save proof. Needs Structurize, so it is
        // class-load-guarded like the spikes. Registered LAST: run 1 halts the dedicated
        // server, so only ONE halting lab may be enabled at a time (disable the others).
        NeoForge.EVENT_BUS.addListener(this::onServerStartedWallAssemblyLab);
        // Phase 3D Stage 2 viewing: /atlc_wall teleports the player to the built walls.
        // Guarded by Structurize presence INSIDE the handler (DEC-050) — registering the
        // method reference here does NOT class-load ATLCWallAssemblyLab.
        NeoForge.EVENT_BUS.addListener(this::onRegisterWallAssemblyCommand);
        LOGGER.info("[ATLC Core] booting — every little choice counts.");
    }

    private void onServerStarted(final ServerStartedEvent event) {
        if (!Config.BLUEPRINT_LAB.get())
            return;
        if (!ModList.get().isLoaded("structurize")) {
            LOGGER.warn("[ATLC Core] structurize not loaded — blueprint lab skipped (add MineColonies+Structurize jars to the dev run).");
            return;
        }
        // ATLCBlueprintLab is only class-loaded inside this guard, so its Structurize
        // imports never resolve when the mod is absent.
        ATLCBlueprintLab.runRoundTrip(event.getServer().overworld());
    }

    private void onServerStartedVerify(final ServerStartedEvent event) {
        if (hasMineColonies()) {
            ATLCMineColoniesIntegration.verifyBuildingRegistration(event.getServer().overworld());
        }
    }

    /**
     * P0 in-world test of the Growing Croft family (docs 00 §NEXT-P0 / 05 / 13,
     * DEC-033): drives the T1->T5 ladder through the engine's own work-order +
     * placer classes. Dev-only; requires MineColonies AND Structurize on the
     * classpath (ATLCGrowthLab is only class-loaded inside this guard).
     */
    private void onServerStartedGrowthLab(final ServerStartedEvent event) {
        if (!Config.GROWTH_LAB.get())
            return;
        if (!hasMineColonies() || !ModList.get().isLoaded("structurize")) {
            LOGGER.warn("[ATLC Core] growth lab skipped — needs MineColonies + Structurize in the dev run.");
            return;
        }
        ATLCMineColoniesIntegration.runGrowthLab(event.getServer().overworld());
    }

    /**
     * Phase 1 quality-slice lab (DEC-035): verifies the room -> building -> citizen
     * chain, NBT round-trip, physical-block mappings, and data-only extensibility on a
     * real running server. Pure computation + registry reads — no world writes, so
     * re-running at every server start is safe.
     */
    private void onServerStartedQualityLab(final ServerStartedEvent event) {
        if (!Config.QUALITY_LAB.get())
            return;
        ATLCQualityLab.run();
    }

    /**
     * Phase 1b bridge lab (docs/07_PHASE_SPECS/phase1b_live_citizen_bridge.md): attaches
     * the ATLC housing-quality modifier to real engine citizens and verifies the
     * engine's own happiness calculation reflects it. Dev-only; needs MineColonies.
     */
    private void onServerStartedBridgeLab(final ServerStartedEvent event) {
        if (!Config.BRIDGE_LAB.get())
            return;
        if (!hasMineColonies() || !ModList.get().isLoaded("structurize")) {
            LOGGER.warn("[ATLC Core] bridge lab skipped — needs MineColonies + Structurize in the dev run.");
            return;
        }
        // ATLCBridgeLab is only class-loaded inside this guard (via the integration
        // class), so its MineColonies imports never resolve when the mod is absent.
        ATLCMineColoniesIntegration.runBridgeLab(event.getServer().overworld());
    }

    /**
     * Phase 2A production hook (DEC-039 carry-over): rebuild the ATLC housing happiness
     * modifier from the persistent ledger on every server load, because the engine drops
     * it on its own save/load. No-op until the influence engine is production-wired and the
     * ledger holds citizen stats. MineColonies-touching — guarded.
     */
    private void onServerStartedReattach(final ServerStartedEvent event) {
        if (!hasMineColonies())
            return;
        ATLCMineColoniesIntegration.reattachHousingModifiers(event.getServer().overworld());
    }

    /**
     * Phase 2A status-cascade lab (docs/07_PHASE_SPECS/phase2_status_and_skills.md §2A):
     * proves the colony/nation status cascade, ledger persistence, re-attach, event-driven
     * recompute, and the DEC-040 housing weight on a real server. Dev-only; needs MineColonies.
     */
    private void onServerStartedStatusLab(final ServerStartedEvent event) {
        if (!Config.STATUS_LAB.get())
            return;
        if (!hasMineColonies() || !ModList.get().isLoaded("structurize")) {
            LOGGER.warn("[ATLC Core] status lab skipped — needs MineColonies + Structurize in the dev run.");
            return;
        }
        ATLCMineColoniesIntegration.runStatusLab(event.getServer().overworld());
    }

    /**
     * Phase 2B batch-quality lab (docs/07_PHASE_SPECS/phase2_status_and_skills.md §2B): proves
     * skill -> batch -> room -> citizen, the batch data component's ItemStack NBT round-trip, the
     * era gate, and legibility. Vanilla NeoForge (no MineColonies), but needs a running server for
     * registry access (ItemStack serialization).
     */
    private void onServerStartedBatchLab(final ServerStartedEvent event) {
        if (!Config.BATCH_LAB.get())
            return;
        ATLCBatchLab.run(event.getServer().overworld());
    }

    /**
     * DEC-055 wall-segment lab: proves the player-chosen frame -> insulation -> cladding
     * segment (any catalog block) resolves through the existing quality/wear math, and that
     * material quality AND workmanship (batch) both matter. Pure computation + registry reads
     * — no world writes, never halts, re-running at every server start is safe.
     */
    private void onServerStartedWallSegmentLab(final ServerStartedEvent event) {
        if (!Config.WALL_SEGMENT_LAB.get())
            return;
        ATLCWallSegmentLab.run();
    }

    /**
     * Phase 3D Increment 2 wall segment crafting + placement verification lab.
     * Tests craftWallSegment() logic and data component round-trip. Pure computation,
     * no world writes, never halts, re-run-safe.
     */
    private void onServerStartedWallSegmentCraftingLab(final ServerStartedEvent event) {
        if (!Config.WALL_SEGMENT_CRAFTING_LAB.get())
            return;
        ATLCWallSegmentCraftingLab.run(event.getServer().overworld());
    }

    /**
     * Phase 3D Stage 3 wall batch-quality ledger integration lab.
     * Tests master vs apprentice divergence, persistence, and backward compatibility.
     * Pure computation + registry reads, never halts, re-run-safe.
     */
    private void onServerStartedWallLedgerIntegrationLab(final ServerStartedEvent event) {
        if (!Config.WALL_LEDGER_INTEGRATION_LAB.get())
            return;
        ATLCWallLedgerIntegrationLab.run(event.getServer().overworld());
    }

    /**
     * Phase 3D Stage 4 lab: inspector legibility + insulation recipe era-gate.
     * Tests that the wall inspector produces readable output on both demo walls,
     * and that the insulation_board material is era-gated (rejected at era 1, accepted at era 2).
     * Pure computation, never halts, re-run-safe.
     */
    private void onServerStartedWallStage4Lab(final ServerStartedEvent event) {
        if (!Config.WALL_STAGE4_LAB.get())
            return;
        ATLCWallStage4Lab.run(event.getServer().overworld());
    }

    /**
     * Phase 3D Stage 4 Wall Showcase Yard (DEC-052 D4): builds four demonstration walls near spawn
     * showing distinct layered composite rendering. Vanilla-only; try/catch so a yard failure never
     * kills server start.
     */
    private void onServerStartedWallShowcaseYard(final ServerStartedEvent event) {
        if (!Config.WALL_SHOWCASE_YARD.get())
            return;
        try {
            ATLCWallShowcaseYard.ensureBuilt(event.getServer().overworld());
        } catch (final RuntimeException e) {
            LOGGER.error("[ATLC Core] wall showcase yard failed to build", e);
        }
    }

    /**
     * Phase 3D Stage 4 Cutter Craftability Lab: proves DO Architect's Cutter recipe loads server-side
     * and is reachable via our era-gated selection path. Guarded by MineColonies + domum_ornamentum check.
     */
    private void onServerStartedCutterCraftLab(final ServerStartedEvent event) {
        if (!Config.CUTTER_CRAFT_LAB.get())
            return;
        if (!hasMineColonies() || !ModList.get().isLoaded("domum_ornamentum")) {
            LOGGER.warn("[ATLC Core] Cutter craft lab skipped — needs MineColonies + domum_ornamentum in the dev run.");
            return;
        }
        try {
            ATLCCutterCraftLab.run(event.getServer().overworld());
        } catch (final RuntimeException e) {
            LOGGER.error("[ATLC Core] cutter craft lab failed", e);
        }
    }

    /**
     * Phase 3A Wear Yard (spec §6): builds the demo walls near spawn, pre-aged
     * wearYardAgeDays in-game days. Vanilla-only; try/catch so a yard failure never
     * kills server start (the lab then reports it readably instead of crashing the boot).
     */
    private void onServerStartedWearYard(final ServerStartedEvent event) {
        if (!Config.WEAR_YARD.get())
            return;
        try {
            ATLCWearYard.ensureBuilt(event.getServer().overworld(), Config.WEAR_YARD_AGE_DAYS.get());
        } catch (final RuntimeException e) {
            LOGGER.error("[ATLC Core] wear yard failed to build", e);
        }
    }

    /**
     * Phase 3A wear lab (spec §5): kill criteria 1-6 + backward compat. Runs AFTER the
     * yard (registration order above) so kill criterion 6c can read the yard's blocks
     * back from the world and assert model == render.
     */
    private void onServerStartedWearLab(final ServerStartedEvent event) {
        if (!Config.WEAR_LAB.get())
            return;
        ATLCWearLab.run(event.getServer().overworld());
    }

    /**
     * Phase 3A daily aging hook (spec §6 + perf budget §7): once per in-game day the yard
     * re-syncs its blockstates to live condition. Day-change detection lives inside the
     * yard — this handler does no per-tick work, only a cheap check per tick.
     */
    private void onServerTickWearYard(final ServerTickEvent.Post event) {
        if (!Config.WEAR_YARD.get())
            return;
        try {
            final ServerLevel overworld = event.getServer().overworld();
            if (ATLCWearYard.shouldAgeDaily(overworld)) {
                ATLCWearYard.ageAndRebuild(overworld, 1);
            }
        } catch (final RuntimeException e) {
            LOGGER.error("[ATLC Core] wear yard daily aging failed", e);
        }
    }

    /**
     * Phase 3B runtime recon (docs/17_PHASE3B_CUTTER_RECON.md): proves MineColonies' native
     * Domum Ornamentum cutter automation is live before the Architect's Table is designed
     * (DEC-038). Needs MineColonies + domum_ornamentum on the classpath.
     */
    private void onServerStartedDOReconLab(final ServerStartedEvent event) {
        if (!Config.DO_RECON_LAB.get())
            return;
        if (!hasMineColonies() || !ModList.get().isLoaded("domum_ornamentum")) {
            LOGGER.warn("[ATLC Core] DO recon skipped — needs MineColonies + domum_ornamentum in the dev run.");
            return;
        }
        ATLCMineColoniesIntegration.runDOReconLab(event.getServer().overworld());
    }

    /**
     * Phase 3B Stage 0 DO block sanity (spec §Stage 0, DEC-045 D4): the user reported DO
     * blocks as buggy in their own play, so this runs before the Architect's Table build
     * depends on them — registry/item-form/blockstate checks + an in-world round-trip +
     * the cutter-output catalog audit. Needs MineColonies + domum_ornamentum.
     */
    private void onServerStartedDOBlockSanityLab(final ServerStartedEvent event) {
        if (!Config.DO_BLOCK_SANITY_LAB.get())
            return;
        if (!hasMineColonies() || !ModList.get().isLoaded("domum_ornamentum")) {
            LOGGER.warn("[ATLC Core] DO block sanity skipped — needs MineColonies + domum_ornamentum in the dev run.");
            return;
        }
        ATLCMineColoniesIntegration.runDOBlockSanityLab(event.getServer().overworld());
    }

    /**
     * Phase 3B Stage 1 Architect's Table lab (spec §Stage 1, DEC-045 D2 Option B):
     * building/job registration, cutter-recipe recognition by the api-clean crafter's
     * work logic, a consume→produce work cycle, and the job→AI tick chain on a real
     * data-only citizen. Needs MineColonies + domum_ornamentum (reads cutter recipes).
     */
    private void onServerStartedArchitectsTableLab(final ServerStartedEvent event) {
        if (!Config.ARCHITECTS_TABLE_LAB.get())
            return;
        if (!hasMineColonies() || !ModList.get().isLoaded("domum_ornamentum")) {
            LOGGER.warn("[ATLC Core] architects-table lab skipped — needs MineColonies + domum_ornamentum in the dev run.");
            return;
        }
        ATLCMineColoniesIntegration.runArchitectsTableLab(event.getServer().overworld());
    }

    /**
     * Phase 3D Stage 0 thick-wall fallback spike (docs/07_PHASE_SPECS/
     * phase3d_layered_wall_assembly.md Stage 0, DEC-052 D1): the DO composite block does not
     * exist, so this arms fallback option (b) "true multi-block" with hard evidence — a
     * 3-thick insulated + 1-thick medieval wall synthesized -> packed -> read back -> placed
     * via the builder pipeline -> verified -> (dedicated) server halted so run 2 can prove the
     * walls survive save/load. Needs only Structurize.
     */
    private void onServerStartedThickWallSpikeLab(final ServerStartedEvent event) {
        if (!Config.THICK_WALL_SPIKE_LAB.get())
            return;
        if (!ModList.get().isLoaded("structurize")) {
            LOGGER.warn("[ATLC Core] thick-wall spike skipped — needs Structurize in the dev run.");
            return;
        }
        // ATLCThickWallSpikeLab is only class-loaded inside this guard, so its Structurize
        // imports never resolve when the mod is absent.
        ATLCThickWallSpikeLab.run(event.getServer().overworld());
    }

    /**
     * Phase 3D Stage 0b composite-wall spike (docs/07_PHASE_SPECS/
     * phase3d_layered_wall_assembly.md Stage 0b, DEC-053 D1 a'): a 4x4x1 composite-wall
     * blueprint is synthesized -> packed -> read back -> placed via the builder pipeline,
     * each cell's BE layer stack stamped, then (dedicated) halted so run 2 can prove blocks
     * AND layer NBT survive save/load. Needs only Structurize.
     */
    private void onServerStartedCompositeWallSpikeLab(final ServerStartedEvent event) {
        if (!Config.COMPOSITE_WALL_SPIKE_LAB.get())
            return;
        if (!ModList.get().isLoaded("structurize")) {
            LOGGER.warn("[ATLC Core] composite-wall spike skipped — needs Structurize in the dev run.");
            return;
        }
        // ATLCCompositeWallSpikeLab is only class-loaded inside this guard, so its Structurize
        // imports never resolve when the mod is absent (DEC-050).
        ATLCCompositeWallSpikeLab.run(event.getServer().overworld());
    }

    /**
     * Phase 3D Stage 1 wall-reader lab (docs/07_PHASE_SPECS/
     * phase3d_layered_wall_assembly.md Stage 1, DEC-053): places 3 composite walls +
     * 1 loose voxel wall (direct placement), proves the expandable reader registry
     * reads them back with layers + R/U == the ATLCRoomInstance data model exactly,
     * then (dedicated) halts so run 2 can prove the reads survive save/load.
     *
     * <p>Differs from the spike handlers on purpose: ATLCWallReaderLab imports ONLY
     * vanilla + ATLC classes (no Structurize/MineColonies), so there is nothing to
     * class-load-guard (DEC-050 N/A) and no ModList check — config guard only.
     */
    private void onServerStartedWallReaderLab(final ServerStartedEvent event) {
        if (!Config.WALL_READER_LAB.get())
            return;
        ATLCWallReaderLab.run(event.getServer().overworld());
    }

    /**
     * Phase 3D Stage 2 physical layered blueprint lab (docs/07_PHASE_SPECS/
     * phase3d_layered_wall_assembly.md Stage 2, DEC-054): authored multi-layer wall
     * assemblies (catalog ids + DEC-054 roles) are synthesized into a structure pack and
     * placed via the blueprint->StructurePlacer pipeline, each cell's BE layer stack
     * stamped, then (dedicated) halted so run 2 can prove the authored walls AND layer NBT
     * survive save/load. Needs only Structurize.
     */
    private void onServerStartedWallAssemblyLab(final ServerStartedEvent event) {
        if (!Config.WALL_ASSEMBLY_LAB.get())
            return;
        if (!ModList.get().isLoaded("structurize")) {
            LOGGER.warn("[ATLC Core] wall-assembly lab skipped — needs Structurize in the dev run.");
            return;
        }
        // ATLCWallAssemblyLab is only class-loaded inside this guard (DEC-050).
        ATLCWallAssemblyLab.run(event.getServer().overworld());
    }

    /**
     * Register /atlc_wall (dev viewing command) on the game bus. Guarded by Structurize
     * presence INSIDE the handler: registering this method reference does not class-load
     * ATLCWallAssemblyLab (which imports Structurize), so ATLCCore boots fine without it
     * (DEC-050). Mirrors the /atlc_table + /atlc_wear_age registration pattern.
     */
    private void onRegisterWallAssemblyCommand(final RegisterCommandsEvent event) {
        if (!ModList.get().isLoaded("structurize")) {
            return;
        }
        ATLCWallAssemblyLab.registerCommand(event);
    }

    /**
     * Phase 3B Stage 2 (spec §"The visible labor", kill criterion 6): retry the deferred
     * Architect's Table worker entity spawn on server ticks. The spawn is gated by the colony
     * chunk being entity-ticking (no player ticket at ServerStarted on a playerless server),
     * so this fires it as soon as a player connects (dev client) or a keep-loaded ticket lands.
     * Cheap per-tick check; needs MineColonies + domum_ornamentum.
     */
    private void onServerTickArchitectsTableSpawn(final ServerTickEvent.Post event) {
        if (!Config.ARCHITECTS_TABLE_LAB.get())
            return;
        if (!hasMineColonies() || !ModList.get().isLoaded("domum_ornamentum"))
            return;
        ATLCMineColoniesIntegration.tickArchitectsTableSpawn();
        ATLCMineColoniesIntegration.tickArchitectsTableVerify();
        // Demo loop: re-supply inputs so the worker shapes forever (Stage 2 watchability).
        ATLCMineColoniesIntegration.tickArchitectsTableDemoLoop();
    }

    /** True when the MineColonies jar is on the classpath (classes NOT initialized). */
    private static boolean hasMineColonies() {
        try {
            Class.forName("com.minecolonies.apiimp.CommonMinecoloniesAPIImpl", false,
                    ATLCCore.class.getClassLoader());
            return true;
        } catch (final Throwable t) {
            return false;
        }
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        if (Config.LOG_BOOT_MESSAGE.get())
            LOGGER.info("[ATLC Core] common setup complete.");
    }
}

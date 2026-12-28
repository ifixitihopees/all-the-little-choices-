package com.allthechoices.core;

import org.slf4j.Logger;

import com.allthechoices.core.building.ATLCMineColoniesIntegration;
import com.allthechoices.core.item.ATLCBatchLab;
import com.allthechoices.core.item.ATLCDataComponents;
import com.allthechoices.core.quality.ATLCQualityLab;
import com.mojang.logging.LogUtils;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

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
        // Spike A prototype lab (bible doc 13): blueprint round-trip at server start, dev-only.
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        // P0 milestone (bible doc 13 §BuildingEntry recon): custom MineColonies building
        // content. Class-presence guard — atlc_core must boot without MineColonies.
        if (hasMineColonies()) {
            ATLCMineColoniesIntegration.registerBuildingContent(modEventBus);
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

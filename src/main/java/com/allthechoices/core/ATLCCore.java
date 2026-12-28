package com.allthechoices.core;

import org.slf4j.Logger;

import com.allthechoices.core.building.ATLCMineColoniesIntegration;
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

package com.allthechoices.core;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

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
        LOGGER.info("[ATLC Core] booting — every little choice counts.");
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        if (Config.LOG_BOOT_MESSAGE.get())
            LOGGER.info("[ATLC Core] common setup complete.");
    }
}

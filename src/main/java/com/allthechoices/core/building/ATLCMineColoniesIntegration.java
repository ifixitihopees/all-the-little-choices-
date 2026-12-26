package com.allthechoices.core.building;

import org.slf4j.Logger;

import com.allthechoices.core.ATLCCore;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.apiimp.CommonMinecoloniesAPIImpl;
import com.mojang.logging.LogUtils;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;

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

    /** Register block/item/building-entry content. Call from the mod constructor. */
    public static void registerBuildingContent(final IEventBus modEventBus) {
        ATLCBlocks.BLOCKS.register(modEventBus);
        ATLCBlocks.ITEMS.register(modEventBus);
        ATLCBuildings.BUILDINGS.register(modEventBus);
        LOGGER.info("[ATLC Core] MineColonies integration: registering custom building content '{}'.",
                PROTOTYPE_HUT_KEY);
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
        } catch (final Throwable t) {
            LOGGER.error("[ATLC Core] BUILDING VERIFY: ERROR — {}", t.toString(), t);
        }
    }

    private ATLCMineColoniesIntegration() {
    }
}

package com.allthechoices.core.building;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.allthechoices.core.quality.ATLCCatalogs;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Wall Showcase Yard (Phase 3D Stage 4, DEC-052 D4): visual proof that the layered composite wall system works —
 * user walks up in the dev client and SEES distinct material walls rendered from their BE layer stacks.
 *
 * <p>Four demonstration walls showcasing the full range: modern insulated (masterwork), renaissance brick (standard),
 * medieval mud (apprentice, weathered), and a contrast wall (rough apprentice batch). Each wall is stamped with its
 * complete layer stack in the BE, then the blockstate is set to render the correct exterior material.
 *
 * <p>Vanilla-only (no MineColonies imports); idempotent; never throws out of the listener.
 */
public final class ATLCWallShowcaseYard {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC ShowcaseYard] ";

    /** Yard origin (offset from Wear Yard for walkability). */
    public static BlockPos origin(final ServerLevel level) {
        return ATLCWearYard.origin(level).offset(0, 0, -8);
    }

    private static ATLCCatalogs catalogs;
    private static boolean built;

    private ATLCWallShowcaseYard() {
    }

    /** Build the showcase yard. Call once at server start. */
    public static synchronized void ensureBuilt(final ServerLevel level) {
        if (built) {
            return;
        }
        if (catalogs == null) {
            catalogs = ATLCCatalogs.loadFromJar();
        }
        built = true;
        rebuild(level);
    }

    private static void rebuild(final ServerLevel level) {
        final BlockPos origin = origin(level);
        
        // Clear the yard box (4 walls, 5 wide x 3 tall each, spaced ~6 blocks apart in X).
        for (int x = -2; x <= 20; x++) {
            for (int y = -1; y <= 4; y++) {
                for (int z = -1; z <= 1; z++) {
                    level.setBlock(origin.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        
        // Lay the floor (stone bricks for visual grounding).
        for (int x = -2; x <= 20; x++) {
            for (int z = -1; z <= 1; z++) {
                level.setBlock(origin.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            }
        }

        // Build the four showcase walls.
        final BlockPos modernAnchor = origin.offset(0, 0, 0);
        buildWall(level, modernAnchor, "modern_insulated", 90.0f, 1.0f);

        final BlockPos renaissanceAnchor = origin.offset(7, 0, 0);
        buildWall(level, renaissanceAnchor, "renaissance_brick", 45.0f, 1.0f);

        final BlockPos medievalAnchor = origin.offset(14, 0, 0);
        buildWall(level, medievalAnchor, "medieval_mud", 30.0f, 0.50f);

        final BlockPos contrastAnchor = origin.offset(21, 0, 0);
        buildWall(level, contrastAnchor, "modern_insulated", 20.0f, 0.30f);

        LOGGER.info(TAG + "Showcase Yard built at {} — four walls demonstrating layered composite rendering.", origin);
        LOGGER.info(TAG + "Walk to the yard and use /atlc_inspect_wall <x> <y> <z> to inspect each wall's layers.");
    }

    /**
     * Build one 5x3 showcase wall with the given assembly, batch quality, and integrity.
     * Stamps the BE layer stack, then sets the blockstate exterior property to render correctly.
     */
    private static void buildWall(final ServerLevel level, final BlockPos anchor, 
            final String assemblyId, final float batchQuality, final float integrity) {
        
        // Get the assembly definition from catalogs (or use hardcoded for showcase).
        List<ATLCCompositeWallBE.Layer> layers = getAssemblyLayers(assemblyId, batchQuality, integrity);
        
        // Build 5 wide x 3 tall.
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 5; x++) {
                final BlockPos pos = anchor.offset(x, y, 0);
                
                // Place the composite wall block with DEFAULT exterior (BE auto-mints via EntityBlock path).
                BlockState initialState = ATLCCompositeBlocks.COMPOSITE_WALL.get().defaultBlockState();
                level.setBlock(pos, initialState, 3);
                
                // Stamp the layer stack into the BE.
                if (level.getBlockEntity(pos) instanceof ATLCCompositeWallBE be) {
                    be.setLayers(layers);
                    
                    // Get the exterior material from the stamped layers and update blockstate.
                    var exteriorMaterial = be.getExteriorMaterial();
                    BlockState newState = initialState.setValue(
                            ATLCCompositeWall.EXTERIOR_MATERIAL, exteriorMaterial);
                    level.setBlock(pos, newState, 3);
                    
                    LOGGER.debug(TAG + "Stamped {} at {} with exterior={}", assemblyId, pos, exteriorMaterial);
                }
            }
        }

        LOGGER.info(TAG + "Built {} wall at {} — batch {}, integrity {}", 
                assemblyId, anchor, String.format("%.0f", batchQuality), String.format("%.2f", integrity));
        LOGGER.info(TAG + "  Layers: {}", layers);
    }

    /**
     * Get the layer stack for a showcase assembly. These mirror the Stage 2 authored assemblies
     * but with explicit batch quality and integrity values for visual demonstration.
     */
    private static List<ATLCCompositeWallBE.Layer> getAssemblyLayers(final String assemblyId, 
            final float batchQuality, final float integrity) {
        final List<ATLCCompositeWallBE.Layer> layers = new ArrayList<>();

        switch (assemblyId) {
            case "modern_insulated" -> {
                // gray_concrete x1 | insulation_board x2 | gypsum_board x1
                layers.add(new ATLCCompositeWallBE.Layer("atlc:gray_concrete", 1, integrity, batchQuality));
                layers.add(new ATLCCompositeWallBE.Layer("atlc:insulation_board", 2, integrity, batchQuality));
                layers.add(new ATLCCompositeWallBE.Layer("atlc:gypsum_board", 1, integrity, batchQuality));
            }
            case "renaissance_brick" -> {
                // bricks x2 | oak_planks x1
                layers.add(new ATLCCompositeWallBE.Layer("atlc:bricks", 2, integrity, batchQuality));
                layers.add(new ATLCCompositeWallBE.Layer("atlc:oak_planks", 1, integrity, batchQuality));
            }
            case "medieval_mud" -> {
                // mud_bricks x2
                layers.add(new ATLCCompositeWallBE.Layer("atlc:mud_bricks", 2, integrity, batchQuality));
            }
            default -> throw new IllegalArgumentException("Unknown assembly: " + assemblyId);
        }

        return layers;
    }
}
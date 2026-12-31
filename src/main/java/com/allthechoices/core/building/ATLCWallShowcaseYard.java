package com.allthechoices.core.building;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.allthechoices.core.quality.ATLCCatalogs;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Wall Showcase Yard (Phase 3D Stage 4, DEC-052 D4): visual proof that the layered
 * composite wall system works — the user walks up in the dev client and SEES the layer
 * stack rather than a solid coloured cube.
 *
 * <p>Layout, all relative to {@link #origin}:
 * <ul>
 *   <li>four straight runs along X, each 5 wide x 3 tall. Facing alternates between runs so
 *       the yard shows both the cladding side and the interior-finish side of the same
 *       assembly — the user's "the outer and inner sides should be different".</li>
 *   <li>one L-shaped corner run. The exposed end face and the top course carry the
 *       cross-section strata, which is the "until the corner" reveal: those faces are only
 *       visible where no neighbouring block covers them.</li>
 * </ul>
 *
 * <p>Every cell is stamped through {@link ATLCCompositeWallVisuals} so the rendered
 * blockstate can never drift from the BE layer stack — that drift is what made the previous
 * yard read as plain solid blocks.
 *
 * <p>Vanilla-only (no MineColonies imports); idempotent; never throws out of the listener.
 */
public final class ATLCWallShowcaseYard {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC ShowcaseYard] ";

    private static final int WALL_WIDTH = 5;
    private static final int WALL_SPACING = 6;
    private static final int WALL_HEIGHT = 3;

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

        clearYard(level, origin);
        layFloor(level, origin);

        // Straight runs along X. Facing alternates so the yard shows the cladding side on
        // one run and the interior side on the next.
        buildRun(level, origin, Direction.Axis.X, WALL_WIDTH, WALL_HEIGHT,
                assemblyLayers("modern_insulated", 90.0f, 1.0f),
                ATLCCompositeWall.WallFacing.SOUTH);
        buildRun(level, origin.offset(WALL_SPACING, 0, 0), Direction.Axis.X, WALL_WIDTH, WALL_HEIGHT,
                assemblyLayers("renaissance_brick", 45.0f, 1.0f),
                ATLCCompositeWall.WallFacing.NORTH);
        buildRun(level, origin.offset(2 * WALL_SPACING, 0, 0), Direction.Axis.X, WALL_WIDTH, WALL_HEIGHT,
                assemblyLayers("medieval_mud", 30.0f, 0.50f),
                ATLCCompositeWall.WallFacing.SOUTH);
        buildRun(level, origin.offset(3 * WALL_SPACING, 0, 0), Direction.Axis.X, WALL_WIDTH, WALL_HEIGHT,
                assemblyLayers("modern_insulated", 20.0f, 0.30f),
                ATLCCompositeWall.WallFacing.NORTH);

        // L-shaped corner: run along X, then turn and run along Z. The turn exposes the
        // cross-section on the outer end face and along the top course.
        final BlockPos cornerAnchor = origin.offset(4 * WALL_SPACING, 0, 0);
        buildRun(level, cornerAnchor, Direction.Axis.X, 4, WALL_HEIGHT,
                assemblyLayers("modern_insulated", 90.0f, 1.0f),
                ATLCCompositeWall.WallFacing.SOUTH);
        buildRun(level, cornerAnchor.offset(3, 0, 1), Direction.Axis.Z, 4, WALL_HEIGHT,
                assemblyLayers("modern_insulated", 90.0f, 1.0f),
                ATLCCompositeWall.WallFacing.EAST);

        LOGGER.info(TAG + "Showcase Yard built at {} — 4 straight runs + 1 corner run.", origin);
        LOGGER.info(TAG + "Walk to the yard; /atlc_inspect_wall <x> <y> <z> reads a wall's layers.");
        logRenderStates(level, origin);
    }

    /**
     * Log the render state actually written at each run's anchor, so the server log says what
     * SHOULD be visible where (exterior texture + which way the cladding faces) instead of
     * leaving "does it look layered?" entirely to eyeballing.
     */
    private static void logRenderStates(final ServerLevel level, final BlockPos origin) {
        final BlockPos[] anchors = {
                origin,
                origin.offset(WALL_SPACING, 0, 0),
                origin.offset(2 * WALL_SPACING, 0, 0),
                origin.offset(3 * WALL_SPACING, 0, 0),
                origin.offset(4 * WALL_SPACING, 0, 0),
        };
        final String[] names = {"modern insulated", "renaissance brick", "medieval mud",
                "modern insulated (worn)", "corner run"};
        for (int i = 0; i < anchors.length; i++) {
            final BlockState state = level.getBlockState(anchors[i]);
            if (!state.is(ATLCCompositeBlocks.COMPOSITE_WALL.get())) {
                LOGGER.warn(TAG + "Run '{}' at {} is not a composite wall — state {}",
                        names[i], anchors[i], state.getBlock());
                continue;
            }
            LOGGER.info(TAG + "Run '{}' at {} renders facing={} exterior={}",
                    names[i], anchors[i],
                    state.getValue(ATLCCompositeWall.FACING),
                    state.getValue(ATLCCompositeWall.EXTERIOR_MATERIAL));
        }
    }

    /** Clear the yard volume so a rebuild is idempotent. */
    private static void clearYard(final ServerLevel level, final BlockPos origin) {
        for (int x = -2; x <= 32; x++) {
            for (int y = -1; y <= 4; y++) {
                for (int z = -2; z <= 6; z++) {
                    level.setBlock(origin.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
    }

    /** Stone-brick floor for visual grounding. */
    private static void layFloor(final ServerLevel level, final BlockPos origin) {
        for (int x = -2; x <= 32; x++) {
            for (int z = -2; z <= 6; z++) {
                level.setBlock(origin.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            }
        }
    }

    /**
     * Build one straight run of composite wall cells.
     *
     * @param axis   {@link Direction.Axis#X} for a run along X, {@code Z} for a run along Z
     * @param facing which horizontal direction the cladding faces — sets the wall plane so
     *               runs along X and runs along Z both render correctly
     */
    private static void buildRun(final ServerLevel level,
                                 final BlockPos anchor,
                                 final Direction.Axis axis,
                                 final int length,
                                 final int height,
                                 final List<ATLCCompositeWallBE.Layer> layers,
                                 final ATLCCompositeWall.WallFacing facing) {
        for (int y = 0; y < height; y++) {
            for (int i = 0; i < length; i++) {
                final BlockPos pos = axis == Direction.Axis.X
                        ? anchor.offset(i, y, 0)
                        : anchor.offset(0, y, i);

                final BlockState placed = ATLCCompositeBlocks.COMPOSITE_WALL.get().defaultBlockState();
                level.setBlock(pos, placed, 3);

                if (level.getBlockEntity(pos) instanceof ATLCCompositeWallBE be) {
                    be.setLayers(layers);
                    ATLCCompositeWallVisuals.apply(level, pos, placed, be, facing);
                }
            }
        }
    }

    /**
     * Layer stacks for the showcase assemblies. These mirror the Stage 2 authored
     * assemblies but carry explicit batch quality and integrity for the demonstration.
     */
    private static List<ATLCCompositeWallBE.Layer> assemblyLayers(final String assemblyId,
                                                                  final float batchQuality,
                                                                  final float integrity) {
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
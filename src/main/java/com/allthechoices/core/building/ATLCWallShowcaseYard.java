package com.allthechoices.core.building;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Wall Showcase Yard (Phase 3D Stage 4, DEC-052 D4): visual proof that the layered
 * composite wall system works — the user walks up in the dev client and SEES the layer
 * stack rather than a solid coloured cube.
 *
 * <p>Layout, all relative to {@link #origin}:
 * <ul>
 *   <li>run 1 (x 0..4, 3 tall, cladding SOUTH) — modern insulated, gray_concrete outside;</li>
 *   <li>run 2 (x 6..10, 3 tall, cladding NORTH) — renaissance brick, so a viewer standing
 *       south of the yard sees this run's INTERIOR plaster face and has to walk round to see
 *       the brick — "the outer and inner sides should be different";</li>
 *   <li>run 3 (x 12..16, 3 tall, cladding SOUTH) — medieval mud brick;</li>
 *   <li>run 4 (x 18..22, <b>1 tall</b>, cladding SOUTH) — the cutaway: one course is short
 *       enough to look down onto, so the cross-section strata on its top face are visible
 *       from standing height. This is the run the teleport puts you in front of;</li>
 *   <li>L corner (x 24..27 along X, then z 1..4 along Z) — both end faces and the turn, the
 *       "until the corner then you only should see the outside" reveal.</li>
 * </ul>
 *
 * <p>Every cell is stamped through {@link ATLCCompositeWallVisuals} so the rendered
 * blockstate can never drift from the BE layer stack, and the yard verifies itself after
 * building: every cell must read back as a composite wall carrying the expected exterior
 * material and facing, or the log says so. A yard that silently failed to build is exactly
 * how the 2026-12-30 "I can't see it in world" round went wrong.
 *
 * <p>Rebuilds at every server start (idempotent — it clears its own footprint first), so
 * the demo is present in EVERY world you open, not just the first one of the session. The
 * old {@code static boolean built} guard made the yard vanish in any second world, which is
 * precisely what the fresh-world check does.
 *
 * <p>Vanilla-only (no MineColonies imports); never throws out of the listener.
 */
public final class ATLCWallShowcaseYard {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC ShowcaseYard] ";

    private static final int WALL_WIDTH = 5;
    private static final int WALL_HEIGHT = 3;
    /** Distance between run anchors, so every run also shows its two cut ends. */
    private static final int RUN_SPACING = 6;
    /** Depth of the paved walkway in front of the straight runs. */
    private static final int WALKWAY_DEPTH = 2;

    private static final int RUN1_X = 0;
    private static final int RUN2_X = RUN_SPACING;
    private static final int RUN3_X = 2 * RUN_SPACING;
    private static final int CUTAWAY_X = 3 * RUN_SPACING;
    private static final int CORNER_X = 4 * RUN_SPACING;
    private static final int CORNER_ARM_LENGTH = 4;

    /** Yard origin (offset from the Wear Yard so the two never collide). */
    public static BlockPos origin(final ServerLevel level) {
        return ATLCWearYard.origin(level).offset(0, 0, -8);
    }

    /** Y the walls stand at (floor course is {@code baseY - 1}). Set by {@link #rebuild}. */
    private static int baseY = Integer.MIN_VALUE;
    private static boolean built;

    private ATLCWallShowcaseYard() {
    }

    /** Build the showcase yard. Call once at server start; safe to call again. */
    public static synchronized void ensureBuilt(final ServerLevel level) {
        rebuild(level);
    }

    public static synchronized boolean isBuilt() {
        return built;
    }

    /** Where to drop a player to see the yard — on the walkway in front of the cutaway run. */
    public static synchronized BlockPos viewpoint(final ServerLevel level) {
        final BlockPos origin = origin(level);
        final int y = baseY == Integer.MIN_VALUE ? origin.getY() : baseY;
        return new BlockPos(origin.getX() + CUTAWAY_X + WALL_WIDTH / 2, y, origin.getZ() + WALKWAY_DEPTH);
    }

    // ------------------------------------------------------------------ build

    private static void rebuild(final ServerLevel level) {
        final BlockPos origin = origin(level);
        final List<Cell> cells = new ArrayList<>();

        baseY = groundLevel(level, origin);

        // Runs 1-3: three courses tall; two show cladding to the viewer, one shows plaster.
        layRun(level, origin, RUN1_X, WALL_WIDTH, WALL_HEIGHT,
                assemblyLayers("modern_insulated", 90.0f, 1.0f), Direction.SOUTH, cells);
        layRun(level, origin, RUN2_X, WALL_WIDTH, WALL_HEIGHT,
                assemblyLayers("renaissance_brick", 45.0f, 1.0f), Direction.NORTH, cells);
        layRun(level, origin, RUN3_X, WALL_WIDTH, WALL_HEIGHT,
                assemblyLayers("medieval_mud", 30.0f, 0.50f), Direction.SOUTH, cells);
        // Cutaway: a single course, so its top face is visible from standing height.
        layRun(level, origin, CUTAWAY_X, WALL_WIDTH, 1,
                assemblyLayers("modern_insulated", 90.0f, 1.0f), Direction.SOUTH, cells);

        // The corner arm's ground has to be levelled BEFORE the arm's cells are built.
        paveCornerArm(level, origin);

        // L corner: an X run that turns into a Z run. The turn exposes both end faces.
        final BlockPos corner = new BlockPos(origin.getX() + CORNER_X, baseY, origin.getZ());
        buildRun(level, corner, Direction.Axis.X, CORNER_ARM_LENGTH, WALL_HEIGHT,
                assemblyLayers("modern_insulated", 90.0f, 1.0f), Direction.SOUTH, cells);
        buildRun(level, corner.offset(CORNER_ARM_LENGTH - 1, 0, 1), Direction.Axis.Z, CORNER_ARM_LENGTH,
                WALL_HEIGHT, assemblyLayers("modern_insulated", 90.0f, 1.0f), Direction.EAST, cells);

        built = true;
        logMap(origin);
        verify(level, cells);
    }

    /**
     * The Y the walls stand at: one above the highest ground the yard covers. Spawn height is
     * the baseline, but a yard half-buried in a hillside is invisible — and being visible is
     * the only thing a demo has to do.
     *
     * <p>The yard's OWN walls are skipped in the scan. They are the only thing it builds above
     * the floor course, so leaving them in made every rebuild read the previous rebuild's wall
     * tops as ground and climb three blocks (first restart after the guard was removed landed
     * at floor Y=79 instead of 76). Leaves and logs are skipped too, so a tree cannot lift the
     * whole yard onto a plinth.
     */
    private static int groundLevel(final ServerLevel level, final BlockPos origin) {
        final int spawnY = origin.getY();
        int highest = spawnY - 1;
        for (final BlockPos column : footprint(origin)) {
            for (int y = Math.min(spawnY + 32, level.getMaxBuildHeight() - 1); y >= spawnY - 24; y--) {
                final BlockPos pos = new BlockPos(column.getX(), y, column.getZ());
                final BlockState state = level.getBlockState(pos);
                if (state.isAir() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)
                        || state.is(ATLCCompositeBlocks.COMPOSITE_WALL.get())) {
                    continue;
                }
                if (y > highest) {
                    highest = y;
                }
                break;
            }
        }
        return highest + 1;
    }

    /** Every column the yard touches: the run strip, the walkway and the corner arm. */
    private static List<BlockPos> footprint(final BlockPos origin) {
        final List<BlockPos> columns = new ArrayList<>();
        for (int x = RUN1_X - 1; x <= CORNER_X + CORNER_ARM_LENGTH + 1; x++) {
            for (int z = -1; z <= WALKWAY_DEPTH + 1; z++) {
                columns.add(new BlockPos(origin.getX() + x, 0, origin.getZ() + z));
            }
        }
        for (int z = WALKWAY_DEPTH; z <= CORNER_ARM_LENGTH + 1; z++) {
            for (int dx = -2; dx <= 2; dx++) {
                columns.add(new BlockPos(origin.getX() + CORNER_X + CORNER_ARM_LENGTH - 1 + dx, 0,
                        origin.getZ() + z));
            }
        }
        return columns;
    }

    /** Clear a run's volume, level its floor, and build the wall cells. */
    private static void layRun(final ServerLevel level,
                               final BlockPos origin,
                               final int xOffset,
                               final int length,
                               final int height,
                               final List<ATLCCompositeWallBE.Layer> layers,
                               final Direction facing,
                               final List<Cell> cells) {
        for (int x = xOffset - 1; x <= xOffset + length; x++) {
            for (int z = -1; z <= WALKWAY_DEPTH; z++) {
                clearAndFloor(level, origin.getX() + x, origin.getZ() + z, Math.max(height, WALL_HEIGHT));
            }
        }
        final BlockPos anchor = new BlockPos(origin.getX() + xOffset, baseY, origin.getZ());
        buildRun(level, anchor, Direction.Axis.X, length, height, layers, facing, cells);
    }

    /** Levelling + floor for the corner arm and the strip beside it. */
    private static void paveCornerArm(final ServerLevel level, final BlockPos origin) {
        final int armX = origin.getX() + CORNER_X + CORNER_ARM_LENGTH - 1;
        for (int z = WALKWAY_DEPTH; z <= CORNER_ARM_LENGTH + 1; z++) {
            for (int dx = -2; dx <= 2; dx++) {
                clearAndFloor(level, armX + dx, origin.getZ() + z, WALL_HEIGHT);
            }
        }
    }

    /** Empty {@code clearance} blocks of air above the floor course, and pave the floor. */
    private static void clearAndFloor(final ServerLevel level, final int worldX, final int worldZ,
                                      final int clearance) {
        for (int y = 0; y <= clearance + 1; y++) {
            level.setBlock(new BlockPos(worldX, baseY + y, worldZ), Blocks.AIR.defaultBlockState(), 3);
        }
        for (int y = baseY - 2; y >= baseY - 24; y--) {
            final BlockPos under = new BlockPos(worldX, y, worldZ);
            if (!level.getBlockState(under).isAir()) {
                break; // solid ground reached — no plinth needed below this
            }
            level.setBlock(under, Blocks.STONE_BRICKS.defaultBlockState(), 3);
        }
        level.setBlock(new BlockPos(worldX, baseY - 1, worldZ), Blocks.STONE_BRICKS.defaultBlockState(), 3);
    }

    /**
     * Build one straight run of composite wall cells.
     *
     * @param axis   {@link Direction.Axis#X} for a run along X, {@code Z} for a run along Z
     * @param facing which horizontal direction the cladding faces — sets which side is
     *               outside, so runs along X and runs along Z both render correctly
     */
    private static void buildRun(final ServerLevel level,
                                 final BlockPos anchor,
                                 final Direction.Axis axis,
                                 final int length,
                                 final int height,
                                 final List<ATLCCompositeWallBE.Layer> layers,
                                 final Direction facing,
                                 final List<Cell> cells) {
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
                    cells.add(new Cell(pos, be.getExteriorMaterial(), facing));
                } else {
                    LOGGER.warn(TAG + "no BlockEntity minted at {} — that cell will not render its layers", pos);
                }
            }
        }
    }

    // ------------------------------------------------------------------ self-check

    private record Cell(BlockPos pos, ATLCCompositeWall.ExteriorMaterial exterior, Direction facing) {
    }

    /**
     * Read every cell back out of the world and assert it is a composite wall carrying the
     * exterior material and facing it was stamped with, with a layer stack behind it. This is
     * the yard's own proof that what the client will render is what the layer stack says.
     */
    private static void verify(final ServerLevel level, final List<Cell> cells) {
        int ok = 0;
        final List<String> problems = new ArrayList<>();
        for (final Cell cell : cells) {
            final BlockState state = level.getBlockState(cell.pos());
            if (!state.is(ATLCCompositeBlocks.COMPOSITE_WALL.get())) {
                problems.add(cell.pos() + " is " + state.getBlock() + ", not a composite wall");
                continue;
            }
            final ATLCCompositeWall.ExteriorMaterial exterior =
                    state.getValue(ATLCCompositeWall.EXTERIOR_MATERIAL);
            final Direction facing = state.getValue(ATLCCompositeWall.FACING);
            if (exterior != cell.exterior()) {
                problems.add(cell.pos() + " exterior=" + exterior + ", expected " + cell.exterior());
                continue;
            }
            if (facing != cell.facing()) {
                problems.add(cell.pos() + " facing=" + facing + ", expected " + cell.facing());
                continue;
            }
            if (!(level.getBlockEntity(cell.pos()) instanceof ATLCCompositeWallBE be) || be.getLayers().isEmpty()) {
                problems.add(cell.pos() + " has no layer stack");
                continue;
            }
            ok++;
        }
        if (problems.isEmpty()) {
            LOGGER.info(TAG + "VERIFY PASS — {}/{} cells render their stamped layer stack "
                    + "(exterior material + facing match, layer stacks present)", ok, cells.size());
        } else {
            LOGGER.error(TAG + "VERIFY FAIL — {} of {} cells wrong; first problems: {}",
                    problems.size(), cells.size(), problems.subList(0, Math.min(8, problems.size())));
        }
    }

    /** Say what is where, so the log (not eyeballing) is the map into the yard. */
    private static void logMap(final BlockPos origin) {
        final int y = baseY;
        LOGGER.info(TAG + "Showcase Yard built at {} (floor Y={}):", origin, y - 1);
        LOGGER.info(TAG + "  run 1  {}  modern insulated, 3 tall — CLADDING faces south (toward you)",
                new BlockPos(origin.getX() + RUN1_X, y, origin.getZ()));
        LOGGER.info(TAG + "  run 2  {}  renaissance brick, 3 tall — you see its PLASTER face; brick is on the far side",
                new BlockPos(origin.getX() + RUN2_X, y, origin.getZ()));
        LOGGER.info(TAG + "  run 3  {}  medieval mud brick, 3 tall — CLADDING faces south",
                new BlockPos(origin.getX() + RUN3_X, y, origin.getZ()));
        LOGGER.info(TAG + "  run 4  {}  CUTAWAY, 1 tall — look down on it: cladding / framing / insulation / framing / interior",
                new BlockPos(origin.getX() + CUTAWAY_X, y, origin.getZ()));
        LOGGER.info(TAG + "  corner {}  L of two 3-tall runs — end faces + turn show the cross-section",
                new BlockPos(origin.getX() + CORNER_X, y, origin.getZ()));
        LOGGER.info(TAG + "  /atlc_wall_yard teleports you in front of the cutaway; "
                + "/atlc_inspect_wall <x> <y> <z> reads any cell's layer stack.");
    }

    // ------------------------------------------------------------------ assemblies

    /**
     * Layer stacks for the showcase assemblies (outside -> inside, DEC-055). These mirror the
     * Stage 2 authored assemblies; batch quality and integrity ride per layer.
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

package com.allthechoices.core.building;

import org.slf4j.Logger;

import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCQualityMath;
import com.allthechoices.core.quality.ATLCWearEngine;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Wear Yard (Phase 3A visual wear, spec §6 — "one well built wall while the other
 * falls apart"): two 5x3 walls near spawn — LEFT an apprentice-built OAK wall (batch
 * 20), RIGHT a master-built STONE wall (batch 90) — pre-aged {@code wearYardAgeDays}
 * in-game days (default 60 = slow crumble: oak visibly weathered at tier 2, stone
 * pristine at tier 0) and aging one day per game day after that.
 *
 * <p>Every block's appearance is driven by the SAME pure model the lab proves:
 * base condition simulated via {@link ATLCWearEngine#simulateCondition}, per-block
 * seeded jitter ({@link ATLCWearEngine#blockJitter}), visual tier via
 * {@link ATLCQualityMath#conditionTier}, and seeded pop-outs at tier 3+ via
 * {@link ATLCWearEngine#shouldBlockBeMissing}. Deterministic seed = reproducible
 * decay; the lab reads these blocks back from the world to assert model == render.
 *
 * <p>Vanilla-only (no MineColonies classes). Yard state is in-memory for 3A: it
 * rebuilds from the configured age on every server start; ledger persistence of
 * real building condition rides a later milestone when rooms bind to engine buildings.
 */
public final class ATLCWearYard {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC WearYard] ";

    /** Ledger-style room ids (binding to real buildings is a later milestone). */
    public static final String ROOM_OAK = "wearyard:oak_apprentice";
    public static final String ROOM_STONE = "wearyard:stone_master";

    /** Fixtures: apprentice oak vs master stone (mirrors the lab's batch fixtures). */
    public static final String OAK_MATERIAL = "atlc:oak_planks";
    public static final String STONE_MATERIAL = "atlc:stone_bricks";
    public static final double OAK_BATCH = 20.0;
    public static final double STONE_BATCH = 90.0;

    /** Layout: walls 5 wide x 3 tall, 2-block gap, on a stone-brick floor. */
    public static final int WALL_WIDTH = 5;
    public static final int WALL_HEIGHT = 3;
    public static final int WALL_BLOCKS = WALL_WIDTH * WALL_HEIGHT;
    public static final int OAK_X_OFFSET = 0;
    public static final int STONE_X_OFFSET = 7;
    /** Per-block condition jitter (±) so walls weather unevenly, not uniformly. */
    public static final double BLOCK_JITTER = 6.0;
    public static final long SEED = 20261227L;
    /** Per-wall seeds (public so the wear lab can recompute expected blockstates independently). */
    public static final long OAK_SEED = SEED + 101L;
    public static final long STONE_SEED = SEED + 202L;

    private static ATLCCatalogs catalogs;
    private static int currentAgeDays = -1;
    private static boolean built;
    private static long lastDay = Long.MIN_VALUE;

    private ATLCWearYard() {
    }

    /** Build (or rebuild) the yard at {@code ageDays} pre-aged. Call once at server start. */
    public static synchronized void ensureBuilt(final ServerLevel level, final int ageDays) {
        if (catalogs == null) {
            catalogs = ATLCCatalogs.loadFromJar();
        }
        currentAgeDays = Math.max(0, ageDays);
        built = true;
        lastDay = level.getDayTime() / 24000L;
        rebuild(level);
    }

    /** Age the yard by {@code days} more in-game days and rebuild (the /atlc_wear_age command + daily hook). */
    public static synchronized void ageAndRebuild(final ServerLevel level, final int days) {
        if (catalogs == null) {
            catalogs = ATLCCatalogs.loadFromJar();
        }
        currentAgeDays = Math.max(0, currentAgeDays + days);
        rebuild(level);
    }

    /** True once per in-game day when the yard should age (daily-cadence hook; never per-tick work). */
    public static synchronized boolean shouldAgeDaily(final ServerLevel level) {
        if (!built) {
            return false;
        }
        final long day = level.getDayTime() / 24000L;
        if (day == lastDay) {
            return false;
        }
        lastDay = day;
        return true;
    }

    public static synchronized boolean isBuilt() {
        return built;
    }

    public static synchronized int currentAge() {
        return currentAgeDays;
    }

    /** Yard origin (walls sit at origin + x offsets); exposed so the lab can read blocks back. */
    public static BlockPos origin(final ServerLevel level) {
        return level.getSharedSpawnPos().offset(2, 0, 2);
    }

    public static synchronized double oakBaseCondition() {
        return condition(OAK_MATERIAL, OAK_BATCH);
    }

    public static synchronized double stoneBaseCondition() {
        return condition(STONE_MATERIAL, STONE_BATCH);
    }

    private static double condition(final String materialId, final double batch) {
        return ATLCWearEngine.simulateCondition(100.0, batch,
                catalogs.material(materialId).durability(), currentAgeDays,
                ATLCWearEngine.EXPOSURE_DEFAULT);
    }

    private static void rebuild(final ServerLevel level) {
        final BlockPos origin = origin(level);
        // Clear the yard box, lay the floor, then build both walls.
        for (int x = -1; x <= 13; x++) {
            for (int y = -1; y <= 4; y++) {
                for (int z = 0; z <= 1; z++) {
                    level.setBlock(origin.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        for (int x = -1; x <= 13; x++) {
            for (int z = 0; z <= 1; z++) {
                level.setBlock(origin.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            }
        }
        final int oakMissing = buildWall(level, origin, OAK_X_OFFSET,
                ATLCWearWall.WearMaterial.OAK, OAK_MATERIAL, OAK_BATCH, OAK_SEED);
        final int stoneMissing = buildWall(level, origin, STONE_X_OFFSET,
                ATLCWearWall.WearMaterial.STONE, STONE_MATERIAL, STONE_BATCH, STONE_SEED);
        LOGGER.info(TAG + "Wear Yard at {} (age {}d) — LEFT apprentice oak condition {} tier {} ({} blocks missing), "
                        + "RIGHT master stone condition {} tier {} ({} blocks missing). Oak rots; stone endures.",
                origin, currentAgeDays,
                String.format("%.1f", oakBaseCondition()),
                ATLCQualityMath.conditionTier(oakBaseCondition()), oakMissing,
                String.format("%.1f", stoneBaseCondition()),
                ATLCQualityMath.conditionTier(stoneBaseCondition()), stoneMissing);
    }

    /** Build one wall; returns how many blocks popped out. Logs placement success (chunk-loaded proof). */
    private static int buildWall(final ServerLevel level, final BlockPos origin, final int xOffset,
            final ATLCWearWall.WearMaterial material, final String materialId,
            final double batch, final long wallSeed) {
        final double base = condition(materialId, batch);
        final ATLCWearWall block = ATLCWearBlocks.WEAR_WALL.get();
        int missing = 0;
        int placed = 0;
        int failed = 0;
        for (int y = 0; y < WALL_HEIGHT; y++) {
            for (int x = 0; x < WALL_WIDTH; x++) {
                final int index = y * WALL_WIDTH + x;
                final double jittered = ATLCQualityMath.clamp100(
                        base + ATLCWearEngine.blockJitter(wallSeed, index, BLOCK_JITTER));
                final int tier = ATLCQualityMath.conditionTier(jittered);
                final BlockState state;
                if (ATLCWearEngine.shouldBlockBeMissing(wallSeed, index, tier)) {
                    state = Blocks.AIR.defaultBlockState();
                    missing++;
                } else {
                    state = ATLCWearWall.stateFor(block, material, jittered);
                    placed++;
                }
                if (!level.setBlock(origin.offset(xOffset + x, y, 0), state, 3)) {
                    failed++;
                }
            }
        }
        if (failed > 0) {
            LOGGER.warn(TAG + "wall {} : {} block(s) failed to place (chunk not loaded?) — yard may be incomplete",
                    material, failed);
        }
        LOGGER.info(TAG + "wall {} : base condition {} -> tier {} at center; placed {} / popped {} (of {})",
                material, String.format("%.1f", base), ATLCQualityMath.conditionTier(base),
                placed, missing, WALL_BLOCKS);
        return missing;
    }
}
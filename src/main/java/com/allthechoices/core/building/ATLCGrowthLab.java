package com.allthechoices.core.building;

import org.slf4j.Logger;

import com.allthechoices.core.ATLCCore;
import com.allthechoices.core.compat.ATLCStructurePackBootstrap;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.placement.BlockPlacementResult;
import com.ldtteam.structurize.placement.StructurePhasePlacementResult;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.CreativeStructureHandler;
import com.ldtteam.structurize.storage.StructurePackMeta;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.BlockInfo;
import com.ldtteam.structurize.blockentities.interfaces.IBlueprintDataProviderBE;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import com.minecolonies.api.colony.savedata.IServerColonySaveData;
import com.minecolonies.core.colony.Colony;
import com.minecolonies.core.colony.workorders.WorkOrderBuilding;
import com.minecolonies.core.util.ChunkDataHelper;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * P0 in-world test of "The Growing Croft" family (bible docs 00 §NEXT-P0 / 05 / 13):
 * place the T1 anchor at a flattened plot, register the building through the engine's
 * own RegisteredStructureManager.addNewBuilding, then drive the T1->T5 ladder through
 * the engine's own WorkOrderBuilding + CreativeStructureHandler + StructurePlacer —
 * the same classes the builder AI uses — verifying after every tier:
 *
 *   1. the engine-derived work order targets the right tier + blueprint path,
 *   2. every non-air world cell in the footprint equals the tier blueprint, cell by cell,
 *   3. zero orphan blocks inside the footprint bbox (previous-tier leftovers),
 *   4. the building level/path synced via the engine's schematic-data mechanism,
 *   5. the world TE carries the tier's pack/path/schematicName.
 *
 * <p>Why the TE is synced manually: the placer skips cells whose world state already
 * equals the blueprint state (GeneralBlockPlacementHandler compares states only — TE
 * data is ignored, verified in 1.0.837 bytecode), so the anchor block is never
 * re-placed on upgrades and its TE NBT is never re-applied by the placer. The lab
 * therefore drives the engine's own sync mechanism (CreativeBuildingStructureHandler.
 * triggerSuccess + AbstractSchematicProvider.upgradeBuildingLevelToSchematicData):
 * readSchematicDataFromNBT(tier TE NBT) -> setDeconstructed() -> level sync -> path sync.
 *
 * <p>Dev-only: gated by Config.GROWTH_LAB, run from ATLCCore.onServerStarted inside
 * the MineColonies+Structurize class-presence guard.
 */
public final class ATLCGrowthLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC GrowthLab]";

    /** Fixed x/z of the test plot; y is resolved from terrain at runtime. */
    private static final int SITE_X = 200;
    private static final int SITE_Z = 200;
    private static final int PAD_RADIUS = 20;
    /** T5 is ~21 blocks tall; clear generously above the resolved ground. */
    private static final int HEADROOM = 40;

    private ATLCGrowthLab() {
    }

    /** Colony name used for the lab plot; also the re-run guard key. */
    private static final String LAB_COLONY_NAME = "ATLC-Growth-Lab";

    public static void run(final ServerLevel level) {
        LOGGER.info(TAG + " starting in-world T1->T{} growth test (dev-only, atlc_core.growthLab)",
                ATLCBuildings.GROWTH_MAX_LEVEL);
        try {
            // Re-run guard: a previous run on this world already minted the lab colony +
            // building. Creating a second one would collide (same position, claimed chunks).
            // Delete the world (or set atlc_core.growthLab=false) to re-run from scratch.
            for (final IColony existing : IServerColonySaveData.getOrComputeSaveData(level).getColonies()) {
                if (LAB_COLONY_NAME.equals(existing.getName())) {
                    LOGGER.info(TAG + " SKIP — lab colony '{}' already exists in this world "
                            + "(id {}); delete runs/server/world or set atlc_core.growthLab=false to re-run",
                            LAB_COLONY_NAME, existing.getID());
                    return;
                }
            }

            // --- 0) Preconditions: pack + all tier blueprints -------------------------
            // Single-player fix: fire Structurize's server-side pack loader if it was never
            // started (integrated servers miss the dedicated-server-only trigger event);
            // otherwise the blocking reads below wait forever and freeze world load.
            ATLCStructurePackBootstrap.ensureServerPackLoading();
            final StructurePackMeta pack = StructurePacks.getStructurePack(ATLCBuildings.GROWTH_SCHEMATIC);
            if (pack == null) {
                fail("structure pack '" + ATLCBuildings.GROWTH_SCHEMATIC + "' not registered — "
                        + "jar pack blueprints/atlc_core/" + ATLCBuildings.GROWTH_SCHEMATIC + "/ missing?");
                return;
            }
            final int tiers = ATLCBuildings.GROWTH_MAX_LEVEL;
            final Blueprint[] blueprints = new Blueprint[tiers];
            for (int t = 1; t <= tiers; t++) {
                final String path = tierPath(t);
                final Blueprint bp = StructurePacks.getBlueprint(ATLCBuildings.GROWTH_SCHEMATIC, path,
                        level.registryAccess());
                if (bp == null) {
                    fail("tier blueprint not found: pack=" + ATLCBuildings.GROWTH_SCHEMATIC + " path=" + path);
                    return;
                }
                bp.setRotationMirror(RotationMirror.NONE, level);
                blueprints[t - 1] = bp;
            }
            LOGGER.info(TAG + " pack '{}' loaded: {} tiers (T1 {}x{}x{}, T5 {}x{}x{})",
                    ATLCBuildings.GROWTH_SCHEMATIC, tiers,
                    blueprints[0].getSizeX(), blueprints[0].getSizeY(), blueprints[0].getSizeZ(),
                    blueprints[tiers - 1].getSizeX(), blueprints[tiers - 1].getSizeY(),
                    blueprints[tiers - 1].getSizeZ());

            // --- 1) Resolve ground + flatten the plot ----------------------------------
            final int groundY = topSolidY(level, SITE_X, SITE_Z);
            if (groundY < level.getMinBuildHeight() + 8 || groundY > level.getMaxBuildHeight() - HEADROOM - 8) {
                fail("unusable ground height at (" + SITE_X + "," + SITE_Z + "): " + groundY);
                return;
            }
            flattenPlot(level, groundY);
            // DEBUG: the plot must be completely clear after flattening — any non-air
            // block here is a flattening/chunk-load bug, not a placement orphan.
            scanPlotClear(level, groundY);
            // Blueprint local (5,2,5) = anchor; local y=0 (foundation) sits on the first
            // air row above ground => world anchor y = groundY + 1 + 2.
            final BlockPos center = new BlockPos(SITE_X, groundY + 3, SITE_Z);
            LOGGER.info(TAG + " ground resolved y={}, plot flattened (r={}), anchor world pos {}",
                    groundY, PAD_RADIUS, center.toShortString());

            // --- 2) Place the anchor block (mints the TE via our BlockEntityType) -------
            final Blueprint t1 = blueprints[0];
            final BlockPos anchorLocal = t1.getPrimaryBlockOffset();
            final BlockState anchorState = t1.getBlockState(anchorLocal);
            if (!level.setBlockAndUpdate(center, anchorState)) {
                fail("could not place anchor block at " + center);
                return;
            }
            final AbstractTileEntityColonyBuilding te =
                    (AbstractTileEntityColonyBuilding) level.getBlockEntity(center);
            if (te == null) {
                fail("anchor placed but no BlockEntity at " + center
                        + " — ATLCBlockEntities.GROWTH_HOUSE_TYPE wiring broken?");
                return;
            }
            te.setRotationMirror(RotationMirror.NONE);
            te.setPackName(ATLCBuildings.GROWTH_SCHEMATIC);
            te.setBlueprintPath(tierPath(1));
            // Apply the T1 blueprint's TE NBT (schematicName/corners) BEFORE addNewBuilding —
            // the engine's first-placement flow does this via triggerSuccess, and
            // addNewBuilding's upgradeBuildingLevelToSchematicData bails out on an empty
            // schematicName (level would stay 0).
            final CompoundTag t1TeData = t1.getTileEntityData(center, anchorLocal);
            if (t1TeData != null && te instanceof IBlueprintDataProviderBE provider) {
                provider.readSchematicDataFromNBT(t1TeData);
                te.setChanged();
            }
            LOGGER.info(TAG + " anchor TE minted: type={} pack={} path={}",
                    te.getType(), te.getPackName(), te.getBlueprintPath());

            // --- 3) Colony + engine-side building registration --------------------------
            final IColony colony = IServerColonySaveData.getOrComputeSaveData(level)
                    .createColony(level, LAB_COLONY_NAME, center);
            colony.setStructurePack(ATLCBuildings.GROWTH_SCHEMATIC);
            ChunkDataHelper.claimColonyChunks(level, true, (Colony) colony, colony.getCenter());
            final IBuilding building = colony.getServerBuildingManager().addNewBuilding(te, level);
            if (building == null) {
                fail("addNewBuilding returned null — TE/BuildingEntry wiring broken?");
                return;
            }
            check("building level == 1 after addNewBuilding", building.getBuildingLevel() == 1);
            check("building blueprint path == T1", tierPath(1).equals(building.getBlueprintPath()));
            check("building structure pack == " + ATLCBuildings.GROWTH_SCHEMATIC,
                    ATLCBuildings.GROWTH_SCHEMATIC.equals(building.getStructurePack()));
            check("building rotation mirror == NONE", building.getRotationMirror() == RotationMirror.NONE);

            // --- 4) The ladder: engine WO creation + creative placer, per tier ----------
            int failures = 0;
            for (int t = 1; t <= tiers; t++) {
                failures += runTier(level, building, te, colony, blueprints, t, anchorLocal, center);
            }

            if (failures == 0) {
                LOGGER.info(TAG + " PASS — T1->T{} ladder verified in-world: {} tiers placed via "
                                + "WorkOrderBuilding+StructurePlacer, world==blueprint every tier, "
                                + "0 orphans, levels 1..{} synced. Final T5 footprint {}x{}x{}.",
                        tiers, tiers, tiers,
                        blueprints[tiers - 1].getSizeX(), blueprints[tiers - 1].getSizeY(),
                        blueprints[tiers - 1].getSizeZ());
            } else {
                LOGGER.error(TAG + " FAIL — {} check(s) failed across the ladder (see above)", failures);
            }
        } catch (final Throwable t) {
            LOGGER.error(TAG + " CRASH — {}", t.toString(), t);
        }
    }

    /** One tier: WO creation (engine path derivation) + placement + sync + verification. */
    private static int runTier(final ServerLevel level, final IBuilding building,
            final AbstractTileEntityColonyBuilding te, final IColony colony,
            final Blueprint[] blueprints, final int t, final BlockPos anchorLocal,
            final BlockPos center) {
        int failures = 0;
        final String expectedPath = tierPath(t);
        final Blueprint bp = blueprints[t - 1];

        // 4a) Engine work-order creation — the exact code the builder AI's WO goes through.
        final WorkOrderType type = t == 1 ? WorkOrderType.BUILD : WorkOrderType.UPGRADE;
        final WorkOrderBuilding wo = WorkOrderBuilding.create(type, building);
        failures += check("T" + t + " WO target level == " + t, wo.getTargetLevel() == t);
        failures += check("T" + t + " WO structure path == " + expectedPath,
                expectedPath.equals(wo.getStructurePath()));
        wo.onAdded(colony, false);

        // 4b) Place the tier with the engine's creative placer (same classes as the builder AI).
        final CreativeStructureHandler handler =
                new CreativeStructureHandler(level, center, bp, RotationMirror.NONE, false);
        final StructurePlacer placer = new StructurePlacer(handler, "default");
        final int steps = placeTier(level, placer, BlockPos.ZERO);
        LOGGER.info(TAG + " T{} placed: {} placer steps, WO target={}", t, steps, wo.getTargetLevel());

        // 4c) TE + building sync via the engine's own mechanism (see class javadoc):
        //     the placer skips the anchor (state equality ignores TE data), so apply the
        //     tier's TE NBT the way CreativeBuildingStructureHandler.triggerSuccess does,
        //     then run the schematic-data level sync + path sync.
        final CompoundTag teData = bp.getTileEntityData(center, anchorLocal);
        if (teData == null) {
            failures += check("T" + t + " tier TE data present", false);
        } else if (te instanceof IBlueprintDataProviderBE provider) {
            provider.readSchematicDataFromNBT(teData);
            te.setChanged();
        }
        building.setDeconstructed();
        building.upgradeBuildingLevelToSchematicData();
        building.setBlueprintPath(te.getBlueprintPath());

        // 4d) Verify.
        failures += check("T" + t + " building level == " + t, building.getBuildingLevel() == t);
        failures += check("T" + t + " building path == " + expectedPath,
                expectedPath.equals(building.getBlueprintPath()));
        failures += check("T" + t + " TE pack == " + ATLCBuildings.GROWTH_SCHEMATIC,
                ATLCBuildings.GROWTH_SCHEMATIC.equals(te.getPackName()));
        failures += check("T" + t + " TE path == " + expectedPath,
                expectedPath.equals(te.getBlueprintPath()));
        if (te instanceof IBlueprintDataProviderBE provider) {
            failures += check("T" + t + " TE schematicName == "
                    + ATLCBuildings.GROWTH_SCHEMATIC + t,
                    (ATLCBuildings.GROWTH_SCHEMATIC + t).equals(provider.getSchematicName()));
        }
        failures += verifyWorld(level, bp, center, anchorLocal, t);
        failures += verifyNoOrphans(level, bp, center, anchorLocal, t);
        return failures;
    }

    /** Drive the placer to completion; returns the number of executeStructureStep calls. */
    private static int placeTier(final ServerLevel level, final StructurePlacer placer,
            final BlockPos startProgress) {
        BlockPos progress = startProgress;
        int steps = 0;
        BlockPlacementResult.Result result;
        do {
            final StructurePhasePlacementResult res = placer.executeStructureStep(level, null, progress,
                    StructurePlacer.Operation.BLOCK_PLACEMENT,
                    () -> placer.getIterator().increment((info, pos, handler) -> false),
                    false);
            result = res.getBlockResult().getResult();
            progress = res.getIteratorPos();
            steps++;
            if (result == BlockPlacementResult.Result.FAIL
                    || result == BlockPlacementResult.Result.BREAK_BLOCK
                    || result == BlockPlacementResult.Result.MISSING_ITEMS) {
                LOGGER.error(TAG + " placer aborted: {} at {}", result, progress.toShortString());
                break;
            }
        } while (result != BlockPlacementResult.Result.FINISHED && steps < 500_000);
        return steps;
    }

    /** Every non-air blueprint cell must equal the world state at its mapped position. */
    private static int verifyWorld(final ServerLevel level, final Blueprint bp,
            final BlockPos center, final BlockPos anchorLocal, final int t) {
        int mismatches = 0;
        int drifts = 0;
        int cells = 0;
        for (int lx = 0; lx < bp.getSizeX(); lx++) {
            for (int ly = 0; ly < bp.getSizeY(); ly++) {
                for (int lz = 0; lz < bp.getSizeZ(); lz++) {
                    final BlockPos localPos = new BlockPos(lx, ly, lz);
                    final BlockState blueprintState = bp.getBlockState(localPos);
                    if (blueprintState.isAir()) {
                        continue;
                    }
                    cells++;
                    final BlockPos worldPos = toWorld(localPos, center, anchorLocal);
                    final BlockState worldState = level.getBlockState(worldPos);
                    if (!worldState.equals(blueprintState)) {
                        if (connectionFlagsOnlyDiffer(worldState, blueprintState)) {
                            // Auto-derived pane/fence/wall connection flags are world truth,
                            // not design data — accept, but surface it. First few in detail,
                            // then a count (panes are IronBarsBlock in this stack and the world
                            // recomputes their connections, so drift is expected, not a bug).
                            drifts++;
                            if (drifts <= 3) {
                                LOGGER.warn(TAG + " T{} pane-connection drift at world {} (local {}): "
                                        + "world={} blueprint={} (accepted)",
                                        t, worldPos.toShortString(), localPos.toShortString(),
                                        worldState, blueprintState);
                            }
                        } else {
                            mismatches++;
                            if (mismatches <= 5) {
                                LOGGER.error(TAG + " T{} MISMATCH at world {} (local {}): world={} blueprint={}",
                                        t, worldPos.toShortString(), localPos.toShortString(),
                                        worldState, blueprintState);
                            }
                        }
                    }
                }
            }
        }
        if (drifts > 3) {
            LOGGER.warn(TAG + " T{} ... {} further pane-connection drift cells (all accepted)", t, drifts - 3);
        }
        return check("T" + t + " world == blueprint (" + cells + " cells, " + mismatches
                + " mismatches, " + drifts + " accepted connection drifts)",
                mismatches == 0);
    }

    /** No non-air world block inside the footprint bbox may be foreign to the blueprint. */
    private static int verifyNoOrphans(final ServerLevel level, final Blueprint bp,
            final BlockPos center, final BlockPos anchorLocal, final int t) {
        int orphans = 0;
        final BlockPos min = toWorld(BlockPos.ZERO, center, anchorLocal);
        final BlockPos max = toWorld(
                new BlockPos(bp.getSizeX() - 1, bp.getSizeY() - 1, bp.getSizeZ() - 1), center, anchorLocal);
        for (int x = min.getX(); x <= max.getX(); x++) {
            for (int y = min.getY(); y <= max.getY(); y++) {
                for (int z = min.getZ(); z <= max.getZ(); z++) {
                    final BlockPos worldPos = new BlockPos(x, y, z);
                    if (level.getBlockState(worldPos).isAir()) {
                        continue;
                    }
                    final BlockPos localPos = toLocal(worldPos, center, anchorLocal);
                    final BlockState blueprintState = bp.getBlockState(localPos);
                    final BlockState worldState = level.getBlockState(worldPos);
                    // An orphan = the world holds a block the blueprint does not have at this
                    // position (blueprint air, or a different block). State-level differences on
                    // the SAME block are not orphans — e.g. glass panes are IronBarsBlock in this
                    // stack and the world recomputes east/west/north/south connections from the
                    // neighbours after placement (baked all-false vs world-computed is expected
                    // drift, already accepted + WARNed by the mismatch scan).
                    final boolean orphan = blueprintState.isAir()
                            || !worldState.is(blueprintState.getBlock());
                    if (orphan) {
                        orphans++;
                        if (orphans <= 5) {
                            LOGGER.error(TAG + " T{} ORPHAN at world {} (local {}): world={} blueprint={}",
                                    t, worldPos.toShortString(), localPos.toShortString(),
                                    worldState, blueprintState.getBlock());
                        }
                    }
                }
            }
        }
        return check("T" + t + " no orphans in footprint bbox", orphans == 0);
    }

    /**
     * True when both states are the same block and differ only in the four auto-derived
     * connection flags (east/west/north/south of panes/fences/walls). Those flags are
     * recomputed by the world from the actual neighbourhood — the baked blueprint value
     * is design-time intent, the world value is physical truth. Real orientation
     * properties (facing, half, hinge, ...) are NOT relaxed.
     */
    private static boolean connectionFlagsOnlyDiffer(final BlockState worldState,
            final BlockState blueprintState) {
        if (!worldState.is(blueprintState.getBlock())) {
            return false;
        }
        for (final net.minecraft.world.level.block.state.properties.Property<?> property :
                worldState.getProperties()) {
            final String name = property.getName();
            if (name.equals("east") || name.equals("west") || name.equals("north")
                    || name.equals("south")) {
                continue;
            }
            if (!worldState.getValue(property).equals(blueprintState.getValue(property))) {
                return false;
            }
        }
        return true;
    }

    /** DEBUG helper: the flattened plot must contain no non-air blocks. */
    private static void scanPlotClear(final ServerLevel level, final int groundY) {
        int nonAir = 0;
        for (int x = SITE_X - PAD_RADIUS; x <= SITE_X + PAD_RADIUS; x++) {
            for (int z = SITE_Z - PAD_RADIUS; z <= SITE_Z + PAD_RADIUS; z++) {
                for (int y = groundY + 1; y <= groundY + HEADROOM; y++) {
                    final BlockPos pos = new BlockPos(x, y, z);
                    final BlockState state = level.getBlockState(pos);
                    if (!state.isAir()) {
                        nonAir++;
                        if (nonAir <= 10) {
                            LOGGER.error(TAG + " plot-not-clear: {} = {}", pos.toShortString(), state.getBlock());
                        }
                    }
                }
            }
        }
        if (nonAir > 0) {
            LOGGER.error(TAG + " FAIL  plot not clear after flattening: {} non-air blocks", nonAir);
        } else {
            LOGGER.info(TAG + " plot clear after flattening (0 non-air blocks in {})",
                    (2 * PAD_RADIUS + 1) * (2 * PAD_RADIUS + 1) * HEADROOM);
        }
    }

    // --- geometry helpers ---------------------------------------------------------

    private static BlockPos toWorld(final BlockPos localPos, final BlockPos center, final BlockPos anchorLocal) {
        return center.subtract(anchorLocal).offset(localPos.getX(), localPos.getY(), localPos.getZ());
    }

    private static BlockPos toLocal(final BlockPos worldPos, final BlockPos center, final BlockPos anchorLocal) {
        return worldPos.subtract(center).offset(anchorLocal.getX(), anchorLocal.getY(), anchorLocal.getZ());
    }

    private static String tierPath(final int level) {
        return "structures/" + ATLCBuildings.GROWTH_SCHEMATIC + level + ".blueprint";
    }

    // --- terrain helpers ----------------------------------------------------------

    /** Topmost non-air, non-fluid block y of a column, or the build floor when empty. */
    private static int topSolidY(final ServerLevel level, final int x, final int z) {
        for (int y = level.getMaxBuildHeight() - 1; y >= level.getMinBuildHeight(); y--) {
            final BlockState state = level.getBlockState(new BlockPos(x, y, z));
            if (!state.isAir() && !state.getFluidState().isEmpty()) {
                continue;
            }
            if (!state.isAir()) {
                return y;
            }
        }
        return level.getMinBuildHeight();
    }

    /** Level every column in the plot to the center column's ground height; clear headroom. */
    private static void flattenPlot(final ServerLevel level, final int groundY) {
        for (int x = SITE_X - PAD_RADIUS; x <= SITE_X + PAD_RADIUS; x++) {
            for (int z = SITE_Z - PAD_RADIUS; z <= SITE_Z + PAD_RADIUS; z++) {
                final int gy = topSolidY(level, x, z);
                if (gy > groundY) {
                    for (int y = groundY + 1; y <= gy; y++) {
                        final BlockPos pos = new BlockPos(x, y, z);
                        if (!level.getBlockState(pos).isAir()) {
                            level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                        }
                    }
                } else if (gy < groundY) {
                    for (int y = gy + 1; y <= groundY; y++) {
                        level.setBlockAndUpdate(new BlockPos(x, y, z),
                                net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
                    }
                }
            }
        }
    }

    // --- reporting ------------------------------------------------------------------

    private static int check(final String what, final boolean ok) {
        if (ok) {
            LOGGER.info(TAG + " PASS  {}", what);
        } else {
            LOGGER.error(TAG + " FAIL  {}", what);
        }
        return ok ? 0 : 1;
    }

    private static void fail(final String what) {
        LOGGER.error(TAG + " FAIL  {}", what);
    }
}

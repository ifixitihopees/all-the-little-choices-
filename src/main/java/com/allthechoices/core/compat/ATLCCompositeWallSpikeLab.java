package com.allthechoices.core.compat;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import com.allthechoices.core.ATLCCore;
import com.allthechoices.core.building.ATLCCompositeBlocks;
import com.allthechoices.core.building.ATLCCompositeWall;
import com.allthechoices.core.building.ATLCCompositeWallBE;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.blueprints.v1.BlueprintUtil;
import com.ldtteam.structurize.placement.BlockPlacementResult;
import com.ldtteam.structurize.placement.StructurePhasePlacementResult;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.CreativeStructureHandler;
import com.ldtteam.structurize.storage.StructurePacks;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

/**
 * Phase 3D Stage 0b composite-wall spike (docs/07_PHASE_SPECS/
 * phase3d_layered_wall_assembly.md Stage 0b, DEC-053 D1 a').
 *
 * <p>Why this exists: Stage 0 proved the DO composite block does not exist and that
 * true multi-block works as a fallback, but DEC-053 locked D1 = (a') ATLC's OWN
 * composite wall block — ONE physical block per wall cell whose layer stack
 * (material / thickness / integrity / batch quality per layer) lives in a
 * {@link ATLCCompositeWallBE} BlockEntity, NOT in blockstate properties. This spike
 * proves that block survives the SAME blueprint -> {@code StructurePlacer} pipeline
 * the builder AI uses AND a full server stop (save) + restart (load) — including the
 * BE layer NBT, which is the payload per-layer degradation depends on.
 *
 * <p>What it proves:
 * <ol>
 *   <li>a 4x4x1 composite-wall blueprint synthesizes in memory, survives the
 *       write -> structure-pack -> read-back round trip losslessly,</li>
 *   <li>places through the blueprint pipeline, world == blueprint cell-for-cell,
 *       zero orphans (the block has NO state properties, so no connection drift is
 *       even possible — the thick-wall lab's drift tolerance is unnecessary here),</li>
 *   <li>every placed cell carries a {@link ATLCCompositeWallBE}: the lab counts how
 *       many were AUTO-MINTED by {@code LevelChunk.setBlockState} (the
 *       {@code EntityBlock.newBlockEntity} path) vs how many needed an explicit
 *       {@code BlockEntityType.create} + {@code Level.setBlockEntity} — the answer to
 *       "does the placer mint BEs?" — then stamps the deterministic layer stack on
 *       all 16 cells via {@code setLayers} (which calls {@code setChanged()} ->
 *       {@code Level.blockEntityChanged} -> {@code LevelChunk.setUnsaved(true)},
 *       bytecode-proven),</li>
 *   <li>on a dedicated server the wall AND the layer NBT SURVIVE save/load: run 1
 *       places + stamps + halts the server (graceful stop => all levels saved via
 *       {@code ChunkSerializer}, which serializes EVERY BE in the chunk map — no
 *       dirty-filter), run 2 (fresh JVM, chunks + BEs read back from disk) verifies
 *       the world still matches AND all 16 BEs carry the exact deterministic layer
 *       stack, compared field-by-field (floats via {@code Float.floatToIntBits}).</li>
 * </ol>
 *
 * <p>The save/load proof is headless-only: it requires the dedicated server
 * ({@code ./gradlew runServer}), because only there does {@code halt(false)} trigger
 * the graceful "Saving worlds" path. On an integrated (dev-client) server the lab
 * still synthesizes + places + stamps + verifies, but skips the marker/halt and logs
 * that the save/load proof is headless-only.
 *
 * <p>Dev-only: gated by {@code Config.COMPOSITE_WALL_SPIKE_LAB}, run from
 * {@code ATLCCore.onServerStartedCompositeWallSpikeLab}. Guard is
 * {@code ModList.get().isLoaded("structurize")} only — pure Structurize + vanilla,
 * no MineColonies classes (DEC-050: class-loaded only inside the guard). NOTE: both
 * this lab and {@link ATLCThickWallSpikeLab} halt the dedicated server at run 1, so
 * only ONE may be enabled at a time (disable the other in the config before running).
 */
public final class ATLCCompositeWallSpikeLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC CompositeWallSpike]";

    // --- wall geometry: one flat 4x4x1 slab ----------------------------------------
    // Thickness is carried by the BE layer stack, NOT by z-slices: every cell is one
    // composite-wall block whose BE holds brick x4 | wool x2 | planks x3.
    private static final int SIZE_X = 4;
    private static final int SIZE_Y = 4;
    private static final int SIZE_Z = 1;

    // Palette indices (structure[y][z][x] stores these; palette list order defines them).
    private static final short IDX_AIR = 0;
    private static final short IDX_COMPOSITE = 1;

    // Every cell is composite => 4 * 4 * 1 = 16 non-air cells.
    private static final int NON_AIR_CELLS = SIZE_X * SIZE_Y * SIZE_Z;

    // --- pack / marker identity ----------------------------------------------------
    private static final String PACK_NAME = "atlc_composite_wall_spike";
    private static final String STRUCTURE_PATH = "structures/composite_wall_spike.blueprint";
    /** Lives in the WORLD dir, so it dies with runs/server/world/ (fresh world => PLACE). */
    private static final String MARKER_NAME = "atlc_composite_wall_spike_run1.marker";

    // --- fixed lab site (distinct from growth 200/200, bridge 500/500, table 700/700,
    //     thick-wall 900/900) --------------------------------------------------------
    private static final int SITE_X = 1000;
    private static final int SITE_Z = 1000;
    private static final int SITE_MAX_RADIUS = 16;
    private static final int HEADROOM = 12;
    /** Flatten margin around the footprint (blocks). */
    private static final int PAD_MARGIN = 2;

    // --- report plumbing (house style, mirrors ATLCThickWallSpikeLab) --------------
    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    private ATLCCompositeWallSpikeLab() {
    }

    public static void run(final ServerLevel level) {
        new ATLCCompositeWallSpikeLab().runInternal(level);
    }

    private void runInternal(final ServerLevel level) {
        final Path marker = markerPath(level);
        if (marker != null && Files.exists(marker)) {
            runReloadMode(level, marker);
        } else {
            runPlaceMode(level);
        }
    }

    // =============================================================================
    // RUN 1 — PLACE mode (fresh world, marker absent)
    // =============================================================================

    private void runPlaceMode(final ServerLevel level) {
        LOGGER.info(TAG + "=== RUN 1 (place): fresh world, synthesizing + placing the composite-wall spike ===");
        try {
            // 1) Synthesize the composite-wall blueprint entirely in memory.
            final List<BlockState> palette = List.of(
                    Blocks.AIR.defaultBlockState(),
                    ATLCCompositeBlocks.COMPOSITE_WALL.get().defaultBlockState());
            final short[][][] structure = new short[SIZE_Y][SIZE_Z][SIZE_X]; // [y][z][x]
            for (int y = 0; y < SIZE_Y; y++) {
                for (int z = 0; z < SIZE_Z; z++) {
                    for (int x = 0; x < SIZE_X; x++) {
                        structure[y][z][x] = synthesizeCell(x, y, z);
                    }
                }
            }
            final Blueprint synthesized = new Blueprint((short) SIZE_X, (short) SIZE_Y, (short) SIZE_Z,
                    (short) palette.size(), palette, structure, new CompoundTag[0],
                    List.of(ATLCCore.MODID), level.registryAccess());
            synthesized.setEntities(new CompoundTag[0]);
            synthesized.setName(PACK_NAME);

            // 2) Write pack.json + the .blueprint into <gamedir>/blueprints/atlc_composite_wall_spike/.
            final Path packRoot = FMLPaths.GAMEDIR.get().resolve("blueprints").resolve(PACK_NAME);
            final Path structuresDir = packRoot.resolve("structures");
            Files.createDirectories(structuresDir);
            Files.writeString(packRoot.resolve("pack.json"), packJson());
            final Path bpFile = structuresDir.resolve("composite_wall_spike.blueprint");
            try (OutputStream os = Files.newOutputStream(bpFile)) {
                BlueprintUtil.writeToStream(os, synthesized);
            }
            LOGGER.info(TAG + " wrote {} ({} bytes)", bpFile.toAbsolutePath(), Files.size(bpFile));
            check("pack file written", Files.exists(bpFile), bpFile.toAbsolutePath().toString());

            // 3) Register through the public discovery API (re-run-safe: a 2nd+ run on the
            //    same gamedir already registered it at server start, so the throw is expected).
            final List<String> modIds = new ArrayList<>();
            ModList.get().getMods().forEach(m -> modIds.add(m.getModId()));
            try {
                StructurePacks.discoverPackAtPath(packRoot, false, modIds, false, "ATLC");
            } catch (Throwable t) {
                LOGGER.warn(TAG + " discoverPackAtPath threw (pack likely already registered): {}", t.toString());
            }

            // 4) Read it back through the pack system and verify the round trip is lossless.
            //    DEC-048: fire the server-side pack loader first or the blocking read can
            //    wait forever on an integrated server.
            ATLCStructurePackBootstrap.ensureServerPackLoading();
            final Blueprint read = readBack(level);
            if (read == null) {
                fail("read-back getBlueprint returned null (pack not registered or file unreadable)");
                reportPlace(false, false);
                return;
            }
            read.setRotationMirror(RotationMirror.NONE, level);
            verifyRoundTrip(read, palette);

            if (failed > 0) {
                LOGGER.error(TAG + " round-trip FAILED — not placing (self-heals on a re-run)");
                reportPlace(false, false);
                return;
            }

            // 5) Resolve a dry site + flatten the pad. Footprint world-space bounds are
            //    center - anchorLocal .. center - anchorLocal + (SIZE - 1) (toWorld's own
            //    mapping), so the site scan/pad must derive from anchorLocal — NOT
            //    SIZE/2 integer division (wrong for odd sizes).
            final BlockPos anchorLocal = read.getPrimaryBlockOffset();
            final BlockPos center = findDrySiteAndFlatten(level, anchorLocal);
            if (center == null) {
                fail("no usable dry site near (" + SITE_X + "," + SITE_Z + ")");
                reportPlace(false, false);
                return;
            }
            final int groundY = center.getY() - 1;
            LOGGER.info(TAG + " site resolved: center {} groundY={} anchorLocal={} (footprint world x[{}..{}] z[{}..{}] y[{}..{}])",
                    center.toShortString(), groundY, anchorLocal.toShortString(),
                    center.getX() - anchorLocal.getX(), center.getX() - anchorLocal.getX() + SIZE_X - 1,
                    center.getZ() - anchorLocal.getZ(), center.getZ() - anchorLocal.getZ() + SIZE_Z - 1,
                    groundY + 1, groundY + SIZE_Y);

            // 6) Place with the engine's creative placer (same classes as the builder AI).
            final CreativeStructureHandler handler =
                    new CreativeStructureHandler(level, center, read, RotationMirror.NONE, false);
            final StructurePlacer placer = new StructurePlacer(handler, "default");
            final int steps = placeWall(level, placer);
            LOGGER.info(TAG + " placed in {} placer steps", steps);

            // 7) Verify: world == blueprint, no orphans.
            verifyWorld(level, read, center, anchorLocal);
            verifyNoOrphans(level, read, center, anchorLocal);

            // 8) BE probe + stamp: count auto-minted vs explicitly minted, then stamp
            //    the deterministic layer stack on every cell.
            stampAndVerifyLayers(level, read, center, anchorLocal);

            final boolean allPass = failed == 0;
            if (allPass) {
                // 9) Marker (world dir) remembering the exact site, then maybe halt.
                writeMarker(level, center.getX(), center.getZ(), groundY);
                final boolean dedicated = level.getServer() != null && level.getServer().isDedicatedServer();
                reportPlace(true, dedicated);
                if (dedicated) {
                    LOGGER.info(TAG + " halting the dedicated server now so run 2 can prove the save/load "
                            + "(graceful stop => 'Saving worlds' => chunks + BE NBT flushed to disk)");
                    level.getServer().halt(false);
                }
            } else {
                reportPlace(false, false);
                LOGGER.error(TAG + " RUN 1 FAIL — no marker written, no halt (self-heals on a re-run)");
            }
        } catch (Throwable t) {
            LOGGER.error(TAG + " RUN 1 CRASHED (dev-env issue, not fatal)", t);
            reportPlace(false, false);
        }
    }

    // =============================================================================
    // RUN 2 — RELOAD mode (same world, marker present): the actual save/load proof
    // =============================================================================

    private void runReloadMode(final ServerLevel level, final Path marker) {
        LOGGER.info(TAG + "=== RUN 2 (save/load): fresh JVM, verifying the wall + BE layer NBT survived save/load ===");
        try {
            // The marker remembers where run 1 built the wall (findDrySite may have moved
            // the site off the fixed (1000,1000) coordinate, so we read it back rather than
            // re-deriving it).
            final String content = Files.readString(marker).trim();
            final String[] parts = content.split(",");
            if (parts.length != 3) {
                fail("marker content unparseable (expected 'cx,cz,groundY'): " + content);
                reportReload(false);
                return;
            }
            final int cx = Integer.parseInt(parts[0]);
            final int cz = Integer.parseInt(parts[1]);
            final int groundY = Integer.parseInt(parts[2]);
            final BlockPos center = new BlockPos(cx, groundY + 1, cz);
            LOGGER.info(TAG + " marker says site center {} groundY={} (marker: {})",
                    center.toShortString(), groundY, content);

            // Load the chunks covering the wall region before reading blocks/BEs back.
            final BlockPos anchorLocal = referenceAnchor(level);
            if (anchorLocal == null) {
                reportReload(false);
                return;
            }
            loadRegion(level, center, anchorLocal);

            // The wall region must still equal the reference, cell for cell. THIS is the
            // block half of the proof: a fresh JVM read these chunks off disk.
            final Blueprint reference = referenceBlueprint(level);
            verifyWorld(level, reference, center, anchorLocal);
            verifyNoOrphans(level, reference, center, anchorLocal);

            // The BE half of the proof: every cell must carry a composite-wall BE whose
            // layer stack survived NBT round-trip EXACTLY (field-by-field compare).
            verifyLayersSurvived(level, center, anchorLocal);

            reportReload(failed == 0);
            // No halt, no re-place — run 2 is read-only verification.
        } catch (Throwable t) {
            LOGGER.error(TAG + " RUN 2 CRASHED", t);
            reportReload(false);
        }
    }

    /** Reference anchor for run 2: the persisted pack's primary block offset (same pack => identical). */
    private BlockPos referenceAnchor(final ServerLevel level) {
        final Blueprint reference = referenceBlueprint(level);
        return reference == null ? null : reference.getPrimaryBlockOffset();
    }

    /** Reference blueprint for run 2: re-read the persisted pack (no placement, just data). */
    private Blueprint referenceBlueprint(final ServerLevel level) {
        ATLCStructurePackBootstrap.ensureServerPackLoading();
        final Blueprint read = readBack(level);
        if (read == null) {
            fail("run 2 could not re-read the persisted pack " + PACK_NAME + "/" + STRUCTURE_PATH);
            return null;
        }
        read.setRotationMirror(RotationMirror.NONE, level);
        return read;
    }

    // =============================================================================
    // synthesis + round-trip verification
    // =============================================================================

    /**
     * Deterministic pure function: which palette index sits at local (x,y,z).
     * Every cell is the composite wall (IDX_COMPOSITE); the thickness is carried by
     * the BE layer stack, not by z-slices.
     */
    private static short synthesizeCell(final int x, final int y, final int z) {
        return IDX_COMPOSITE;
    }

    private static List<BlockState> expectedPalette() {
        return List.of(
                Blocks.AIR.defaultBlockState(),
                ATLCCompositeBlocks.COMPOSITE_WALL.get().defaultBlockState());
    }

    private Blueprint readBack(final ServerLevel level) {
        try {
            return StructurePacks.getBlueprint(PACK_NAME, STRUCTURE_PATH, level.registryAccess());
        } catch (Throwable t) {
            LOGGER.error(TAG + " getBlueprint threw", t);
            return null;
        }
    }

    /** Verify the read-back blueprint equals the synthesis: size, palette, every cell. */
    private void verifyRoundTrip(final Blueprint read, final List<BlockState> palette) {
        check("sizeX == " + SIZE_X, read.getSizeX() == SIZE_X, "got " + read.getSizeX());
        check("sizeY == " + SIZE_Y, read.getSizeY() == SIZE_Y, "got " + read.getSizeY());
        check("sizeZ == " + SIZE_Z, read.getSizeZ() == SIZE_Z, "got " + read.getSizeZ());
        check("paletteSize == " + palette.size(), read.getPalleteSize() == (short) palette.size(),
                "got " + read.getPalleteSize());
        final BlockState[] gotPalette = read.getPalette();
        boolean paletteOk = gotPalette != null && gotPalette.length == palette.size();
        if (paletteOk) {
            for (int i = 0; i < palette.size(); i++) {
                if (!gotPalette[i].is(palette.get(i).getBlock())) {
                    paletteOk = false;
                    break;
                }
            }
        }
        check("palette blocks == [air, atlc composite wall]", paletteOk,
                gotPalette == null ? "null" : (gotPalette.length + " entries"));
        // Full-structure comparison: every cell must equal the synthesis (lossless round trip).
        final short[][][] got = read.getStructure();
        int mismatches = 0;
        for (int y = 0; y < SIZE_Y; y++) {
            for (int z = 0; z < SIZE_Z; z++) {
                for (int x = 0; x < SIZE_X; x++) {
                    if (got[y][z][x] != synthesizeCell(x, y, z)) {
                        mismatches++;
                        if (mismatches <= 5) {
                            LOGGER.error(TAG + " cell (x={},y={},z={}): expected idx {} got {}",
                                    x, y, z, synthesizeCell(x, y, z), got[y][z][x]);
                        }
                    }
                }
            }
        }
        check("structure == synthesis (all " + (SIZE_X * SIZE_Y * SIZE_Z) + " cells)", mismatches == 0,
                mismatches + " mismatches");
    }

    // =============================================================================
    // placement
    // =============================================================================

    /** Drive the creative placer to completion; returns the number of executeStructureStep calls. */
    private static int placeWall(final ServerLevel level, final StructurePlacer placer) {
        // NULL_POS sentinel (-1,-1,-1), NOT BlockPos.ZERO: executeStructureStep
        // unconditionally setProgressPos(progress), and the blueprint iterator seeds
        // itself from NULL_POS on its first call. Starting at ZERO makes it advance
        // (0,0,0)->(1,0,0) so cell (0,0,0) is NEVER visited/placed (bytecode-proven
        // against structurize-1.0.837; Stage 0 run 1's single miss was exactly local (0,0,0)).
        BlockPos progress = new BlockPos(-1, -1, -1);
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

    // =============================================================================
    // world verification
    // =============================================================================

    /** Every non-air blueprint cell must equal the world state at its mapped position. */
    private void verifyWorld(final ServerLevel level, final Blueprint bp,
            final BlockPos center, final BlockPos anchorLocal) {
        if (bp == null) {
            fail("world == blueprint (no reference blueprint)");
            return;
        }
        int mismatches = 0;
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
                    // Since Phase 3D Stage 4 the composite wall DOES carry blockstate
                    // properties: `exterior` and `facing`, both derived from the BE layer
                    // stack / the placement click. A blueprint only holds block identity, so
                    // those two are excluded from the comparison (the layer stack is verified
                    // separately, field by field).
                    if (!ATLCCompositeWall.matchesBlueprintState(worldState, blueprintState)) {
                        mismatches++;
                        if (mismatches <= 5) {
                            LOGGER.error(TAG + " MISMATCH at world {} (local {}): world={} blueprint={}",
                                    worldPos.toShortString(), localPos.toShortString(), worldState, blueprintState);
                        }
                    }
                }
            }
        }
        check("world == blueprint (" + cells + " non-air cells, expected " + NON_AIR_CELLS
                + ", " + mismatches + " mismatches)",
                mismatches == 0 && cells == NON_AIR_CELLS, cells + " cells matched");
    }

    /** No non-air world block inside the footprint bbox may be foreign to the blueprint (fluid-tolerant). */
    private void verifyNoOrphans(final ServerLevel level, final Blueprint bp,
            final BlockPos center, final BlockPos anchorLocal) {
        if (bp == null) {
            fail("no orphans (no reference blueprint)");
            return;
        }
        int orphans = 0;
        final BlockPos min = toWorld(BlockPos.ZERO, center, anchorLocal);
        final BlockPos max = toWorld(new BlockPos(bp.getSizeX() - 1, bp.getSizeY() - 1, bp.getSizeZ() - 1),
                center, anchorLocal);
        for (int x = min.getX(); x <= max.getX(); x++) {
            for (int y = min.getY(); y <= max.getY(); y++) {
                for (int z = min.getZ(); z <= max.getZ(); z++) {
                    final BlockPos worldPos = new BlockPos(x, y, z);
                    final BlockState worldState = level.getBlockState(worldPos);
                    // Fluid-tolerant: air and fluid are both "not a misplaced structure block".
                    if (worldState.isAir() || !worldState.getFluidState().isEmpty()) {
                        continue;
                    }
                    final BlockPos localPos = toLocal(worldPos, center, anchorLocal);
                    final BlockState blueprintState = bp.getBlockState(localPos);
                    final boolean orphan = blueprintState.isAir()
                            || !worldState.is(blueprintState.getBlock());
                    if (orphan) {
                        orphans++;
                        if (orphans <= 5) {
                            LOGGER.error(TAG + " ORPHAN at world {} (local {}): world={} blueprint={}",
                                    worldPos.toShortString(), localPos.toShortString(),
                                    worldState, blueprintState.getBlock());
                        }
                    }
                }
            }
        }
        check("no orphans in footprint bbox (fluid-tolerant)", orphans == 0, orphans + " orphans");
    }

    // =============================================================================
    // BE probe + stamp (run 1) / layer-NBT survival (run 2)
    // =============================================================================

    /** The deterministic layer stack every cell is stamped with (pure static fn, used by BOTH runs). */
    private static List<ATLCCompositeWallBE.Layer> deterministicLayers() {
        return List.of(
                new ATLCCompositeWallBE.Layer("atlc:brick", 4, 1.0f, 0.95f),
                new ATLCCompositeWallBE.Layer("atlc:wool", 2, 0.66f, 0.80f),
                new ATLCCompositeWallBE.Layer("atlc:planks", 3, 0.33f, 0.55f));
    }

    /**
     * Run 1: probe every composite cell's BlockEntity, count how many were AUTO-MINTED
     * by {@code LevelChunk.setBlockState} (the {@code EntityBlock.newBlockEntity} path)
     * vs how many needed an explicit {@code BlockEntityType.create} +
     * {@code Level.setBlockEntity}, then stamp the deterministic layer stack on all
     * cells. {@code setLayers} calls {@code setChanged()} -> {@code blockEntityChanged}
     * -> {@code setUnsaved(true)} (bytecode-proven), so the stamped stack is written on
     * chunk save.
     */
    private void stampAndVerifyLayers(final ServerLevel level, final Blueprint bp,
            final BlockPos center, final BlockPos anchorLocal) {
        final List<ATLCCompositeWallBE.Layer> deterministic = deterministicLayers();
        LOGGER.info(TAG + " deterministic layer stack (per cell): {}", deterministic);
        int autoMinted = 0;
        int explicitMinted = 0;
        int missingBe = 0;
        int stamped = 0;
        for (int lx = 0; lx < SIZE_X; lx++) {
            for (int ly = 0; ly < SIZE_Y; ly++) {
                for (int lz = 0; lz < SIZE_Z; lz++) {
                    final BlockPos worldPos = toWorld(new BlockPos(lx, ly, lz), center, anchorLocal);
                    final BlockState state = level.getBlockState(worldPos);
                    if (!state.is(ATLCCompositeBlocks.COMPOSITE_WALL.get())) {
                        continue; // not a composite cell (should not happen after verifyWorld)
                    }
                    BlockEntity be = level.getBlockEntity(worldPos);
                    if (be == null) {
                        // Explicit mint: create via the registered type + attach to the level.
                        be = ATLCCompositeBlocks.COMPOSITE_WALL_TYPE.get().create(worldPos, state);
                        level.setBlockEntity(be);
                        explicitMinted++;
                    } else {
                        autoMinted++;
                    }
                    if (be instanceof ATLCCompositeWallBE compositeBe) {
                        compositeBe.setLayers(deterministic);
                        stamped++;
                    } else {
                        missingBe++;
                        LOGGER.error(TAG + " BE at {} is not an ATLCCompositeWallBE: {}",
                                worldPos.toShortString(), be.getClass().getName());
                    }
                }
            }
        }
        LOGGER.info(TAG + " BE probe: auto-minted={} explicit-minted={} stamped={}/{} "
                        + "(auto-mint = LevelChunk.setBlockState EntityBlock path fired)",
                autoMinted, explicitMinted, stamped, NON_AIR_CELLS);
        check("all " + NON_AIR_CELLS + " composite cells carry an ATLCCompositeWallBE "
                + "(auto-minted " + autoMinted + ", explicit " + explicitMinted + ")",
                stamped == NON_AIR_CELLS && missingBe == 0, stamped + "/" + NON_AIR_CELLS + " stamped");
    }

    /**
     * Run 2: every composite cell must carry a composite-wall BE whose layer stack
     * survived the NBT round trip EXACTLY — compared field-by-field (material via
     * equals, thickness via ==, both floats via {@code Float.floatToIntBits}), NOT via
     * record equals, so a silent float/field drift cannot pass.
     */
    private void verifyLayersSurvived(final ServerLevel level, final BlockPos center, final BlockPos anchorLocal) {
        final List<ATLCCompositeWallBE.Layer> expected = deterministicLayers();
        int present = 0;
        int wrongType = 0;
        int mismatched = 0;
        for (int lx = 0; lx < SIZE_X; lx++) {
            for (int ly = 0; ly < SIZE_Y; ly++) {
                for (int lz = 0; lz < SIZE_Z; lz++) {
                    final BlockPos worldPos = toWorld(new BlockPos(lx, ly, lz), center, anchorLocal);
                    final BlockEntity be = level.getBlockEntity(worldPos);
                    if (!(be instanceof ATLCCompositeWallBE compositeBe)) {
                        if (be != null) {
                            wrongType++;
                            LOGGER.error(TAG + " BE at {} is not an ATLCCompositeWallBE: {}",
                                    worldPos.toShortString(), be.getClass().getName());
                        }
                        continue;
                    }
                    present++;
                    if (compositeBe.getType() != ATLCCompositeBlocks.COMPOSITE_WALL_TYPE.get()) {
                        wrongType++;
                        LOGGER.error(TAG + " BE at {} has wrong type: {}",
                                worldPos.toShortString(), compositeBe.getType());
                    }
                    if (!layersEqual(compositeBe.getLayers(), expected)) {
                        mismatched++;
                        if (mismatched <= 5) {
                            LOGGER.error(TAG + " LAYER MISMATCH at {}: got {} expected {}",
                                    worldPos.toShortString(), compositeBe.getLayers(), expected);
                        }
                    }
                }
            }
        }
        check(NON_AIR_CELLS + "/" + NON_AIR_CELLS + " cells have a composite-wall BE after reload",
                present == NON_AIR_CELLS && wrongType == 0, present + " present, " + wrongType + " wrong-type");
        check(NON_AIR_CELLS + "/" + NON_AIR_CELLS + " BE layer stacks match the deterministic stack EXACTLY "
                + "(field-by-field)", mismatched == 0, mismatched + " mismatched");
    }

    /** Exact field-by-field layer comparison (floats via floatToIntBits — no record-equals reliance). */
    private static boolean layersEqual(final List<ATLCCompositeWallBE.Layer> got,
            final List<ATLCCompositeWallBE.Layer> want) {
        if (got == null || got.size() != want.size()) {
            return false;
        }
        for (int i = 0; i < want.size(); i++) {
            final ATLCCompositeWallBE.Layer g = got.get(i);
            final ATLCCompositeWallBE.Layer w = want.get(i);
            if (!w.material().equals(g.material())) {
                return false;
            }
            if (w.thickness() != g.thickness()) {
                return false;
            }
            if (Float.floatToIntBits(w.integrity()) != Float.floatToIntBits(g.integrity())) {
                return false;
            }
            if (Float.floatToIntBits(w.batchQuality()) != Float.floatToIntBits(g.batchQuality())) {
                return false;
            }
        }
        return true;
    }

    // =============================================================================
    // terrain helpers
    // =============================================================================

    /**
     * Find a dry site near the fixed (1000,1000) coordinate whose whole wall footprint is
     * above sea level, flatten a rectangular pad there, and return the placement center
     * (cx, groundY+1, cz). Returns null if no dry spot is found within SITE_MAX_RADIUS.
     */
    private BlockPos findDrySiteAndFlatten(final ServerLevel level, final BlockPos anchorLocal) {
        final int sea = level.getSeaLevel();
        int cx = SITE_X;
        int cz = SITE_Z;
        int groundY = -1;
        boolean found = false;
        for (int radius = 0; radius <= SITE_MAX_RADIUS && !found; radius++) {
            for (int dx = -radius; dx <= radius && !found; dx++) {
                for (int dz = -radius; dz <= radius && !found; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                        continue; // ring boundary only
                    }
                    final int tx = SITE_X + dx;
                    final int tz = SITE_Z + dz;
                    if (footprintDry(level, tx, tz, sea, anchorLocal)) {
                        cx = tx;
                        cz = tz;
                        groundY = topSolidY(level, tx, tz);
                        found = true;
                        if (radius > 0) {
                            LOGGER.info(TAG + " fixed site ({},{}) is not dry — using ({},{}) instead ({} blocks away)",
                                    SITE_X, SITE_Z, cx, cz, radius);
                        }
                    }
                }
            }
        }
        if (!found) {
            // Fall back to the fixed site (never fails the lab; may be underwater).
            level.getChunk(SITE_X >> 4, SITE_Z >> 4);
            cx = SITE_X;
            cz = SITE_Z;
            groundY = topSolidY(level, SITE_X, SITE_Z);
            LOGGER.warn(TAG + " no dry spot within {} blocks — falling back to ({},{}) groundY={}",
                    SITE_MAX_RADIUS, SITE_X, SITE_Z, groundY);
        }
        if (groundY < level.getMinBuildHeight() + 8 || groundY > level.getMaxBuildHeight() - HEADROOM - 8) {
            return null;
        }
        flattenPad(level, cx, cz, groundY, anchorLocal);
        return new BlockPos(cx, groundY + 1, cz);
    }

    /** True when the center + all 4 footprint corners are solid ground above sea level. */
    private boolean footprintDry(final ServerLevel level, final int cx, final int cz, final int sea,
            final BlockPos anchorLocal) {
        final int minX = cx - anchorLocal.getX();
        final int maxX = minX + SIZE_X - 1;
        final int minZ = cz - anchorLocal.getZ();
        final int maxZ = minZ + SIZE_Z - 1;
        final int[][] probes = {
                {cx, cz},
                {minX, minZ},
                {maxX, minZ},
                {minX, maxZ},
                {maxX, maxZ}
        };
        for (final int[] p : probes) {
            level.getChunk(p[0] >> 4, p[1] >> 4);
            if (topSolidY(level, p[0], p[1]) < sea) {
                return false;
            }
        }
        return true;
    }

    /** Level every column in the pad (footprint + PAD_MARGIN) to groundY; clear headroom. */
    private void flattenPad(final ServerLevel level, final int cx, final int cz, final int groundY,
            final BlockPos anchorLocal) {
        final int minX = cx - anchorLocal.getX() - PAD_MARGIN;
        final int maxX = cx - anchorLocal.getX() + SIZE_X - 1 + PAD_MARGIN;
        final int minZ = cz - anchorLocal.getZ() - PAD_MARGIN;
        final int maxZ = cz - anchorLocal.getZ() + SIZE_Z - 1 + PAD_MARGIN;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                level.getChunk(x >> 4, z >> 4);
                final int gy = topSolidY(level, x, z);
                if (gy > groundY) {
                    for (int y = groundY + 1; y <= gy; y++) {
                        final BlockPos pos = new BlockPos(x, y, z);
                        if (!level.getBlockState(pos).isAir()) {
                            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                        }
                    }
                } else if (gy < groundY) {
                    for (int y = gy + 1; y <= groundY; y++) {
                        level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.DIRT.defaultBlockState());
                    }
                }
            }
        }
        // The pad must be completely clear above groundY after flattening.
        int nonAir = 0;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = groundY + 1; y <= groundY + HEADROOM; y++) {
                    if (!level.getBlockState(new BlockPos(x, y, z)).isAir()) {
                        nonAir++;
                    }
                }
            }
        }
        if (nonAir > 0) {
            LOGGER.error(TAG + " pad not clear after flattening: {} non-air blocks", nonAir);
        } else {
            LOGGER.info(TAG + " pad clear after flattening ({}x{} columns, headroom {})",
                    maxX - minX + 1, maxZ - minZ + 1, HEADROOM);
        }
    }

    /** Ensure every chunk covering the wall region (footprint + 1) is loaded before reading blocks/BEs. */
    private void loadRegion(final ServerLevel level, final BlockPos center, final BlockPos anchorLocal) {
        final BlockPos min = toWorld(BlockPos.ZERO, center, anchorLocal).offset(-1, -1, -1);
        final BlockPos max = toWorld(new BlockPos(SIZE_X - 1, SIZE_Y - 1, SIZE_Z - 1), center, anchorLocal)
                .offset(1, 1, 1);
        for (int x = min.getX(); x <= max.getX(); x++) {
            for (int z = min.getZ(); z <= max.getZ(); z++) {
                level.getChunk(x >> 4, z >> 4);
            }
        }
    }

    /** Topmost non-air, non-fluid block y of a column, or the build floor when empty. */
    private static int topSolidY(final ServerLevel level, final int x, final int z) {
        for (int y = level.getMaxBuildHeight() - 1; y >= level.getMinBuildHeight(); y--) {
            final BlockState state = level.getBlockState(new BlockPos(x, y, z));
            if (!state.isAir() && !state.getFluidState().isEmpty()) {
                continue; // fluid (water/lava) is not solid ground
            }
            if (!state.isAir()) {
                return y;
            }
        }
        return level.getMinBuildHeight();
    }

    private static BlockPos toWorld(final BlockPos localPos, final BlockPos center, final BlockPos anchorLocal) {
        return center.subtract(anchorLocal).offset(localPos.getX(), localPos.getY(), localPos.getZ());
    }

    private static BlockPos toLocal(final BlockPos worldPos, final BlockPos center, final BlockPos anchorLocal) {
        return worldPos.subtract(center).offset(anchorLocal.getX(), anchorLocal.getY(), anchorLocal.getZ());
    }

    // =============================================================================
    // marker
    // =============================================================================

    private static Path markerPath(final ServerLevel level) {
        if (level.getServer() == null) {
            return null;
        }
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve(MARKER_NAME);
    }

    /** Remember the exact site so run 2 verifies the same location (findDrySite may have moved it). */
    private static void writeMarker(final ServerLevel level, final int cx, final int cz, final int groundY) {
        try {
            Files.writeString(markerPath(level), cx + "," + cz + "," + groundY + "\n");
            LOGGER.info(TAG + " wrote run-1 marker {} = {},{},{}", markerPath(level), cx, cz, groundY);
        } catch (Throwable t) {
            LOGGER.error(TAG + " could not write run-1 marker", t);
        }
    }

    // =============================================================================
    // pack.json + reporting
    // =============================================================================

    private static String packJson() {
        // Schema verified against StructurePackMeta (doc 13); "name" is the registry key.
        return """
                {
                  "name": "atlc_composite_wall_spike",
                  "icon": "atlc_core:text/block/prototype_icon",
                  "authors": ["ATLC Team"],
                  "desc": "Phase 3D Stage 0b composite-wall spike: 4x4x1 ATLC composite wall block with BE layer stack (DEC-053 D1 a').",
                  "mods": ["atlc_core"],
                  "version": 1.0,
                  "pack-format": 1
                }
                """;
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        results.add((ok ? "PASS" : "FAIL") + " | " + name + " | " + detail);
        LOGGER.info(TAG + (ok ? "PASS" : "FAIL") + " | " + name + " | " + detail);
    }

    private void fail(final String name) {
        failed++;
        results.add("FAIL | " + name);
        LOGGER.error(TAG + "FAIL | " + name);
    }

    private void reportPlace(final boolean allPass, final boolean dedicated) {
        LOGGER.info(TAG + "---------------------------------------------");
        for (final String line : results) {
            LOGGER.info(TAG + line);
        }
        final String banner = "COMPOSITE WALL SPIKE RUN 1 (place): " + (allPass ? "PASS" : "FAIL")
                + " " + passed + "/" + (passed + failed)
                + (allPass && dedicated ? " — halting for save proof" : "");
        LOGGER.info(TAG + banner);
        if (!allPass) {
            LOGGER.error(TAG + "RUN 1 did not fully pass — see FAIL lines above");
        } else if (!dedicated) {
            LOGGER.info(TAG + "integrated server: no marker/halt — the save/load proof is headless-only "
                    + "(run ./gradlew runServer on a fresh world, then again on the same world)");
        }
        LOGGER.info(TAG + "=== Phase 3D Stage 0b composite-wall spike run 1 complete ===");
    }

    private void reportReload(final boolean allPass) {
        LOGGER.info(TAG + "---------------------------------------------");
        for (final String line : results) {
            LOGGER.info(TAG + line);
        }
        final String banner = "COMPOSITE WALL SPIKE RUN 2 (save/load): " + (allPass ? "PASS" : "FAIL")
                + " " + passed + "/" + (passed + failed);
        LOGGER.info(TAG + banner);
        if (!allPass) {
            LOGGER.error(TAG + "RUN 2 FAIL — the marker exists but the wall / BE layer NBT did NOT survive "
                    + "save/load (this is the exact failure case Stage 0b tests; report loudly)");
        } else {
            LOGGER.info(TAG + "the 16-cell composite wall AND its BE layer stacks survived a full server "
                    + "stop (save) + restart (load) — DEC-053 D1 a' is physically persistent");
        }
        LOGGER.info(TAG + "=== Phase 3D Stage 0b composite-wall spike run 2 complete ===");
    }
}

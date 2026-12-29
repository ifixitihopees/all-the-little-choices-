package com.allthechoices.core.compat;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import com.allthechoices.core.ATLCCore;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.blueprints.v1.BlueprintUtil;
import com.ldtteam.structurize.placement.BlockPlacementResult;
import com.ldtteam.structurize.placement.StructurePhasePlacementResult;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.CreativeStructureHandler;
import com.ldtteam.structurize.storage.StructurePacks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

/**
 * Phase 3D Stage 0 fallback-validation spike (docs/07_PHASE_SPECS/
 * phase3d_layered_wall_assembly.md Stage 0, DEC-052 D1).
 *
 * <p>Why this exists: DEC-052 locked D1 = "(a) DO composite block", but Stage 0
 * recon proved that block does NOT exist in any Domum Ornamentum release for
 * 1.21.1 (local 1.0.223 jar has zero composite classes/lang entries; the GitHub
 * changelogs 1.0.223 -> 1.0.237 never add one). The spec's pre-armed fallback says:
 * "If the composite fails any of these, stop and revisit D1 with (b) true multi-block
 * armed with the findings." This lab arms option (b) with hard evidence.
 *
 * <p>What it proves (option b = a real multi-block wall built from ordinary vanilla
 * blocks, one block per layer, thickness carried purely as blueprint data):
 * <ol>
 *   <li>a layered blueprint (3-thick insulated wall brick|wool|planks + a 1-thick
 *       medieval wall planks, separated by an air gap) synthesizes in memory,</li>
 *   <li>survives the write -> structure-pack -> read-back round trip losslessly,</li>
 *   <li>places through the SAME blueprint -> {@code StructurePlacer} pipeline the
 *       builder AI uses, world == blueprint cell-for-cell, zero orphans,</li>
 *   <li>the layer order is physically brick(exterior) | wool | planks(interior) |
 *       gap | planks, outside -> inside,</li>
 *   <li>and on a dedicated server the wall SURVIVES save/load: run 1 places + halts
 *       the server (graceful stop => all levels saved), run 2 (fresh JVM, chunks read
 *       back from disk) verifies the wall region still matches the synthesis exactly.</li>
 * </ol>
 *
 * <p>The save/load proof is headless-only: it requires the dedicated server
 * ({@code ./gradlew runServer}), because only there does {@code halt(false)} trigger
 * the graceful "Saving worlds" path. On an integrated (dev-client) server the lab
 * still synthesizes + places + verifies, but skips the marker/halt and logs that the
 * save/load proof is headless-only.
 *
 * <p>Per-layer degradation (the user's D1 hard requirement) is NOT this lab's job —
 * it is carried by the DEC-052 D2 saved-data wall ledger, which is block-agnostic and
 * works identically for whichever D1 option wins. This lab only proves the physical
 * multi-block wall itself is buildable + persistent.
 *
 * <p>Dev-only: gated by {@code Config.THICK_WALL_SPIKE_LAB}, run from
 * {@code ATLCCore.onServerStartedThickWallSpikeLab} registered LAST among the
 * ServerStartedEvent handlers (so every other lab completes before run 1 halts the
 * server). Guard is {@code ModList.get().isLoaded("structurize")} only — this lab is
 * pure Structurize + vanilla, no MineColonies classes.
 */
public final class ATLCThickWallSpikeLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC ThickWallSpike]";

    // --- wall geometry: one blueprint, two walls -----------------------------------
    // 12(x) wide x 5(y) tall x 5(z) deep. Thickness is pure data: which z-slices hold blocks.
    private static final int SIZE_X = 12;
    private static final int SIZE_Y = 5;
    private static final int SIZE_Z = 5;

    // Palette indices (structure[y][z][x] stores these; palette list order defines them).
    private static final short IDX_AIR = 0;
    private static final short IDX_BRICK = 1;
    private static final short IDX_WOOL = 2;
    private static final short IDX_PLANKS = 3;

    // Wall A (3-thick insulated): z=0 BRICK exterior, z=1 WHITE_WOOL insulation,
    // z=2 OAK_PLANKS interior => 3 * (12*5) = 180 non-air cells.
    // z=3 AIR gap. Wall B (1-thick medieval): z=4 OAK_PLANKS => 1 * (12*5) = 60 cells.
    // Total non-air = 240.
    private static final int NON_AIR_CELLS = 240;

    // --- pack / marker identity ----------------------------------------------------
    private static final String PACK_NAME = "atlc_thick_wall_spike";
    private static final String STRUCTURE_PATH = "structures/thick_wall_spike.blueprint";
    /** Lives in the WORLD dir, so it dies with runs/server/world/ (fresh world => PLACE). */
    private static final String MARKER_NAME = "atlc_thick_wall_spike_run1.marker";

    // --- fixed lab site (distinct from growth 200/200, bridge 500/500, table 700/700) ---
    private static final int SITE_X = 900;
    private static final int SITE_Z = 900;
    private static final int SITE_MAX_RADIUS = 16;
    private static final int HEADROOM = 12;
    /** Flatten margin around the footprint (blocks). */
    private static final int PAD_MARGIN = 2;

    // --- report plumbing (house style, mirrors ATLCArchitectsTableLab) --------------
    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    private ATLCThickWallSpikeLab() {
    }

    public static void run(final ServerLevel level) {
        new ATLCThickWallSpikeLab().runInternal(level);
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
        LOGGER.info(TAG + "=== RUN 1 (place): fresh world, synthesizing + placing the thick-wall spike ===");
        try {
            // 1) Synthesize the layered blueprint entirely in memory.
            final List<BlockState> palette = List.of(
                    Blocks.AIR.defaultBlockState(),
                    Blocks.BRICKS.defaultBlockState(),
                    Blocks.WHITE_WOOL.defaultBlockState(),
                    Blocks.OAK_PLANKS.defaultBlockState());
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

            // 2) Write pack.json + the .blueprint into <gamedir>/blueprints/atlc_thick_wall_spike/.
            final Path packRoot = FMLPaths.GAMEDIR.get().resolve("blueprints").resolve(PACK_NAME);
            final Path structuresDir = packRoot.resolve("structures");
            Files.createDirectories(structuresDir);
            Files.writeString(packRoot.resolve("pack.json"), packJson());
            final Path bpFile = structuresDir.resolve("thick_wall_spike.blueprint");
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
            //    SIZE/2 integer division (wrong for odd sizes: SIZE_Z=5 => z-range off by one).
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

            // 7) Verify: world == blueprint, no orphans, layer order.
            verifyWorld(level, read, center, anchorLocal);
            verifyNoOrphans(level, read, center, anchorLocal);
            verifyLayerOrder(level, center, anchorLocal);

            final boolean allPass = failed == 0;
            if (allPass) {
                // 8) Marker (world dir) remembering the exact site, then maybe halt.
                writeMarker(level, center.getX(), center.getZ(), groundY);
                final boolean dedicated = level.getServer() != null && level.getServer().isDedicatedServer();
                reportPlace(true, dedicated);
                if (dedicated) {
                    LOGGER.info(TAG + " halting the dedicated server now so run 2 can prove the save/load "
                            + "(graceful stop => 'Saving worlds' => chunks flushed to disk)");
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
        LOGGER.info(TAG + "=== RUN 2 (save/load): fresh JVM, verifying the walls survived save/load ===");
        try {
            // The marker remembers where run 1 built the walls (findDrySite may have moved
            // the site off the fixed (900,900) coordinate, so we read it back rather than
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
            final BlockPos anchorLocal = new BlockPos(SIZE_X / 2, 0, SIZE_Z / 2); // TE-less => center of footprint
            LOGGER.info(TAG + " marker says site center {} groundY={} (marker: {})",
                    center.toShortString(), groundY, content);

            // Load the chunks covering the wall region before reading blocks back.
            loadRegion(level, center, anchorLocal);

            // The wall region must still equal the synthesis, cell for cell. THIS is the proof:
            // a fresh JVM read these chunks off disk; if the wall survived, every non-air cell
            // matches and there are no orphans.
            final Blueprint reference = referenceBlueprint(level);
            verifyWorld(level, reference, center, anchorLocal);
            verifyNoOrphans(level, reference, center, anchorLocal);
            verifyLayerOrder(level, center, anchorLocal);

            // INFO-level chain check: the pack file itself (in gamedir, not the world) still
            // reads back to the same synthesis. Non-fatal.
            chainCheckPack(level);

            reportReload(failed == 0);
            // No halt, no re-place — run 2 is read-only verification.
        } catch (Throwable t) {
            LOGGER.error(TAG + " RUN 2 CRASHED", t);
            reportReload(false);
        }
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

    /** INFO-level: the pack round trip still reproduces the synthesis (chain sanity, non-fatal). */
    private void chainCheckPack(final ServerLevel level) {
        try {
            final List<BlockState> palette = expectedPalette();
            final Blueprint read = readBack(level);
            if (read == null) {
                LOGGER.info(TAG + " chain check: pack re-read returned null (skipped)");
                return;
            }
            int mismatches = 0;
            final short[][][] got = read.getStructure();
            for (int y = 0; y < SIZE_Y && mismatches < 5; y++) {
                for (int z = 0; z < SIZE_Z && mismatches < 5; z++) {
                    for (int x = 0; x < SIZE_X && mismatches < 5; x++) {
                        if (got[y][z][x] != synthesizeCell(x, y, z)) {
                            mismatches++;
                        }
                    }
                }
            }
            final boolean ok = read.getSizeX() == SIZE_X && read.getSizeY() == SIZE_Y
                    && read.getSizeZ() == SIZE_Z && read.getPalleteSize() == (short) palette.size()
                    && mismatches == 0;
            LOGGER.info(TAG + " chain check (pack re-read == synthesis): {}", ok ? "OK" : "MISMATCH " + mismatches);
        } catch (Throwable t) {
            LOGGER.info(TAG + " chain check threw (non-fatal): {}", t.toString());
        }
    }

    // =============================================================================
    // synthesis + round-trip verification
    // =============================================================================

    /**
     * Deterministic pure function: which palette index sits at local (x,y,z).
     * Thickness is carried purely by which z-slices are solid:
     * z=0 BRICK (Wall A exterior) | z=1 WHITE_WOOL (insulation) | z=2 OAK_PLANKS (interior)
     * | z=3 AIR gap | z=4 OAK_PLANKS (Wall B, 1-thick medieval). Every x,y in 0..11/0..4.
     */
    private static short synthesizeCell(final int x, final int y, final int z) {
        return switch (z) {
            case 0 -> IDX_BRICK;
            case 1 -> IDX_WOOL;
            case 2 -> IDX_PLANKS;
            case 3 -> IDX_AIR;
            case 4 -> IDX_PLANKS;
            default -> IDX_AIR;
        };
    }

    private static List<BlockState> expectedPalette() {
        return List.of(
                Blocks.AIR.defaultBlockState(),
                Blocks.BRICKS.defaultBlockState(),
                Blocks.WHITE_WOOL.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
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
        check("palette blocks == [air, bricks, white wool, oak planks]", paletteOk,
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
        // against structurize-1.0.837; run 1's single miss was exactly local (0,0,0)).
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
                            drifts++;
                            if (drifts <= 3) {
                                LOGGER.warn(TAG + " connection drift at world {} (local {}): world={} blueprint={} (accepted)",
                                        worldPos.toShortString(), localPos.toShortString(), worldState, blueprintState);
                            }
                        } else {
                            mismatches++;
                            if (mismatches <= 5) {
                                LOGGER.error(TAG + " MISMATCH at world {} (local {}): world={} blueprint={}",
                                        worldPos.toShortString(), localPos.toShortString(), worldState, blueprintState);
                            }
                        }
                    }
                }
            }
        }
        check("world == blueprint (" + cells + " non-air cells, expected " + NON_AIR_CELLS
                + ", " + mismatches + " mismatches, " + drifts + " accepted connection drifts)",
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
                    // Fluid-tolerant: the z=3 air gap could legitimately hold water; it is not
                    // an orphan. (Air and fluid are both "not a misplaced structure block".)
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

    /**
     * Explicit layer-order proof: sample columns across the wall, read the world
     * z-stack outside -> inside, and require BRICK | WHITE_WOOL | OAK_PLANKS | AIR |
     * OAK_PLANKS. This is the human-readable "each layer is where it belongs" check
     * that backs the per-layer-degradation requirement (the ledger will key off these
     * same ordered layers).
     */
    private void verifyLayerOrder(final ServerLevel level, final BlockPos center, final BlockPos anchorLocal) {
        final BlockState[] expected = {
                Blocks.BRICKS.defaultBlockState(),      // z=0 exterior
                Blocks.WHITE_WOOL.defaultBlockState(),  // z=1 insulation
                Blocks.OAK_PLANKS.defaultBlockState(),  // z=2 interior
                Blocks.AIR.defaultBlockState(),         // z=3 gap
                Blocks.OAK_PLANKS.defaultBlockState()   // z=4 medieval wall B
        };
        final int[] sampleX = {0, SIZE_X / 2, SIZE_X - 1};
        final int[] sampleY = {0, SIZE_Y / 2, SIZE_Y - 1};
        int bad = 0;
        int checked = 0;
        boolean loggedExample = false;
        for (final int lx : sampleX) {
            for (final int ly : sampleY) {
                final BlockPos base = toWorld(new BlockPos(lx, ly, 0), center, anchorLocal);
                final StringBuilder stack = new StringBuilder();
                boolean ok = true;
                for (int lz = 0; lz < SIZE_Z; lz++) {
                    final BlockPos wp = base.offset(0, 0, lz);
                    final BlockState st = level.getBlockState(wp);
                    stack.append(st.isAir() ? "air" : BuiltInRegistries.BLOCK.getKey(st.getBlock()));
                    stack.append(' ');
                    if (!st.equals(expected[lz])) {
                        ok = false;
                    }
                }
                checked++;
                if (!ok) {
                    bad++;
                    if (bad <= 3) {
                        LOGGER.error(TAG + " layer-order FAIL at local column (x={},y={}): outside->inside = [{}]",
                                lx, ly, stack.toString().trim());
                    }
                } else if (!loggedExample) {
                    LOGGER.info(TAG + " example layer stack at local (x={},y={}) outside->inside = [{}]",
                            lx, ly, stack.toString().trim());
                    loggedExample = true;
                }
            }
        }
        check("layer order brick|wool|planks|gap|planks outside->inside (" + checked + " sampled columns)",
                bad == 0, bad + " bad columns");
    }

    /**
     * True when both states are the same block and differ only in the four auto-derived
     * connection flags (east/west/north/south). Brick/wool/planks are inert cubes with no
     * such flags, so this should never fire here — kept from GrowthLab as harmless
     * insurance against false FAILs (DEC-034: design owns identity, world owns connections).
     */
    private static boolean connectionFlagsOnlyDiffer(final BlockState worldState, final BlockState blueprintState) {
        if (!worldState.is(blueprintState.getBlock())) {
            return false;
        }
        for (final net.minecraft.world.level.block.state.properties.Property<?> property :
                worldState.getProperties()) {
            final String name = property.getName();
            if (name.equals("east") || name.equals("west") || name.equals("north") || name.equals("south")) {
                continue;
            }
            if (!worldState.getValue(property).equals(blueprintState.getValue(property))) {
                return false;
            }
        }
        return true;
    }

    // =============================================================================
    // terrain helpers
    // =============================================================================

    /**
     * Find a dry site near the fixed (900,900) coordinate whose whole wall footprint is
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

    /** Ensure every chunk covering the wall region (footprint + 1) is loaded before reading blocks. */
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
                  "name": "atlc_thick_wall_spike",
                  "icon": "atlc_core:text/block/prototype_icon",
                  "authors": ["ATLC Team"],
                  "desc": "Phase 3D Stage 0 fallback-validation spike: 3-thick insulated + 1-thick medieval wall (DEC-052 D1).",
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
        final String banner = "THICK WALL SPIKE RUN 1 (place): " + (allPass ? "PASS" : "FAIL")
                + " " + passed + "/" + (passed + failed)
                + (allPass && dedicated ? " — halting for save proof" : "");
        LOGGER.info(TAG + banner);
        if (!allPass) {
            LOGGER.error(TAG + "RUN 1 did not fully pass — see FAIL lines above");
        } else if (!dedicated) {
            LOGGER.info(TAG + "integrated server: no marker/halt — the save/load proof is headless-only "
                    + "(run ./gradlew runServer on a fresh world, then again on the same world)");
        }
        LOGGER.info(TAG + "=== Phase 3D Stage 0 thick-wall spike run 1 complete ===");
    }

    private void reportReload(final boolean allPass) {
        LOGGER.info(TAG + "---------------------------------------------");
        for (final String line : results) {
            LOGGER.info(TAG + line);
        }
        final String banner = "THICK WALL SPIKE RUN 2 (save/load): " + (allPass ? "PASS" : "FAIL")
                + " " + passed + "/" + (passed + failed);
        LOGGER.info(TAG + banner);
        if (!allPass) {
            LOGGER.error(TAG + "RUN 2 FAIL — the marker exists but the wall did NOT survive save/load "
                    + "(this is the exact failure case Stage 0 tests; report loudly)");
        } else {
            LOGGER.info(TAG + "the 240-cell layered wall survived a full server stop (save) + restart (load) "
                    + "— option (b) true multi-block is physically persistent");
        }
        LOGGER.info(TAG + "=== Phase 3D Stage 0 thick-wall spike run 2 complete ===");
    }
}
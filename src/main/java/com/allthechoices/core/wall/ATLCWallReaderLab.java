package com.allthechoices.core.wall;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import com.allthechoices.core.building.ATLCCompositeBlocks;
import com.allthechoices.core.building.ATLCCompositeWallBE;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCMaterial;
import com.allthechoices.core.quality.ATLCRoomInstance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Phase 3D Stage 1 wall-reader lab (docs/07_PHASE_SPECS/
 * phase3d_layered_wall_assembly.md Stage 1, DEC-053).
 *
 * <p>Why this exists: Stage 0b proved ATLC's composite wall block + BE layer stack
 * is physically persistent. Stage 1 proves the READER that turns world geometry back
 * into data — the expandable {@link ATLCWallReaderRegistry} — reads that world
 * state EXACTLY: a read wall's layers and R/U must equal the {@code ATLCRoomInstance}
 * data model bit-for-bit (kill criterion: |Δ| < 1e-9, reported per wall).
 *
 * <p>What it proves:
 * <ol>
 *   <li>three composite walls (bricks/insulation/planks, stone/planks, mud) place
 *       directly, each cell carrying a stamped {@link ATLCCompositeWallBE}, and the
 *       registry's PRIMARY reader ({@code composite}) reads them back with the exact
 *       layer stack (material/thickness/order) and exact R/U vs the data model,</li>
 *   <li>the voxel-scan FALLBACK reader ({@code voxel_scan}) reconstructs a loose
 *       7-thick vanilla wall (bricks x2 / white wool x3 / oak planks x2) into the
 *       SAME canonical stack + R/U as composite wall A — proof that deco/legacy
 *       multi-block walls (DEC-053) are readable too, with zero hardcoded blocks
 *       (recognition is the data-driven {@link ATLCBlockMaterialIndex}),</li>
 *   <li>the registry dispatch order is {@code [composite, voxel_scan]} and the
 *       block-material index maps vanilla blocks to catalog ids (bricks, white wool)
 *       and leaves unmappable blocks (stone) unmapped,</li>
 *   <li>data-only extensibility: adding a material to the catalogs at runtime and
 *       rebuilding the index makes its physical block scannable — zero reader code
 *       (the user's explicit "make sure its expandable" requirement),</li>
 *   <li>on a dedicated server the reads survive save/load: run 1 places + verifies
 *       + halts; run 2 (fresh JVM) re-reads all four walls from disk and verifies
 *       layers + R/U are unchanged. Read-only, no halt.</li>
 * </ol>
 *
 * <p>Dev-only: gated by {@code Config.WALL_READER_LAB}, run from
 * {@code ATLCCore.onServerStartedWallReaderLab}. VANILLA-ONLY lab — no
 * MineColonies/Structurize imports anywhere, so no ModList/class-load guard is
 * needed (unlike the spike handlers). NOTE: run 1 halts the dedicated server, so
 * only ONE halting lab may be enabled at a time (disable the thick-wall/composite
 * spikes in runs/server/config/atlc_core-common.toml before running).
 *
 * <p>Layout (base = site center (cx, groundY+1, cz), direct placement — no
 * blueprint pipeline): three composite panels 3 wide (X) x 2 tall x 1 thick at
 * x-offsets 0/6/12, plus a voxel wall 3x2x7 along +Z at x-offset 18. Flattened
 * pad: x[cx-2..cx+22], z[cz-2..cz+8].
 */
public final class ATLCWallReaderLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC WallReader]";

    // --- wall geometry (direct placement, fixed offsets from base) ------------------
    private static final int PANEL_W = 3; // composite panel width (X)
    private static final int PANEL_H = 2; // composite panel height (Y)
    private static final int WALL_A_X = 0;
    private static final int WALL_B_X = 6;
    private static final int WALL_C_X = 12;
    private static final int VOXEL_X = 18;
    private static final int VOXEL_THICK = 7; // along +Z: bricks x2 / wool x3 / planks x2
    /** Wall spans from base: X 0..20, Z 0..6 (the voxel wall is the deepest). */
    private static final int SPAN_MAX_X = 20;
    private static final int SPAN_MAX_Z = 6;

    /** Room fixture for the data-model comparison (any valid type works — only walls matter). */
    private static final String FIXTURE_ROOM = "atlc:bedroom";

    // --- fixed lab site (growth 200, bridge 500, table 700, thick-wall 900, composite 1000) ---
    private static final int SITE_X = 1100;
    private static final int SITE_Z = 1100;
    private static final int SITE_MAX_RADIUS = 16;
    private static final int HEADROOM = 12;
    /** Flatten margin around the wall span (blocks). */
    private static final int PAD_MARGIN = 2;

    /** Lives in the WORLD dir, so it dies with runs/server/world/ (fresh world => PLACE). */
    private static final String MARKER_NAME = "atlc_wall_reader_run1.marker";

    // --- report plumbing (house style, mirrors ATLCCompositeWallSpikeLab) -----------
    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    private ATLCWallReaderLab() {
    }

    public static void run(final ServerLevel level) {
        new ATLCWallReaderLab().runInternal(level);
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
        LOGGER.info(TAG + "=== RUN 1 (place): fresh world, building walls + proving the expandable reader registry ===");
        try {
            final ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            final ATLCWallReaderRegistry registry = ATLCWallReaderRegistry.withDefaults(catalogs);
            LOGGER.info(TAG + " catalogs loaded: {} materials, readerIds={}", catalogs.materials().size(), registry.readerIds());

            final BlockPos base = findDrySiteAndFlatten(level);
            if (base == null) {
                fail("no usable dry site near (" + SITE_X + "," + SITE_Z + ")");
                reportPlace(false, false);
                return;
            }
            final int cx = base.getX();
            final int cz = base.getZ();
            final int groundY = base.getY() - 1;
            LOGGER.info(TAG + " site resolved: base {} groundY={} (pad x[{}..{}] z[{}..{}])",
                    base.toShortString(), groundY, cx - PAD_MARGIN, cx + SPAN_MAX_X + PAD_MARGIN,
                    cz - PAD_MARGIN, cz + SPAN_MAX_Z + PAD_MARGIN);

            // 1) Place the three composite walls (3w x 2h x 1 thick each) + stamp BE stacks.
            placeCompositeWall(level, base, WALL_A_X, beLayers(wallALayers()));
            placeCompositeWall(level, base, WALL_B_X, beLayers(wallBLayers()));
            placeCompositeWall(level, base, WALL_C_X, beLayers(wallCLayers()));
            // 2) Place the voxel wall (3w x 2h x 7 thick along +Z) — loose vanilla blocks.
            placeVoxelWall(level, base);

            // 3) Placement verification: every composite cell carries a stamped BE.
            verifyCompositeWall(level, base, WALL_A_X, "A", beLayers(wallALayers()));
            verifyCompositeWall(level, base, WALL_B_X, "B", beLayers(wallBLayers()));
            verifyCompositeWall(level, base, WALL_C_X, "C", beLayers(wallCLayers()));

            // 4) KILL-1: the registry reads every wall, layers + R/U == data model EXACTLY.
            verifyCompositeRead(level, registry, catalogs, base, WALL_A_X, "A", wallALayers());
            verifyCompositeRead(level, registry, catalogs, base, WALL_B_X, "B", wallBLayers());
            verifyCompositeRead(level, registry, catalogs, base, WALL_C_X, "C", wallCLayers());
            verifyVoxelRead(level, registry, catalogs, base);

            // 5) Dispatch order + data-driven index checks.
            check("readerIds() == [composite, voxel_scan] (dispatch order)",
                    registry.readerIds().equals(List.of(CompositeWallShapeReader.ID, VoxelScanWallShapeReader.ID)),
                    registry.readerIds().toString());
            final ATLCBlockMaterialIndex index = registry.index();
            check("index: minecraft:bricks -> atlc:bricks",
                    "atlc:bricks".equals(index.materialFor(Blocks.BRICKS).orElse(null)),
                    "mapped=" + index.materialFor(Blocks.BRICKS).orElse("<none>") + " indexSize=" + index.size());
            check("index: minecraft:white_wool -> atlc:insulation_board",
                    "atlc:insulation_board".equals(index.materialFor(Blocks.WHITE_WOOL).orElse(null)),
                    "mapped=" + index.materialFor(Blocks.WHITE_WOOL).orElse("<none>"));
            check("index: minecraft:stone -> unmapped",
                    index.materialFor(Blocks.STONE).isEmpty(),
                    "mapped=" + index.materialFor(Blocks.STONE).orElse("<none>"));

            // 6) Data-only extensibility proof — LAST: this mutates the shared catalogs.
            catalogs.addMaterial(new ATLCMaterial("atlc:lab_expandable", "Lab Expandable", 0.5,
                    "minecraft:andesite", "wall", 0));
            final ATLCBlockMaterialIndex freshIndex = ATLCBlockMaterialIndex.fromCatalog(catalogs);
            check("data-only extension: addMaterial(atlc:lab_expandable -> minecraft:andesite) + index rebuild -> andesite maps",
                    "atlc:lab_expandable".equals(freshIndex.materialFor(Blocks.ANDESITE).orElse(null)),
                    "freshIndexSize=" + freshIndex.size() + " andesite->" + freshIndex.materialFor(Blocks.ANDESITE).orElse("<none>"));

            final boolean allPass = failed == 0;
            if (allPass) {
                // 7) Marker (world dir) remembering the exact site, then maybe halt.
                writeMarker(level, cx, cz, groundY);
                final boolean dedicated = level.getServer() != null && level.getServer().isDedicatedServer();
                reportPlace(true, dedicated);
                if (dedicated) {
                    LOGGER.info(TAG + " halting the dedicated server now so run 2 can prove the reads survive "
                            + "save/load (graceful stop => 'Saving worlds' => chunks + BE NBT flushed to disk)");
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
    // RUN 2 — RELOAD mode (same world, marker present): the save/load proof
    // =============================================================================

    private void runReloadMode(final ServerLevel level, final Path marker) {
        LOGGER.info(TAG + "=== RUN 2 (save/load): fresh JVM, verifying the reads survive save/load ===");
        try {
            // The marker remembers where run 1 built the walls (findDrySite may have moved
            // the site off the fixed (1100,1100) coordinate, so we read it back).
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
            final BlockPos base = new BlockPos(cx, groundY + 1, cz);
            LOGGER.info(TAG + " marker says base {} groundY={} (marker: {})", base.toShortString(), groundY, content);

            loadRegion(level, base);

            final ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            final ATLCWallReaderRegistry registry = ATLCWallReaderRegistry.withDefaults(catalogs);

            // Re-read all four walls from disk and verify layers + R/U are unchanged.
            verifyCompositeRead(level, registry, catalogs, base, WALL_A_X, "A", wallALayers());
            verifyCompositeRead(level, registry, catalogs, base, WALL_B_X, "B", wallBLayers());
            verifyCompositeRead(level, registry, catalogs, base, WALL_C_X, "C", wallCLayers());
            verifyVoxelRead(level, registry, catalogs, base);

            reportReload(failed == 0);
            // No halt, no re-place — run 2 is read-only verification.
        } catch (Throwable t) {
            LOGGER.error(TAG + " RUN 2 CRASHED", t);
            reportReload(false);
        }
    }

    // =============================================================================
    // wall specs (canonical OUTSIDE -> INSIDE; real catalog ids only)
    // =============================================================================

    private static List<ATLCRoomInstance.WallLayer> wallALayers() {
        return List.of(
                new ATLCRoomInstance.WallLayer("atlc:bricks", 2),
                new ATLCRoomInstance.WallLayer("atlc:insulation_board", 3),
                new ATLCRoomInstance.WallLayer("atlc:oak_planks", 2));
    }

    private static List<ATLCRoomInstance.WallLayer> wallBLayers() {
        return List.of(
                new ATLCRoomInstance.WallLayer("atlc:stone_bricks", 3),
                new ATLCRoomInstance.WallLayer("atlc:oak_planks", 1));
    }

    private static List<ATLCRoomInstance.WallLayer> wallCLayers() {
        return List.of(new ATLCRoomInstance.WallLayer("atlc:mud_bricks", 2));
    }

    /** BE layers stamped onto every cell of a composite wall (integrity 1.0, batchQuality 1.0). */
    private static List<ATLCCompositeWallBE.Layer> beLayers(final List<ATLCRoomInstance.WallLayer> spec) {
        final List<ATLCCompositeWallBE.Layer> out = new ArrayList<>(spec.size());
        for (final ATLCRoomInstance.WallLayer layer : spec) {
            out.add(new ATLCCompositeWallBE.Layer(layer.materialId(), (int) layer.thickness(), 1.0f, 1.0f));
        }
        return List.copyOf(out);
    }

    /** The data-model truth: R/U via ATLCRoomInstance's own wall-layer math (the equality target). */
    private record DataModel(double resistance, double uValue) {
    }

    private static DataModel dataModel(final ATLCCatalogs catalogs, final List<ATLCRoomInstance.WallLayer> spec) {
        final ATLCRoomInstance room = new ATLCRoomInstance(catalogs.roomType(FIXTURE_ROOM), 50.0, 36);
        for (final ATLCRoomInstance.WallLayer layer : spec) {
            room.withWallLayer(layer.materialId(), layer.thickness());
        }
        return new DataModel(room.thermalResistance(catalogs), room.uValue(catalogs));
    }

    // =============================================================================
    // placement (direct — no blueprint pipeline; Stage 1 is about the READER)
    // =============================================================================

    private void placeCompositeWall(final ServerLevel level, final BlockPos base, final int xOff,
            final List<ATLCCompositeWallBE.Layer> layers) {
        final BlockState state = ATLCCompositeBlocks.COMPOSITE_WALL.get().defaultBlockState();
        for (int dx = 0; dx < PANEL_W; dx++) {
            for (int dy = 0; dy < PANEL_H; dy++) {
                final BlockPos pos = base.offset(xOff + dx, dy, 0);
                level.setBlockAndUpdate(pos, state);
                BlockEntity be = level.getBlockEntity(pos);
                if (be == null) {
                    // Defensive explicit mint (Stage 0b proved setBlockAndUpdate auto-mints
                    // via the EntityBlock path, but the lab does not depend on it).
                    be = ATLCCompositeBlocks.COMPOSITE_WALL_TYPE.get().create(pos, state);
                    level.setBlockEntity(be);
                }
                if (be instanceof ATLCCompositeWallBE compositeBe) {
                    compositeBe.setLayers(layers);
                } else {
                    LOGGER.error(TAG + " BE at {} is not an ATLCCompositeWallBE: {}",
                            pos.toShortString(), be.getClass().getName());
                }
            }
        }
    }

    /** 3w x 2h x 7 thick along +Z: bricks x2 / white wool x3 / oak planks x2 (white wool reverse-maps to insulation_board). */
    private void placeVoxelWall(final ServerLevel level, final BlockPos base) {
        for (int dx = 0; dx < PANEL_W; dx++) {
            for (int dy = 0; dy < PANEL_H; dy++) {
                for (int dz = 0; dz < VOXEL_THICK; dz++) {
                    final BlockState state = dz < 2 ? Blocks.BRICKS.defaultBlockState()
                            : dz < 5 ? Blocks.WHITE_WOOL.defaultBlockState()
                                    : Blocks.OAK_PLANKS.defaultBlockState();
                    level.setBlockAndUpdate(base.offset(VOXEL_X + dx, dy, dz), state);
                }
            }
        }
    }

    // =============================================================================
    // verification
    // =============================================================================

    /** Every composite cell must be the composite block AND carry a BE with the stamped stack (field-by-field). */
    private void verifyCompositeWall(final ServerLevel level, final BlockPos base, final int xOff,
            final String label, final List<ATLCCompositeWallBE.Layer> expected) {
        int ok = 0;
        for (int dx = 0; dx < PANEL_W; dx++) {
            for (int dy = 0; dy < PANEL_H; dy++) {
                final BlockPos pos = base.offset(xOff + dx, dy, 0);
                if (!level.getBlockState(pos).is(ATLCCompositeBlocks.COMPOSITE_WALL.get())) {
                    continue;
                }
                if (level.getBlockEntity(pos) instanceof ATLCCompositeWallBE be && layersEqual(be.getLayers(), expected)) {
                    ok++;
                }
            }
        }
        final int cells = PANEL_W * PANEL_H;
        check("composite wall " + label + ": " + cells + "/" + cells + " cells carry composite block + stamped BE",
                ok == cells, ok + "/" + cells + " verified");
    }

    /** KILL-1 (composite): registry read == source stack EXACTLY + R/U == data model EXACTLY (|Δ| < 1e-9). */
    private void verifyCompositeRead(final ServerLevel level, final ATLCWallReaderRegistry registry,
            final ATLCCatalogs catalogs, final BlockPos base, final int xOff, final String label,
            final List<ATLCRoomInstance.WallLayer> spec) {
        final Optional<ATLCWallRead> readOpt = registry.read(level, base.offset(xOff, 0, 0), Direction.SOUTH);
        if (readOpt.isEmpty()) {
            fail("registry read wall " + label + " — no reader claimed the anchor");
            return;
        }
        final ATLCWallRead read = readOpt.get();
        final DataModel dm = dataModel(catalogs, spec);
        final double deltaR = Math.abs(read.resistance() - dm.resistance());
        final double deltaU = Math.abs(read.uValue() - dm.uValue());
        final boolean ok = CompositeWallShapeReader.ID.equals(read.shape())
                && layersMatch(read.layers(), spec)
                && read.integrity().size() == spec.size()
                && deltaR < 1e-9 && deltaU < 1e-9;
        check("registry reads wall " + label + " — shape==composite, layers==source EXACTLY (material/thickness/order), "
                + "R/U==ATLCRoomInstance data model EXACTLY (|Δ|<1e-9)", ok,
                "read=" + read.describe() + " dataR=" + dm.resistance() + " dataU=" + dm.uValue()
                        + " ΔR=" + formatDelta(deltaR) + " ΔU=" + formatDelta(deltaU));
    }

    /** KILL-1 (voxel): fallback reader reconstructs wall A's canonical stack + R/U from loose vanilla blocks. */
    private void verifyVoxelRead(final ServerLevel level, final ATLCWallReaderRegistry registry,
            final ATLCCatalogs catalogs, final BlockPos base) {
        final Optional<ATLCWallRead> readOpt = registry.read(level, base.offset(VOXEL_X, 0, 0), Direction.SOUTH);
        if (readOpt.isEmpty()) {
            fail("registry read voxel wall — no reader claimed the anchor");
            return;
        }
        final ATLCWallRead read = readOpt.get();
        final List<ATLCRoomInstance.WallLayer> specA = wallALayers();
        final DataModel dmA = dataModel(catalogs, specA);
        final double deltaR = Math.abs(read.resistance() - dmA.resistance());
        final double deltaU = Math.abs(read.uValue() - dmA.uValue());
        final boolean ok = VoxelScanWallShapeReader.ID.equals(read.shape())
                && layersMatch(read.layers(), specA)
                && read.integrity().isEmpty()
                && deltaR < 1e-9 && deltaU < 1e-9;
        // The scanned stack IS the placement proof: if the loose blocks were wrong, the
        // scanned layers would differ — detail logs what was actually seen.
        check("registry reads voxel wall — shape==voxel_scan, reconstructs wall A stack + R/U "
                + "(bricks x2 | insulation_board x3 | oak_planks x2)", ok,
                "scanned=" + read.describe() + " ΔR=" + formatDelta(deltaR) + " ΔU=" + formatDelta(deltaU));
    }

    /** Exact layer comparison: material id + thickness + order (batchQuality ignored — the BE stamps
     *  batch data the data-model fixture does not, and it does not affect R/U). */
    private static boolean layersMatch(final List<ATLCRoomInstance.WallLayer> got,
            final List<ATLCRoomInstance.WallLayer> want) {
        if (got.size() != want.size()) {
            return false;
        }
        for (int i = 0; i < want.size(); i++) {
            if (!got.get(i).materialId().equals(want.get(i).materialId())) {
                return false;
            }
            if (got.get(i).thickness() != want.get(i).thickness()) {
                return false;
            }
        }
        return true;
    }

    /** Exact field-by-field BE layer comparison (floats via floatToIntBits — house style). */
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

    private static String formatDelta(final double delta) {
        return String.format("%.3e", delta);
    }

    // =============================================================================
    // terrain helpers (duplicated from the spike labs on purpose — house style:
    // self-contained labs, no shared refactor of working code)
    // =============================================================================

    /**
     * Find a dry site near the fixed (1100,1100) coordinate whose whole pad is above
     * sea level, flatten it, and return the wall base (cx, groundY+1, cz). Null if no
     * dry spot is found within SITE_MAX_RADIUS or the ground is out of build range.
     */
    private BlockPos findDrySiteAndFlatten(final ServerLevel level) {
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
                    if (padDry(level, tx, tz, sea)) {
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
        flattenPad(level, cx, cz, groundY);
        return new BlockPos(cx, groundY + 1, cz);
    }

    /** True when the pad's center + 4 corners are solid ground above sea level. */
    private boolean padDry(final ServerLevel level, final int cx, final int cz, final int sea) {
        final int minX = cx - PAD_MARGIN;
        final int maxX = cx + SPAN_MAX_X + PAD_MARGIN;
        final int minZ = cz - PAD_MARGIN;
        final int maxZ = cz + SPAN_MAX_Z + PAD_MARGIN;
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

    /** Level every column in the pad (span + PAD_MARGIN) to groundY; clear headroom. */
    private void flattenPad(final ServerLevel level, final int cx, final int cz, final int groundY) {
        final int minX = cx - PAD_MARGIN;
        final int maxX = cx + SPAN_MAX_X + PAD_MARGIN;
        final int minZ = cz - PAD_MARGIN;
        final int maxZ = cz + SPAN_MAX_Z + PAD_MARGIN;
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

    /** Ensure every chunk covering the wall region (span + margin + 1) is loaded before reading. */
    private void loadRegion(final ServerLevel level, final BlockPos base) {
        final int minX = base.getX() - PAD_MARGIN - 1;
        final int maxX = base.getX() + SPAN_MAX_X + PAD_MARGIN + 1;
        final int minZ = base.getZ() - PAD_MARGIN - 1;
        final int maxZ = base.getZ() + SPAN_MAX_Z + PAD_MARGIN + 1;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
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
    // reporting
    // =============================================================================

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
        final String banner = "WALL READER RUN 1 (place): " + (allPass ? "PASS" : "FAIL")
                + " " + passed + "/" + (passed + failed)
                + (allPass && dedicated ? " — halting for save proof" : "");
        LOGGER.info(TAG + banner);
        if (!allPass) {
            LOGGER.error(TAG + "RUN 1 did not fully pass — see FAIL lines above");
        } else if (!dedicated) {
            LOGGER.info(TAG + "integrated server: no marker/halt — the save/load proof is headless-only "
                    + "(run ./gradlew runServer on a fresh world, then again on the same world)");
        }
        LOGGER.info(TAG + "=== Phase 3D Stage 1 wall-reader run 1 complete ===");
    }

    private void reportReload(final boolean allPass) {
        LOGGER.info(TAG + "---------------------------------------------");
        for (final String line : results) {
            LOGGER.info(TAG + line);
        }
        final String banner = "WALL READER RUN 2 (save/load): " + (allPass ? "PASS" : "FAIL")
                + " " + passed + "/" + (passed + failed);
        LOGGER.info(TAG + banner);
        if (!allPass) {
            LOGGER.error(TAG + "RUN 2 FAIL — the marker exists but the walls did NOT survive save/load "
                    + "(this is the exact failure case the reader framework must never hit; report loudly)");
        } else {
            LOGGER.info(TAG + "all four walls (3 composite + 1 voxel) read back EXACTLY after a full server "
                    + "stop (save) + restart (load) — the Stage 1 reader framework is proven end-to-end");
        }
        LOGGER.info(TAG + "=== Phase 3D Stage 1 wall-reader run 2 complete ===");
    }
}
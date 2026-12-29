package com.allthechoices.core.wall;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.allthechoices.core.building.ATLCCompositeBlocks;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCMaterial;
import com.allthechoices.core.quality.ATLCQualityMath;
import com.allthechoices.core.quality.ATLCRoomInstance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The FALLBACK wall reader (Phase 3D Stage 1): scans raw geometry — a run of
 * catalogue-mappable vanilla blocks walking {@code inward} from the anchor — and
 * groups consecutive same-material runs into layers. This is what makes DECORATIVE
 * and LEGACY multi-block walls readable (DEC-053: pure multi-block stays available
 * for large-build deco; the wall reader must see those too, not just ATLC's own
 * composite block).
 *
 * <p>Material recognition is fully data-driven via {@link ATLCBlockMaterialIndex}
 * (built from materials.json's physical_block column): a new catalog material is
 * scannable the moment it ships, zero reader code.
 *
 * <p>No integrity concept — a wall of loose blocks has no per-stratum health — so
 * the read carries an EMPTY integrity list and {@code null} batch quality (the
 * 2-arg {@link ATLCRoomInstance.WallLayer} convenience ctor): additive hooks for
 * Stage 3/4 degradation, exactly like {@link ATLCWallRead}'s contract.
 *
 * <p>Defensive scan cap ({@link #MAX_SCAN_DEPTH}): a dedicated server must never
 * hang on a pathological walk (a mis-anchored scan through a solid mountain), so
 * the walk hard-stops at 64 blocks — far beyond any sane wall thickness.
 */
public final class VoxelScanWallShapeReader implements ATLCWallShapeReader {

    public static final String ID = "voxel_scan";

    /** Hard cap on walk depth — infinite-loop hazard insurance for a dedicated server. */
    private static final int MAX_SCAN_DEPTH = 64;

    private final ATLCCatalogs catalogs;
    private final ATLCBlockMaterialIndex index;

    public VoxelScanWallShapeReader(final ATLCCatalogs catalogs, final ATLCBlockMaterialIndex index) {
        this.catalogs = catalogs;
        this.index = index;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean supports(final ServerLevel level, final BlockPos anchor) {
        final BlockState state = level.getBlockState(anchor);
        if (state.isAir()) {
            return false;
        }
        // Composite walls are the primary reader's territory — never scan them as voxels.
        if (state.is(ATLCCompositeBlocks.COMPOSITE_WALL.get())) {
            return false;
        }
        return index.materialFor(state.getBlock()).isPresent();
    }

    @Override
    public Optional<ATLCWallRead> read(final ServerLevel level, final BlockPos anchor, final Direction inward) {
        // Pass 1: walk the thickness, collecting (materialId, runLength) pairs.
        final List<String> runMaterials = new ArrayList<>();
        final List<Integer> runLengths = new ArrayList<>();
        String currentMaterial = null;
        int runLength = 0;
        BlockPos pos = anchor;
        for (int depth = 0; depth < MAX_SCAN_DEPTH; depth++) {
            final BlockState state = level.getBlockState(pos);
            if (state.isAir() || !state.getFluidState().isEmpty()) {
                break; // air or fluid ends the wall
            }
            final Optional<String> material = index.materialFor(state.getBlock());
            if (material.isEmpty()) {
                break; // unmappable block (decor, stone, ...) ends the scan
            }
            if (material.get().equals(currentMaterial)) {
                runLength++;
            } else {
                if (currentMaterial != null) {
                    runMaterials.add(currentMaterial);
                    runLengths.add(runLength);
                }
                currentMaterial = material.get();
                runLength = 1;
            }
            pos = pos.offset(inward.getStepX(), inward.getStepY(), inward.getStepZ());
        }
        if (currentMaterial != null) {
            runMaterials.add(currentMaterial);
            runLengths.add(runLength);
        }
        if (runMaterials.isEmpty()) {
            return Optional.empty(); // anchor mappable but nothing scannable — not a wall
        }

        // Pass 2: build the canonical WallLayer stack + the thickness/k matrix, same
        // R/U math as the composite reader (bit-exact with ATLCRoomInstance).
        final List<ATLCRoomInstance.WallLayer> layers = new ArrayList<>(runMaterials.size());
        final double[][] thicknessAndK = new double[runMaterials.size()][2];
        double totalThickness = 0.0;
        for (int i = 0; i < runMaterials.size(); i++) {
            final String materialId = runMaterials.get(i);
            final double thickness = runLengths.get(i);
            final ATLCMaterial material = catalogs.material(materialId);
            layers.add(new ATLCRoomInstance.WallLayer(materialId, thickness)); // batchQuality null: no batch data in a voxel scan
            thicknessAndK[i][0] = thickness;
            thicknessAndK[i][1] = material.conductivityK();
            totalThickness += thickness;
        }

        final double resistance = ATLCQualityMath.wallResistance(thicknessAndK);
        return Optional.of(new ATLCWallRead(ID, layers, List.of(), totalThickness,
                resistance, ATLCQualityMath.uValue(resistance)));
    }
}

package com.allthechoices.core.wall;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.allthechoices.core.building.ATLCCompositeBlocks;
import com.allthechoices.core.building.ATLCCompositeWallBE;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCMaterial;
import com.allthechoices.core.quality.ATLCQualityMath;
import com.allthechoices.core.quality.ATLCRoomInstance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * The PRIMARY wall reader (Phase 3D Stage 1): reads ATLC's own composite wall block
 * (DEC-053 D1 a') straight out of its {@link ATLCCompositeWallBE} layer stack — no
 * geometry probing at all, because the BE already carries the FULL stack per cell
 * (the Stage 0b proof). The anchor's BE is authoritative; neighbouring cells are
 * never consulted, so {@code inward} is ignored by contract.
 *
 * <p>The R/U math is {@link ATLCQualityMath#wallResistance(double[][])} +
 * {@code uValue} — the SAME op order {@code ATLCRoomInstance.thermalResistance}
 * uses (surface films first, then thickness/k per layer, in order), so a read wall
 * and a designed wall agree bit-exactly. That equality is the Stage 1 kill criterion.
 *
 * <p>Per-layer integrity rides through from the BE (the per-layer degradation hook,
 * DEC-053 D1 hard requirement): one float per layer, parallel to the layers.
 *
 * <p>An unstamped composite cell (BE present but zero layers) is NOT a readable wall
 * yet — it is a block in the making — so this reader returns an empty Optional
 * rather than pretending a surface-films-only "wall" is real.
 */
public final class CompositeWallShapeReader implements ATLCWallShapeReader {

    public static final String ID = "composite";

    private final ATLCCatalogs catalogs;

    public CompositeWallShapeReader(final ATLCCatalogs catalogs) {
        this.catalogs = catalogs;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean supports(final ServerLevel level, final BlockPos anchor) {
        if (!level.getBlockState(anchor).is(ATLCCompositeBlocks.COMPOSITE_WALL.get())) {
            return false;
        }
        return level.getBlockEntity(anchor) instanceof ATLCCompositeWallBE;
    }

    @Override
    public Optional<ATLCWallRead> read(final ServerLevel level, final BlockPos anchor, final Direction inward) {
        final BlockEntity be = level.getBlockEntity(anchor);
        if (!(be instanceof ATLCCompositeWallBE composite)) {
            return Optional.empty();
        }
        final List<ATLCCompositeWallBE.Layer> source = composite.getLayers();
        if (source.isEmpty()) {
            return Optional.empty(); // unstamped cell — not a readable wall yet
        }

        final List<ATLCRoomInstance.WallLayer> layers = new ArrayList<>(source.size());
        final List<Float> integrity = new ArrayList<>(source.size());
        final double[][] thicknessAndK = new double[source.size()][2];
        double totalThickness = 0.0;
        for (int i = 0; i < source.size(); i++) {
            final ATLCCompositeWallBE.Layer layer = source.get(i);
            final ATLCMaterial material = catalogs.material(layer.material());
            layers.add(new ATLCRoomInstance.WallLayer(layer.material(), layer.thickness(), (double) layer.batchQuality()));
            integrity.add(layer.integrity());
            thicknessAndK[i][0] = layer.thickness();
            thicknessAndK[i][1] = material.conductivityK();
            totalThickness += layer.thickness();
        }

        final double resistance = ATLCQualityMath.wallResistance(thicknessAndK);
        return Optional.of(new ATLCWallRead(ID, layers, integrity, totalThickness,
                resistance, ATLCQualityMath.uValue(resistance)));
    }
}

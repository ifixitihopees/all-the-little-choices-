package com.allthechoices.core.wall;

import java.util.ArrayList;
import java.util.List;

import com.allthechoices.core.quality.ATLCRoomInstance;

/**
 * The result of reading one wall out of the world (Phase 3D Stage 1): a shape tag
 * naming WHICH reader produced it, the canonical layer stack OUTSIDE -> INSIDE, and
 * the thermal math every downstream system needs (total thickness, R, U).
 *
 * <p>This is the single data contract between "whatever is standing in the world"
 * and "the quality/wear/degradation systems" — the same {@link ATLCRoomInstance.WallLayer}
 * shape the data model uses, so a read wall and a designed wall are interchangeable
 * inputs to {@code ATLCQualityMath}. That equality is the Stage 1 kill criterion.
 *
 * <p>{@code integrity} is the additive hook for per-layer degradation (DEC-053 D1,
 * Stage 3/4): one float per layer, parallel to {@code layers}, 0-1. Readers that have
 * NO integrity concept (e.g. the voxel scan — a wall of loose blocks has no per-stratum
 * health) return an EMPTY list; callers treat empty as "no degradation data yet".
 * List lengths must match {@code layers} when non-empty.
 *
 * <p>Pure data: no Minecraft imports, so the contract is testable and reusable by the
 * Python design tools and future addons (doc 16 extensibility rules).
 */
public record ATLCWallRead(
        String shape,
        List<ATLCRoomInstance.WallLayer> layers,
        List<Float> integrity,
        double totalThickness,
        double resistance,
        double uValue) {

    public ATLCWallRead {
        layers = List.copyOf(layers);
        integrity = List.copyOf(integrity);
    }

    /** The material ids in canonical outside -> inside order (one per layer). */
    public List<String> materialIds() {
        final List<String> ids = new ArrayList<>(layers.size());
        for (final ATLCRoomInstance.WallLayer layer : layers) {
            ids.add(layer.materialId());
        }
        return List.copyOf(ids);
    }

    /** Human-readable one-liner for logs/reports: shape[material xthickness | ...] R=... U=... */
    public String describe() {
        final StringBuilder sb = new StringBuilder(shape).append('[');
        for (int i = 0; i < layers.size(); i++) {
            if (i > 0) {
                sb.append(" | ");
            }
            final ATLCRoomInstance.WallLayer layer = layers.get(i);
            sb.append(layer.materialId()).append(" x").append(formatThickness(layer.thickness()));
        }
        sb.append("] R=").append(resistance).append(" U=").append(uValue);
        return sb.toString();
    }

    private static String formatThickness(final double thickness) {
        return thickness == Math.rint(thickness)
                ? String.valueOf((long) thickness)
                : String.valueOf(thickness);
    }
}

package com.allthechoices.core.quality;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * DEC-055: one wall SEGMENT as a player-chosen layer spec — frame(structure) ->
 * insulation fill -> cladding — built from ANY catalog block, produced at the
 * Architect's Table (or hand-assembled later) and consumed at placement.
 *
 * <p>A segment is pure data: no Minecraft imports, immutable once built, and every
 * formula delegates to the EXISTING engines ({@link ATLCQualityMath} for R/U/thermal,
 * {@link ATLCWearEngine}'s constants for wear) — nothing is reimplemented here, so
 * tuning stays in one place (extensibility rule 3). Layers are ordered OUTSIDE ->
 * INSIDE; the order matters for wear roles (exterior weathers fast, interior slowest)
 * but not for the series thermal math.
 *
 * <p>Layers reuse {@link ATLCRoomInstance.WallLayer} (the ONE canonical layer type,
 * role-capable since DEC-055) rather than a competing record — a segment and a room's
 * wall stack speak the same language. Per-layer {@code batchQuality} (null = catalog
 * default) carries HOW the segment was made; {@code role} carries what each layer
 * DOES (structure / insulation / exterior_finish / interior_finish, DEC-054).
 *
 * <p>Structural-axis scoring (span/pillars/buttresses, DEC-054 axis 2) is NOT here —
 * parked; a segment covers thermal + durability/wear + workmanship-readiness only.
 * Roles are REPRESENTED (data), not scored, this increment.
 */
public final class ATLCWallSegment {

    private final List<ATLCRoomInstance.WallLayer> layers;

    private ATLCWallSegment(List<ATLCRoomInstance.WallLayer> layers) {
        this.layers = List.copyOf(layers);
    }

    /** Layer stack outside -> inside (unmodifiable). */
    public List<ATLCRoomInstance.WallLayer> layers() {
        return layers;
    }

    /** Total physical thickness in blocks (1 block = 1 thickness unit). */
    public double totalThickness() {
        double t = 0;
        for (ATLCRoomInstance.WallLayer layer : layers) {
            t += layer.thickness();
        }
        return t;
    }

    // ---- thermal (delegates to ATLCQualityMath — never reimplemented) ----

    /** Catalogs the cached R was computed against (segments are immutable; catalogs rarely change). */
    private ATLCCatalogs cachedCatalogs;
    private Double cachedResistance;
    private Double cachedUValue;

    /** Total thermal resistance: surface films + each layer (thickness/k) in series. */
    public double thermalResistance(ATLCCatalogs catalogs) {
        if (cachedResistance == null || cachedCatalogs != catalogs) {
            double[][] thicknessAndK = new double[layers.size()][2];
            for (int i = 0; i < layers.size(); i++) {
                ATLCRoomInstance.WallLayer layer = layers.get(i);
                ATLCMaterial material = catalogs.material(layer.materialId());
                thicknessAndK[i][0] = layer.thickness();
                thicknessAndK[i][1] = material.conductivityK();
            }
            cachedResistance = ATLCQualityMath.wallResistance(thicknessAndK);
            cachedCatalogs = catalogs;
            cachedUValue = null;
        }
        return cachedResistance;
    }

    /** U-value = 1/R (game-tuned W/m²K). */
    public double uValue(ATLCCatalogs catalogs) {
        if (cachedUValue == null) {
            cachedUValue = ATLCQualityMath.uValue(thermalResistance(catalogs));
        }
        return cachedUValue;
    }

    /** Thermal score 0-100 from the U-value (100 at/below ideal band, 0 at freezing). */
    public double thermalScore(ATLCCatalogs catalogs) {
        return ATLCQualityMath.thermalScore(uValue(catalogs));
    }

    // ---- workmanship (batch quality — how this segment was made) ----

    /**
     * Average batch quality across the layers that carry one; {@code null} when no
     * layer has batch data (catalog default — backward compatible, same rule as
     * {@link ATLCRoomInstance#avgBatchQuality()}).
     */
    public Double avgBatchQuality() {
        double sum = 0;
        int count = 0;
        for (ATLCRoomInstance.WallLayer layer : layers) {
            if (layer.batchQuality() != null) {
                sum += layer.batchQuality();
                count++;
            }
        }
        return count == 0 ? null : sum / count;
    }

    // ---- durability / wear (delegates to the ATLCQualityMath wear constants) ----

    /** Thickness-weighted average material durability (catalog data). */
    public double durability(ATLCCatalogs catalogs) {
        double sum = 0;
        double thickness = 0;
        for (ATLCRoomInstance.WallLayer layer : layers) {
            sum += catalogs.material(layer.materialId()).durability() * layer.thickness();
            thickness += layer.thickness();
        }
        return thickness <= 0 ? ATLCMaterial.DURABILITY_DEFAULT : sum / thickness;
    }

    /** Batch quality for the wear formula: avg batch, or neutral when unknown (WearEngine rule). */
    public double batchForWear() {
        Double batch = avgBatchQuality();
        return batch == null ? ATLCWearEngine.BATCH_QUALITY_WHEN_UNKNOWN : batch;
    }

    /** Resilience 0-100: how well this segment resists decay (batch + durability blend). */
    public double resilience(ATLCCatalogs catalogs) {
        return ATLCQualityMath.resilience(batchForWear(), durability(catalogs));
    }

    /** Condition points this segment loses per in-game day (same formula as rooms). */
    public double wearPerDay(ATLCCatalogs catalogs) {
        return ATLCQualityMath.wearPerDay(batchForWear(), durability(catalogs));
    }

    // ---- roles (DEC-054 convention; represented, not scored) ----

    /** The roles present in this segment, in outside -> inside order (nulls dropped). */
    public Set<String> roles() {
        Set<String> roles = new LinkedHashSet<>();
        for (ATLCRoomInstance.WallLayer layer : layers) {
            if (layer.role() != null) {
                roles.add(layer.role());
            }
        }
        return roles;
    }

    /** Whether any layer carries the given role (e.g. "structure", "insulation"). */
    public boolean hasRole(String role) {
        for (ATLCRoomInstance.WallLayer layer : layers) {
            if (layer.role() != null && layer.role().equals(role)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Legibility string (educational pillar): what this wall is made of, how well it
     * insulates, how good the workmanship was, and how fast it weathers.
     */
    public String describe(ATLCCatalogs catalogs) {
        StringBuilder sb = new StringBuilder();
        sb.append(layers.size()).append(" layers, ")
                .append(String.format("%.2f", totalThickness())).append(" thick | ");
        sb.append(String.format("R=%.2f U=%.2f score=%.0f | ", thermalResistance(catalogs), uValue(catalogs), thermalScore(catalogs)));
        Double batch = avgBatchQuality();
        sb.append(batch == null ? "batch unmeasured" : "batch " + ATLCBatchQuality.tierName(batch)
                + " (" + String.format("%.0f", batch) + ")").append(" | ");
        sb.append(String.format("wear ~%.2f/day", wearPerDay(catalogs)));
        if (!roles().isEmpty()) {
            sb.append(" | roles: ").append(String.join(" -> ", roles()));
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return "WallSegment[" + layers.size() + " layers, " + String.format("%.2f", totalThickness()) + " thick]";
    }

    /**
     * Builder: layers are added outside -> inside. {@code build()} rejects empty stacks
     * readably (a wall needs at least one layer — same rule as rooms).
     */
    public static final class Builder {
        private final List<ATLCRoomInstance.WallLayer> layers = new ArrayList<>();

        /** Add a layer with a DEC-054 role ({@code null} role = unspecified, pre-DEC-055 style). */
        public Builder addLayer(String materialId, double thickness, String role) {
            layers.add(new ATLCRoomInstance.WallLayer(materialId, thickness, null, role));
            return this;
        }

        /** Add a layer carrying explicit batch quality + role. */
        public Builder addLayer(String materialId, double thickness, Double batchQuality, String role) {
            layers.add(new ATLCRoomInstance.WallLayer(materialId, thickness, batchQuality, role));
            return this;
        }

        /** Add a pre-built layer (e.g. parsed from JSON or read back from a placed block). */
        public Builder addLayer(ATLCRoomInstance.WallLayer layer) {
            layers.add(layer);
            return this;
        }

        public ATLCWallSegment build() {
            if (layers.isEmpty()) {
                throw new IllegalArgumentException("wall segment needs at least one layer");
            }
            return new ATLCWallSegment(layers);
        }
    }

    public static Builder builder() {
        return new Builder();
    }
}
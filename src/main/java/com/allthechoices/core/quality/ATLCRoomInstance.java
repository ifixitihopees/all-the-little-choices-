package com.allthechoices.core.quality;

import java.util.ArrayList;
import java.util.List;

/**
 * One room in a composition: a type + its actual wall assembly + furniture quality.
 * Computes the room's stats (R, U, thermal score, quality, heat deficit share).
 *
 * <p>Wall layers are (materialId, thicknessInBlocks) pairs; materials resolve through
 * the catalog. Unknown material = readable validation error, never a crash or AIR
 * (Phase 1 kill criterion 3).
 *
 * <p>Mutable by design during composition (rooms get renovated — DEC-026 add-later);
 * stats recompute on demand and are cached until the next mutation.
 */
public final class ATLCRoomInstance {

    /**
     * One wall layer: catalog material id + thickness in blocks (1 block = 1 thickness unit)
     * + optional batch quality (DEC-037 / Phase 2B) + optional DEC-054 role (DEC-055).
     *
     * <p>The batch quality is how good THIS stack of that material is (0-100);
     * {@code null} = catalog default (Phase 1 behaviour, fully backward compatible). Two
     * stacks of "bricks" can differ — the batch carries it.
     *
     * <p>The role (DEC-054/055) is what the layer DOES in the wall: {@code structure}
     * (load-bearing core), {@code insulation}, {@code exterior_finish} (cladding), or
     * {@code interior_finish}. {@code null} = unspecified (every pre-DEC-055 layer, so the
     * 2-arg and 3-arg constructors keep working unchanged — additive-only rule). Roles are
     * free-form strings so authored JSON and future roles need no code change; the four names
     * above are the convention the Architect's Table and wear engine follow.
     */
    public record WallLayer(String materialId, double thickness, Double batchQuality, String role) {
        public WallLayer(String materialId, double thickness) {
            this(materialId, thickness, null, null);
        }

        public WallLayer(String materialId, double thickness, Double batchQuality) {
            this(materialId, thickness, batchQuality, null);
        }

        public WallLayer {
            if (materialId == null || materialId.isBlank()) {
                throw new IllegalArgumentException("wall layer needs a materialId");
            }
            if (thickness <= 0) {
                throw new IllegalArgumentException("wall layer " + materialId + " needs thickness > 0");
            }
            if (batchQuality != null) {
                batchQuality = ATLCQualityMath.clamp100(batchQuality);
            }
            if (role != null && role.isBlank()) {
                role = null;
            }
        }
    }

    private final ATLCRoomType type;
    private final List<WallLayer> wallLayers = new ArrayList<>();
    private double furnitureQuality;
    private int actualVolume;
    /**
     * Phase 3A (DEC-041): room condition 0-100 — a health bar for the build itself.
     * Starts at 100 (brand new) and decays daily via {@code ATLCWearEngine} at a rate
     * set by build quality; condition feeds room quality so a worn room scores worse.
     */
    private double condition = 100.0;
    /** Batch quality of the repair that last restored this room (nullable; future wear-modifier hook). */
    private Double repairBatchQuality;

    // cached stats (invalidated on mutation)
    private Double cachedResistance;
    private Double cachedUValue;
    private Double cachedQuality;

    public ATLCRoomInstance(ATLCRoomType type, double furnitureQuality, int actualVolume) {
        if (type == null) {
            throw new IllegalArgumentException("room needs a type");
        }
        this.type = type;
        this.furnitureQuality = ATLCQualityMath.clamp100(furnitureQuality);
        this.actualVolume = actualVolume;
    }

    public ATLCRoomType type() {
        return type;
    }

    public List<WallLayer> wallLayers() {
        return List.copyOf(wallLayers);
    }

    public ATLCRoomInstance withWallLayer(String materialId, double thickness) {
        wallLayers.add(new WallLayer(materialId, thickness));
        invalidate();
        return this;
    }

    /** Add a wall layer carrying an explicit batch quality (master bricks vs apprentice bricks). */
    public ATLCRoomInstance withWallLayer(String materialId, double thickness, Double batchQuality) {
        wallLayers.add(new WallLayer(materialId, thickness, batchQuality));
        invalidate();
        return this;
    }

    public ATLCRoomInstance withFurnitureQuality(double q) {
        this.furnitureQuality = ATLCQualityMath.clamp100(q);
        invalidate();
        return this;
    }

    public ATLCRoomInstance withVolume(int volume) {
        this.actualVolume = volume;
        invalidate();
        return this;
    }

    /** Total thermal resistance of this room's wall assembly (needs materials to resolve). */
    public double thermalResistance(ATLCCatalogs catalogs) {
        if (cachedResistance == null) {
            double r = ATLCQualityMath.R_SURFACE_INSIDE + ATLCQualityMath.R_SURFACE_OUTSIDE;
            if (wallLayers.isEmpty()) {
                throw new IllegalStateException("room '" + type.id() + "' has no wall layers — add at least one");
            }
            for (WallLayer layer : wallLayers) {
                ATLCMaterial m = catalogs.material(layer.materialId());
                r += layer.thickness() / m.conductivityK();
            }
            cachedResistance = r;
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

    /**
     * Room quality index 0-100 (see ATLCQualityMath.roomQuality), adjusted by wall batch
     * quality (Phase 2B) and then by condition (Phase 3A): a worn room of identical design
     * scores worse than a new one.
     */
    public double quality(ATLCCatalogs catalogs) {
        if (cachedQuality == null) {
            double base = ATLCQualityMath.roomQuality(
                    type.comfortBase(), furnitureQuality, uValue(catalogs),
                    actualVolume, type.idealVolume());
            double withBatch = ATLCQualityMath.roomQualityWithBatch(base, avgBatchQuality());
            cachedQuality = ATLCQualityMath.roomQualityWithCondition(withBatch, condition);
        }
        return cachedQuality;
    }

    /** Current condition 0-100 (Phase 3A). 100 = brand new; decays via ATLCWearEngine. */
    public double condition() {
        return condition;
    }

    /** Set condition (clamped 0-100) and invalidate cached stats. */
    public ATLCRoomInstance withCondition(double newCondition) {
        this.condition = ATLCQualityMath.clamp100(newCondition);
        invalidate();
        return this;
    }

    /**
     * Repair: restore condition (clamped). {@code repairBatchQuality} records how good the
     * repair work itself was (nullable) — a hook for "master repairs last longer" in a
     * later milestone; the API accepts it now so wiring it later is additive.
     */
    public ATLCRoomInstance repairTo(double newCondition, Double repairBatchQuality) {
        withCondition(newCondition);
        this.repairBatchQuality = repairBatchQuality == null ? null : ATLCQualityMath.clamp100(repairBatchQuality);
        return this;
    }

    /** Batch quality of the last repair (nullable). */
    public Double repairBatchQuality() {
        return repairBatchQuality;
    }

    /**
     * Average batch quality across the wall layers that carry one; {@code null} when no
     * layer has batch data (Phase 1 default — room quality is then unadjusted).
     */
    public Double avgBatchQuality() {
        double sum = 0;
        int count = 0;
        for (WallLayer layer : wallLayers) {
            if (layer.batchQuality() != null) {
                sum += layer.batchQuality();
                count++;
            }
        }
        return count == 0 ? null : sum / count;
    }

    public double furnitureQuality() {
        return furnitureQuality;
    }

    public int actualVolume() {
        return actualVolume;
    }

    private void invalidate() {
        cachedResistance = null;
        cachedUValue = null;
        cachedQuality = null;
    }

    @Override
    public String toString() {
        return type.display() + " [q=" + String.format("%.1f", cachedQuality == null ? -1 : cachedQuality)
                + ", u=" + String.format("%.2f", cachedUValue == null ? -1 : cachedUValue)
                + ", furniture=" + String.format("%.0f", furnitureQuality)
                + ", condition=" + String.format("%.1f", condition) + "]";
    }
}
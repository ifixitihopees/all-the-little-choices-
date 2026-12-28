package com.allthechoices.core.quality;

/**
 * Every quality formula in one place (doc 16 extensibility rule 3: tuning never
 * means hunting through the codebase).
 *
 * <p>Physics model (game-tuned, real-world ORDER preserved — educational pillar):
 * <ul>
 *   <li>Wall assembly: layers in series. Thermal resistance R = sum(thickness / k)
 *       per layer, plus fixed surface resistances. U-value = 1 / R_total.
 *       (Same R=Σt/k, U=1/R math the Python generator prototyped — now real data.)</li>
 *   <li>Thermal score: 100 when U is at or below the ideal band, falling to 0 at
 *       the "freezing" band. Thick low-k walls score well (the user's
 *       "bad insulation but super thick is okish" intuition, as math — DEC-030).</li>
 *   <li>Room quality (0-100): comfort base + furniture + thermal + size sanity.</li>
 *   <li>Building quality (0-100): weighted room average with a BOTTLENECK penalty
 *       (DEC-027: one terrible room drags the building harder than a plain average).</li>
 * </ul>
 *
 * <p>Pure statics, no state, no Minecraft imports.
 */
public final class ATLCQualityMath {

    /** Surface resistances (game-tuned): inside air film + outside air film. */
    public static final double R_SURFACE_INSIDE = 0.13;
    public static final double R_SURFACE_OUTSIDE = 0.04;

    /** U-value bands: at/below ideal = perfect thermal score, at/above bad = zero. */
    public static final double U_IDEAL = 0.35;
    public static final double U_FREEZING = 2.5;

    /** Room quality weights (must sum to 1.0). */
    public static final double W_COMFORT = 0.40;
    public static final double W_FURNITURE = 0.30;
    public static final double W_THERMAL = 0.20;
    public static final double W_SIZE = 0.10;

    /** Bottleneck rule (DEC-027): when the worst room is below this, apply penalty. */
    public static final double BOTTLENECK_THRESHOLD = 40.0;
    /** Fraction of the (average - min) gap subtracted as bottleneck penalty. */
    public static final double BOTTLENECK_FACTOR = 0.25;

    private ATLCQualityMath() {
    }

    /** Total thermal resistance of a wall assembly: surface films + each layer (thickness/k), in series. */
    public static double wallResistance(double[][] layersThicknessAndK) {
        double r = R_SURFACE_INSIDE + R_SURFACE_OUTSIDE;
        for (double[] layer : layersThicknessAndK) {
            double thickness = layer[0];
            double k = layer[1];
            if (thickness <= 0 || k <= 0) {
                throw new IllegalArgumentException("wall layer needs thickness > 0 and k > 0");
            }
            r += thickness / k;
        }
        return r;
    }

    /** U-value = 1 / R_total (W/m²K, game-tuned). */
    public static double uValue(double resistance) {
        if (resistance <= 0) {
            throw new IllegalArgumentException("resistance must be > 0");
        }
        return 1.0 / resistance;
    }

    /** Thermal score 0-100: 100 at/below U_IDEAL, linear down to 0 at U_FREEZING. */
    public static double thermalScore(double u) {
        if (u <= U_IDEAL) {
            return 100.0;
        }
        if (u >= U_FREEZING) {
            return 0.0;
        }
        return 100.0 * (U_FREEZING - u) / (U_FREEZING - U_IDEAL);
    }

    /** Size sanity 0-100: rooms near their type's ideal volume score 100; tiny or cavernous decay. */
    public static double sizeScore(int actualVolume, int idealVolume) {
        if (idealVolume <= 0 || actualVolume <= 0) {
            return 50.0;
        }
        double ratio = (double) actualVolume / idealVolume;
        // 1.0 = perfect; deviation either direction costs, floors at 0
        double deviation = Math.abs(1.0 - ratio);
        return clamp100(100.0 - deviation * 150.0);
    }

    /**
     * Room quality 0-100 = weighted comfort base + furniture quality + thermal score
     * + size sanity. All inputs already 0-100 (except u, scored internally).
     */
    public static double roomQuality(int comfortBase, double furnitureQuality, double u, int actualVolume, int idealVolume) {
        double q = W_COMFORT * comfortBase
                + W_FURNITURE * clamp100(furnitureQuality)
                + W_THERMAL * thermalScore(u)
                + W_SIZE * sizeScore(actualVolume, idealVolume);
        return clamp100(q);
    }

    /**
     * Building quality index 0-100 from room qualities: weighted average minus a
     * bottleneck penalty when the worst room is below {@link #BOTTLENECK_THRESHOLD}
     * (DEC-027 aggregate + bottleneck rule). Weights are uniform for Phase 1;
     * category weights arrive with Phase 2 colony status.
     */
    public static double buildingQuality(double[] roomQualities) {
        if (roomQualities == null || roomQualities.length == 0) {
            throw new IllegalArgumentException("building needs at least one room");
        }
        double sum = 0;
        double min = Double.MAX_VALUE;
        for (double q : roomQualities) {
            sum += q;
            min = Math.min(min, q);
        }
        double average = sum / roomQualities.length;
        double penalty = min < BOTTLENECK_THRESHOLD ? BOTTLENECK_FACTOR * (average - min) : 0.0;
        return clamp100(average - penalty);
    }

    /**
     * Heat deficit for a room: demand minus its share of the building heat source.
     * Returns watts short (0 = warm enough). Phase 1: equal share per room;
     * Phase 3 replaces this with per-floor zones + seasons (DEC-020).
     */
    public static double heatDeficitW(double roomDemandW, double buildingSourceW, int roomCount) {
        if (roomCount <= 0) {
            throw new IllegalArgumentException("roomCount must be > 0");
        }
        double share = buildingSourceW / roomCount;
        return Math.max(0.0, roomDemandW - share);
    }

    public static double clamp100(double v) {
        return Math.max(0.0, Math.min(100.0, v));
    }

    /**
     * Saturating 0-100 score for an unbounded accumulator (e.g. job xp): rises quickly,
     * asymptotes to 100, never exceeds it. Reaches 50 at xp == fullAt. Used by colony/nation
     * productivity so a veteran isn't scored "infinitely" better than a beginner.
     */
    public static double saturatingScore(double xp, double fullAt) {
        if (fullAt <= 0) {
            throw new IllegalArgumentException("fullAt must be > 0");
        }
        final double x = Math.max(0.0, xp);
        return clamp100(100.0 * x / (x + fullAt));
    }

    // ---- batch quality (DEC-037 / Phase 2B): how good THIS stack of material is ----
    //
    // "The catalog defines what a material IS; the batch carries how good THIS stack is"
    // (DEC-037 rule 1). Two stacks of "bricks" can differ: an apprentice laying them with
    // dull tools in a rough workshop makes a worse batch than a master with good tools.
    // Weights sum to 1.0; tuning happens here and only here (extensibility rule 3).

    /** Batch quality weights (must sum to 1.0). Skill dominates: it's the worker's craft. */
    public static final double W_BATCH_SKILL = 0.40;
    public static final double W_BATCH_TOOLS = 0.25;
    public static final double W_BATCH_FACILITY = 0.20;
    public static final double W_BATCH_ERA = 0.15;

    /** Skill level at which skill alone scores a perfect 100 (level 10 = master). */
    public static final int BATCH_SKILL_LEVEL_PERFECT = 10;

    /** Skill level -> 0-100 score (linear to {@link #BATCH_SKILL_LEVEL_PERFECT}). */
    public static double batchSkillScore(int skillLevel) {
        return clamp100(100.0 * Math.max(0, skillLevel) / BATCH_SKILL_LEVEL_PERFECT);
    }

    /**
     * Batch quality 0-100 = weighted blend of worker skill level, tool quality,
     * facility/workshop quality, and era tech. All non-skill inputs already 0-100.
     */
    public static double batchQuality(int skillLevel, double toolQuality, double facilityQuality, double eraTech) {
        double q = W_BATCH_SKILL * batchSkillScore(skillLevel)
                + W_BATCH_TOOLS * clamp100(toolQuality)
                + W_BATCH_FACILITY * clamp100(facilityQuality)
                + W_BATCH_ERA * clamp100(eraTech);
        return clamp100(q);
    }

    /**
     * Workmanship adjustment: how the batch quality of a room's wall materials lifts or
     * drags its room quality. Master batch (100) adds up to +{@link #BATCH_WORKMANSHIP_MAX_ADJUST};
     * apprentice batch (0) subtracts the same. A {@code null} average (no batch data on any
     * layer) returns the base quality UNCHANGED — Phase 1 behaviour, fully backward compatible.
     */
    public static final double BATCH_WORKMANSHIP_NEUTRAL = 50.0;
    public static final double BATCH_WORKMANSHIP_MAX_ADJUST = 15.0;

    public static double roomQualityWithBatch(double baseQuality, Double avgBatchQuality) {
        if (avgBatchQuality == null) {
            return baseQuality;
        }
        double batch = clamp100(avgBatchQuality);
        double adjust = BATCH_WORKMANSHIP_MAX_ADJUST
                * (batch - BATCH_WORKMANSHIP_NEUTRAL) / (100.0 - BATCH_WORKMANSHIP_NEUTRAL);
        return clamp100(baseQuality + adjust);
    }

    // ---- wear & degradation (DEC-041 / Phase 3A): poorly built degrades faster ----
    //
    // The flip side of batch quality: 2B proves good builds are better, 3A proves bad
    // builds crumble. Decay rate is a function of build quality (batch + material
    // durability); condition feeds room quality so a worn room scores worse than a
    // new one of the same design. Weights/constants live here and only here.

    /** Condition points lost per day by a room with ZERO resilience (worst possible build). */
    public static final double BASE_WEAR_PER_DAY = 1.0;
    /** Resilience blend weights (must sum to 1.0): build quality + material durability. */
    public static final double W_RES_BATCH = 0.5;
    public static final double W_RES_DURABILITY = 0.5;
    /** Quality lost at condition 0 (linear from condition 100 = no loss). */
    public static final double CONDITION_QUALITY_MAX_PENALTY = 30.0;

    /**
     * Resilience 0-100: how well a build resists decay. Blend of the average batch
     * quality of its materials and their (thickness-weighted) durability.
     */
    public static double resilience(double batchQuality, double materialDurability) {
        return W_RES_BATCH * clamp100(batchQuality) + W_RES_DURABILITY * clamp100(materialDurability);
    }

    /** Condition points lost per day: BASE_WEAR scaled by (1 - resilience/100). */
    public static double wearPerDay(double batchQuality, double materialDurability) {
        return BASE_WEAR_PER_DAY * (1.0 - resilience(batchQuality, materialDurability) / 100.0);
    }

    /**
     * Condition adjustment to room quality: a brand-new room (condition 100) is
     * unchanged; a ruined room (condition 0) loses up to
     * {@link #CONDITION_QUALITY_MAX_PENALTY}. Linear in between.
     */
    public static double roomQualityWithCondition(double baseQuality, double condition) {
        double penalty = CONDITION_QUALITY_MAX_PENALTY * (100.0 - clamp100(condition)) / 100.0;
        return clamp100(baseQuality - penalty);
    }

    /**
     * Visual condition tier 0-4 (pristine / weathered / worn / crumbling / ruined)
     * from a condition value — the blockstate knob the Wear Yard renders (Phase 3A §6).
     */
    public static int conditionTier(double condition) {
        double c = clamp100(condition);
        if (c >= 80.0) {
            return 0;
        }
        if (c >= 60.0) {
            return 1;
        }
        if (c >= 40.0) {
            return 2;
        }
        if (c >= 20.0) {
            return 3;
        }
        return 4;
    }
}
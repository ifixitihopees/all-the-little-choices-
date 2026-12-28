package com.allthechoices.core.quality;

/**
 * One produced material batch and how good it is (DEC-037 / Phase 2B).
 *
 * <p>"The catalog defines what a material IS; the batch carries how good THIS stack is."
 * Two stacks of {@code atlc:bricks} can differ: an apprentice laying them with dull tools in
 * a rough workshop makes a worse batch than a master with good tools. This record captures the
 * four inputs (worker skill level, tool quality, facility/workshop quality, era tech) and the
 * resulting 0-100 batch quality. The formula lives in {@link ATLCQualityMath} (single home).
 *
 * <p>At production time the resulting quality rides on the produced ItemStack as a data
 * component (see {@code item/ATLCDataComponents}); room quality then consumes it (DEC-037 rule 1).
 * Actual production by crafters/tables is Phase 3 (the Architect's Table, DEC-038) — this record
 * is the model + consumption side that Phase 2B proves.
 *
 * <p>Pure data: no Minecraft imports, so the model is testable and reusable (doc 16 rules).
 */
public record ATLCBatchQuality(
        int skillLevel,
        double toolQuality,
        double facilityQuality,
        double eraTech) {

    public ATLCBatchQuality {
        if (skillLevel < 0) {
            throw new IllegalArgumentException("batch skillLevel must be >= 0, got " + skillLevel);
        }
        toolQuality = ATLCQualityMath.clamp100(toolQuality);
        facilityQuality = ATLCQualityMath.clamp100(facilityQuality);
        eraTech = ATLCQualityMath.clamp100(eraTech);
    }

    /** Batch quality 0-100 (weighted blend; see ATLCQualityMath.batchQuality). */
    public double quality() {
        return ATLCQualityMath.batchQuality(skillLevel, toolQuality, facilityQuality, eraTech);
    }

    /**
     * Legible, educational description (Phase 2B kill criterion 5): the quality tier, the
     * number, and the inputs that produced it — so players SEE why a batch is good or bad.
     * The in-world inspector rides Phase 3's wall work; this string is tooltip-ready.
     */
    public String describe() {
        return String.format("%s batch (quality %.0f/100): skill L%d, tools %.0f, facility %.0f, era tech %.0f",
                tierName(quality()), quality(), skillLevel, toolQuality, facilityQuality, eraTech);
    }

    /** Quality tier name 0-100 (legibility / educational pillar). */
    public static String tierName(double quality) {
        double q = ATLCQualityMath.clamp100(quality);
        if (q < 20.0) {
            return "Rough";
        }
        if (q < 40.0) {
            return "Apprentice";
        }
        if (q < 60.0) {
            return "Standard";
        }
        if (q < 80.0) {
            return "Fine";
        }
        return "Masterwork";
    }
}
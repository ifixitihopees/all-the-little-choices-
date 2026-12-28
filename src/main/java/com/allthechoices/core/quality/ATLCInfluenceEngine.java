package com.allthechoices.core.quality;

/**
 * The cascade in code (doc 16 §4): building/room quality -> citizen stats.
 *
 * <p>Stats move toward targets at BOUNDED rates — never instant jumps — so the cost
 * of a choice is legible over in-game days (educational pillar: you SEE it
 * accumulate). Rates are constants here and only here (tuning rule).
 *
 * <p>Phase 1 inputs: housing quality + heat deficit. Phase 2 adds food/work/seasons;
 * Phase 4 adds schooling/generational effects (educationLevel hook already exists
 * on ATLCCitizenStats). The method signature takes a small input record so adding
 * inputs is additive, not a refactor.
 */
public final class ATLCInfluenceEngine {

    /**
     * What the world gives a citizen today (Phase 1 slice; grows additively).
     * Phase 2B adds skill-specific xp ({@code skillXpGain} + {@code skillId}) so builder
     * skills (bricklaying/woodwork) rise with work and flow into batch quality (DEC-037).
     * The 4-arg constructor keeps Phase 1 call sites working (skill xp defaults to 0).
     */
    public record DailyInputs(double housingQuality, double heatDeficitW, double workQuality, double jobXpGain,
                              double skillXpGain, String skillId) {
        public DailyInputs(double housingQuality, double heatDeficitW, double workQuality, double jobXpGain) {
            this(housingQuality, heatDeficitW, workQuality, jobXpGain, 0.0, null);
        }

        public DailyInputs {
            housingQuality = ATLCQualityMath.clamp100(housingQuality);
            heatDeficitW = Math.max(0, heatDeficitW);
            workQuality = ATLCQualityMath.clamp100(workQuality);
            jobXpGain = Math.max(0, jobXpGain);
            skillXpGain = Math.max(0, skillXpGain);
        }
    }

    // --- tuning constants (one place, per extensibility rule 3) ---
    /** Fraction of the gap to target moved per day. */
    public static final double RATE_HOUSING = 0.10;
    public static final double RATE_MORALE = 0.05;
    public static final double RATE_HEALTH = 0.05;
    public static final double RATE_FATIGUE = 0.08;

    /** Baseline health target when nothing hurts you. */
    public static final double HEALTH_BASELINE = 85.0;
    /** Cold penalty: health target drops by deficit/100 W, capped. */
    public static final double COLD_PENALTY_CAP = 30.0;
    /** Fatigue target with adequate rest. */
    public static final double FATIGUE_TARGET = 20.0;

    /** Morale target weights: housing dominates in Phase 1 (it's the slice). */
    public static final double W_MORALE_HOUSING = 0.55;
    public static final double W_MORALE_HEALTH = 0.25;
    public static final double W_MORALE_FATIGUE = 0.20;

    private ATLCInfluenceEngine() {
    }

    /**
     * Advance one citizen by one in-game day. Mutates {@code stats} in place.
     * This is the Tier-1 ghost tick shape: a handful of arithmetic ops, no world
     * access — 10k citizens must stay cheap (perf budget §7, Spike B basis).
     */
    public static void advanceDay(ATLCCitizenStats stats, DailyInputs inputs) {
        // Housing satisfaction drifts toward the building's quality index.
        stats.setHousingSatisfaction(moveTowards(stats.housingSatisfaction(), inputs.housingQuality(), RATE_HOUSING));

        // Cold erodes health: deficit in watts becomes a penalty on the health target.
        double coldPenalty = Math.min(COLD_PENALTY_CAP, inputs.heatDeficitW() / 100.0);
        double healthTarget = Math.max(0, HEALTH_BASELINE - coldPenalty);
        stats.setHealth(moveTowards(stats.health(), healthTarget, RATE_HEALTH));

        // Fatigue recovers toward the rest target (work stress arrives with Phase 4).
        stats.setFatigue(moveTowards(stats.fatigue(), FATIGUE_TARGET, RATE_FATIGUE));

        // Morale = blend of housing satisfaction, health, and rest.
        double moraleTarget = W_MORALE_HOUSING * stats.housingSatisfaction()
                + W_MORALE_HEALTH * stats.health()
                + W_MORALE_FATIGUE * (100.0 - stats.fatigue());
        stats.setMorale(moveTowards(stats.morale(), moraleTarget, RATE_MORALE));

        // Work xp accrues (skills level off ATLCCitizenStats.skillLevel).
        if (inputs.jobXpGain() > 0) {
            stats.addJobXp(inputs.jobXpGain());
        }
        // Skill-specific xp accrues too (Phase 2B): bricklaying/woodwork rise with the work,
        // and those levels feed batch quality (DEC-037). skillId null = no skill gain.
        if (inputs.skillXpGain() > 0 && inputs.skillId() != null && !inputs.skillId().isBlank()) {
            stats.addSkillXp(inputs.skillId(), inputs.skillXpGain());
        }
    }

    /** Exponential smoothing toward a target: never overshoots, never snaps. */
    public static double moveTowards(double current, double target, double rate) {
        return current + (target - current) * rate;
    }
}
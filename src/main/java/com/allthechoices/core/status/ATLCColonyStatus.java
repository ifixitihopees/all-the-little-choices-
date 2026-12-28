package com.allthechoices.core.status;

import java.util.Collection;

import com.allthechoices.core.quality.ATLCCitizenStats;
import com.allthechoices.core.quality.ATLCQualityMath;

import net.minecraft.nbt.CompoundTag;

/**
 * One colony's status snapshot (Phase 2A, docs/07_PHASE_SPECS/phase2_status_and_skills.md §2A).
 *
 * <p>Metrics are 0-100 (except counts) and derived from the colony's members'
 * {@link ATLCCitizenStats} — population-weighted averages, so a big well-housed colony
 * pulls the number harder than a tiny one. Aggregation weights live HERE (single home,
 * doc 16 extensibility rule 3): tuning quality-of-life/productivity means editing these
 * constants, never hunting through collectors.
 *
 * <p>Pure: only {@code net.minecraft.nbt.*} (the same data-format allowance the
 * {@code quality} package uses) — no MineColonies, no world/server classes. The
 * MC-touching walk that supplies member stats + family links lives in the {@code colony}
 * package behind the class-presence guard.
 *
 * <p>Adding a metric = one field + one aggregation line + one NBT line (extensibility
 * rule holds; the lab's round-trip covers it automatically).
 */
public final class ATLCColonyStatus {

    // ---- quality-of-life blend (housing dominates; health/morale shape it) ----
    public static final double W_HOUSING_QOL = 0.50;
    public static final double W_HEALTH_QOL = 0.30;
    public static final double W_MORALE_QOL = 0.20;

    // ---- productivity blend (job xp + best skill level) ----
    public static final double W_JOB_XP_PROD = 0.60;
    public static final double W_SKILL_PROD = 0.40;
    /** xp at which the job-xp component reaches 50/100 (saturating curve). */
    public static final double JOB_XP_FULL_AT = 400.0;
    /** skill level that scores a full 100 on the skill component. */
    public static final double SKILL_LEVEL_FULL = 5.0;

    // ---- NBT keys ----
    public static final String NBT_POPULATION = "population";
    public static final String NBT_HOUSEHOLDS = "households";
    public static final String NBT_QUALITY_OF_LIFE = "qualityOfLife";
    public static final String NBT_PRODUCTIVITY = "productivity";
    public static final String NBT_EDUCATION = "education";
    public static final String NBT_BUILDING_QUALITY = "buildingQuality";

    private int population;
    private int households;
    private double qualityOfLife;
    private double productivity;
    private double education;
    private double buildingQuality;

    public ATLCColonyStatus() {
    }

    /**
     * Aggregate a colony's status from its members' stats. {@code households} comes from
     * the engine's family links (computed by the collector); {@code buildingQuality} from
     * registered ATLC compositions (Phase 2: lab-registered; real placed-building mapping
     * deepens Phase 3).
     */
    public static ATLCColonyStatus aggregate(final Collection<ATLCCitizenStats> members,
            final int households, final double buildingQuality) {
        final ATLCColonyStatus s = new ATLCColonyStatus();
        s.population = members.size();
        s.households = Math.max(0, households);
        s.buildingQuality = ATLCQualityMath.clamp100(buildingQuality);
        if (members.isEmpty()) {
            return s; // qualityOfLife/productivity/education stay 0 — an empty colony is poor
        }
        double housing = 0;
        double health = 0;
        double morale = 0;
        double jobXpScore = 0;
        double skillScore = 0;
        double edu = 0;
        int n = 0;
        for (final ATLCCitizenStats m : members) {
            housing += m.housingSatisfaction();
            health += m.health();
            morale += m.morale();
            jobXpScore += ATLCQualityMath.saturatingScore(m.jobXp(), JOB_XP_FULL_AT);
            int bestSkill = 0;
            for (final double xp : m.skillXp().values()) {
                bestSkill = Math.max(bestSkill, ATLCCitizenStats.skillLevel(xp));
            }
            skillScore += Math.min(100.0, 100.0 * bestSkill / SKILL_LEVEL_FULL);
            edu += m.educationLevel();
            n++;
        }
        housing /= n;
        health /= n;
        morale /= n;
        jobXpScore /= n;
        skillScore /= n;
        edu /= n;
        s.qualityOfLife = ATLCQualityMath
                .clamp100(W_HOUSING_QOL * housing + W_HEALTH_QOL * health + W_MORALE_QOL * morale);
        s.productivity = ATLCQualityMath.clamp100(W_JOB_XP_PROD * jobXpScore + W_SKILL_PROD * skillScore);
        s.education = edu;
        return s;
    }

    public int population() {
        return population;
    }

    public int households() {
        return households;
    }

    public double qualityOfLife() {
        return qualityOfLife;
    }

    public double productivity() {
        return productivity;
    }

    /** Average education level of members (raw; nation knowledge scales it). */
    public double education() {
        return education;
    }

    public double buildingQuality() {
        return buildingQuality;
    }

    /** Legibility string (educational pillar) — colony status in one line. */
    public String describe() {
        return String.format(
                "pop=%d households=%d qualityOfLife=%.1f productivity=%.1f education=%.1f buildingQuality=%.1f",
                population, households, qualityOfLife, productivity, education, buildingQuality);
    }

    // ---- persistence (explicit NBT, same pattern as ATLCCitizenStats) ----

    public void writeToNBT(final CompoundTag tag) {
        tag.putInt(NBT_POPULATION, population);
        tag.putInt(NBT_HOUSEHOLDS, households);
        tag.putDouble(NBT_QUALITY_OF_LIFE, qualityOfLife);
        tag.putDouble(NBT_PRODUCTIVITY, productivity);
        tag.putDouble(NBT_EDUCATION, education);
        tag.putDouble(NBT_BUILDING_QUALITY, buildingQuality);
    }

    public static ATLCColonyStatus readFromNBT(final CompoundTag tag) {
        final ATLCColonyStatus s = new ATLCColonyStatus();
        s.population = tag.getInt(NBT_POPULATION);
        s.households = tag.getInt(NBT_HOUSEHOLDS);
        s.qualityOfLife = ATLCQualityMath.clamp100(tag.getDouble(NBT_QUALITY_OF_LIFE));
        s.productivity = ATLCQualityMath.clamp100(tag.getDouble(NBT_PRODUCTIVITY));
        s.education = tag.getDouble(NBT_EDUCATION);
        s.buildingQuality = ATLCQualityMath.clamp100(tag.getDouble(NBT_BUILDING_QUALITY));
        return s;
    }

    /** Convenience for reports: whether this status carried any data. */
    public boolean isEmpty() {
        return population == 0;
    }
}
package com.allthechoices.core.status;

import java.util.Collection;

import com.allthechoices.core.quality.ATLCQualityMath;

import net.minecraft.nbt.CompoundTag;

/**
 * The nation's status snapshot (Phase 2A). One nation per world in v1 (Q3 confirmed —
 * the "Organization" is political pressure, not a simulated rival nation). Metrics are
 * 0-100 (except reach/population) and POPULATION-WEIGHTED across colonies, so a
 * populous well-run colony shapes the nation more than a frontier hamlet.
 *
 * <p>{@code knowledge} stays ~0 until schools exist (Phase 4) — the shape is here now,
 * the input arrives later (spec §2A). {@code reach} is the colony count; other-planet
 * colonies ride the same counter later (doc 16 §9.2).
 *
 * <p>Pure: only {@code net.minecraft.nbt.*}. Aggregation weights live HERE (single home).
 */
public final class ATLCNationStatus {

    /** Education level that scores a full 100 knowledge (placeholder scale until schools). */
    public static final double EDUCATION_FULL_AT = 10.0;
    /** Colony count that scores a full 100 on the infrastructure reach component. */
    public static final double REACH_FULL = 10.0;
    /** Infrastructure blend: building quality vs colony-count reach. */
    public static final double W_BUILDING_INFRA = 0.70;
    public static final double W_REACH_INFRA = 0.30;

    // ---- NBT keys ----
    public static final String NBT_STANDARD_OF_LIVING = "standardOfLiving";
    public static final String NBT_INDUSTRY = "industry";
    public static final String NBT_KNOWLEDGE = "knowledge";
    public static final String NBT_INFRASTRUCTURE = "infrastructure";
    public static final String NBT_REACH = "reach";
    public static final String NBT_TOTAL_POPULATION = "totalPopulation";

    private double standardOfLiving;
    private double industry;
    private double knowledge;
    private double infrastructure;
    private int reach;
    private int totalPopulation;

    public ATLCNationStatus() {
    }

    /**
     * Aggregate the nation from colony statuses, weighted by each colony's population
     * (falls back to a simple average when there is no population data yet).
     */
    public static ATLCNationStatus aggregate(final Collection<ATLCColonyStatus> colonies) {
        final ATLCNationStatus s = new ATLCNationStatus();
        s.reach = colonies.size();
        if (colonies.isEmpty()) {
            return s;
        }
        double totalPop = 0;
        for (final ATLCColonyStatus c : colonies) {
            totalPop += c.population();
        }
        if (totalPop <= 0) {
            // No population data: plain average.
            double sol = 0;
            double ind = 0;
            double know = 0;
            double infraB = 0;
            for (final ATLCColonyStatus c : colonies) {
                sol += c.qualityOfLife();
                ind += c.productivity();
                know += c.education();
                infraB += c.buildingQuality();
            }
            final int n = colonies.size();
            s.standardOfLiving = ATLCQualityMath.clamp100(sol / n);
            s.industry = ATLCQualityMath.clamp100(ind / n);
            s.knowledge = ATLCQualityMath.clamp100(100.0 * (know / n) / EDUCATION_FULL_AT);
            s.infrastructure = ATLCQualityMath
                    .clamp100(W_BUILDING_INFRA * (infraB / n) + W_REACH_INFRA * reachScore(n));
            return s;
        }
        double sol = 0;
        double ind = 0;
        double know = 0;
        double infraB = 0;
        for (final ATLCColonyStatus c : colonies) {
            final double w = c.population();
            sol += c.qualityOfLife() * w;
            ind += c.productivity() * w;
            know += c.education() * w;
            infraB += c.buildingQuality() * w;
        }
        s.standardOfLiving = ATLCQualityMath.clamp100(sol / totalPop);
        s.industry = ATLCQualityMath.clamp100(ind / totalPop);
        s.knowledge = ATLCQualityMath.clamp100(100.0 * (know / totalPop) / EDUCATION_FULL_AT);
        s.infrastructure = ATLCQualityMath
                .clamp100(W_BUILDING_INFRA * (infraB / totalPop) + W_REACH_INFRA * reachScore(s.reach));
        for (final ATLCColonyStatus c : colonies) {
            s.totalPopulation += c.population();
        }
        return s;
    }

    private static double reachScore(final int colonyCount) {
        return Math.min(100.0, 100.0 * colonyCount / REACH_FULL);
    }

    public double standardOfLiving() {
        return standardOfLiving;
    }

    public double industry() {
        return industry;
    }

    public double knowledge() {
        return knowledge;
    }

    public double infrastructure() {
        return infrastructure;
    }

    /** Colony count (other-planet colonies ride the same counter later). */
    public int reach() {
        return reach;
    }

    public int totalPopulation() {
        return totalPopulation;
    }

    /** Legibility string (educational pillar) — nation status in one line. */
    public String describe() {
        return String.format(
                "standardOfLiving=%.1f industry=%.1f knowledge=%.1f infrastructure=%.1f reach=%d pop=%d",
                standardOfLiving, industry, knowledge, infrastructure, reach, totalPopulation);
    }

    // ---- persistence (explicit NBT, same pattern as ATLCCitizenStats) ----

    public void writeToNBT(final CompoundTag tag) {
        tag.putDouble(NBT_STANDARD_OF_LIVING, standardOfLiving);
        tag.putDouble(NBT_INDUSTRY, industry);
        tag.putDouble(NBT_KNOWLEDGE, knowledge);
        tag.putDouble(NBT_INFRASTRUCTURE, infrastructure);
        tag.putInt(NBT_REACH, reach);
        tag.putInt(NBT_TOTAL_POPULATION, totalPopulation);
    }

    public static ATLCNationStatus readFromNBT(final CompoundTag tag) {
        final ATLCNationStatus s = new ATLCNationStatus();
        s.standardOfLiving = ATLCQualityMath.clamp100(tag.getDouble(NBT_STANDARD_OF_LIVING));
        s.industry = ATLCQualityMath.clamp100(tag.getDouble(NBT_INDUSTRY));
        s.knowledge = ATLCQualityMath.clamp100(tag.getDouble(NBT_KNOWLEDGE));
        s.infrastructure = ATLCQualityMath.clamp100(tag.getDouble(NBT_INFRASTRUCTURE));
        s.reach = tag.getInt(NBT_REACH);
        s.totalPopulation = tag.getInt(NBT_TOTAL_POPULATION);
        return s;
    }
}
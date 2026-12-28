package com.allthechoices.core.quality;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The wear engine (Phase 3A, DEC-041): daily decay of a room's condition, at a rate
 * set by build quality. Pure — no Minecraft, no world access; the cascade is
 * condition -> room quality -> housing satisfaction -> colony status via the EXISTING
 * engines ({@link ATLCRoomInstance#quality} + {@link ATLCInfluenceEngine}).
 *
 * <p>Decay rate = {@link ATLCQualityMath#wearPerDay}: base wear scaled by resilience,
 * where resilience blends the average batch quality of the wall materials with their
 * thickness-weighted durability. Apprentice batch + rotting wood -> fast decay;
 * master batch + stone/concrete -> lasts for generations.
 *
 * <p>Daily cadence only (perf budget §7): {@code advanceDay}/{@code advanceDays} are
 * called once per game day by the driver (lab / yard / future production loop) —
 * never per tick. The seeded helpers ({@link #shouldBlockBeMissing},
 * {@link #blockJitter}) are pure so the visual layer (Wear Yard) and the lab prove
 * the SAME deterministic behavior.
 */
public final class ATLCWearEngine {

    /** Batch quality assumed when a room carries no batch data (neutral; Phase 1/2 rooms decay "standard"). */
    public static final double BATCH_QUALITY_WHEN_UNKNOWN = 50.0;
    /** Default exposure multiplier; seasons/weather (DEC-020) will scale this later — hook only in 3A. */
    public static final double EXPOSURE_DEFAULT = 1.0;
    /** Fraction of blocks that pop out at visual tier 3 (crumbling) / tier 4 (ruined). */
    public static final double MISSING_FRACTION_TIER3 = 0.25;
    public static final double MISSING_FRACTION_TIER4 = 0.55;

    private ATLCWearEngine() {
    }

    /** Thickness-weighted average durability of the room's wall materials (from the catalog). */
    public static double wallDurability(final ATLCRoomInstance room, final ATLCCatalogs catalogs) {
        double sum = 0;
        double thickness = 0;
        for (final ATLCRoomInstance.WallLayer layer : room.wallLayers()) {
            final ATLCMaterial material = catalogs.material(layer.materialId());
            sum += material.durability() * layer.thickness();
            thickness += layer.thickness();
        }
        return thickness <= 0 ? ATLCMaterial.DURABILITY_DEFAULT : sum / thickness;
    }

    /** Batch quality for the wear formula: the room's average batch, or neutral when unknown. */
    public static double batchForWear(final ATLCRoomInstance room) {
        final Double batch = room.avgBatchQuality();
        return batch == null ? BATCH_QUALITY_WHEN_UNKNOWN : batch;
    }

    /** Condition points this room loses per in-game day (build-quality driven). */
    public static double wearPerDay(final ATLCRoomInstance room, final ATLCCatalogs catalogs) {
        return ATLCQualityMath.wearPerDay(batchForWear(room), wallDurability(room, catalogs));
    }

    /** Advance one room one day (exposure 1.0). Mutates the room's condition. */
    public static void advanceDay(final ATLCRoomInstance room, final ATLCCatalogs catalogs) {
        advanceDays(room, catalogs, 1);
    }

    /** Advance one room N days (exposure 1.0). Mutates the room's condition. */
    public static void advanceDays(final ATLCRoomInstance room, final ATLCCatalogs catalogs, final int days) {
        advanceDays(room, catalogs, days, EXPOSURE_DEFAULT);
    }

    /** Advance one room N days at an exposure multiplier (seasons hook; 3A stays 1.0). */
    public static void advanceDays(final ATLCRoomInstance room, final ATLCCatalogs catalogs,
            final int days, final double exposureMultiplier) {
        final double wear = wearPerDay(room, catalogs) * Math.max(0.0, exposureMultiplier);
        room.withCondition(room.condition() - wear * Math.max(0, days));
    }

    /**
     * Pure condition simulation (no room object): starting condition decayed by N days.
     * Used by the Wear Yard (fixtures from catalog data) and the lab.
     */
    public static double simulateCondition(final double startCondition, final double batchQuality,
            final double materialDurability, final int days, final double exposureMultiplier) {
        final double wear = ATLCQualityMath.wearPerDay(batchQuality, materialDurability)
                * Math.max(0.0, exposureMultiplier) * Math.max(0, days);
        return Math.max(0.0, startCondition - wear);
    }

    /**
     * SplitMix64 finalizer — decorrelates nearby seeds before they reach
     * {@code java.util.Random}. Verified empirically (Phase 3A lab): Raw
     * {@code new Random(seed*31 + index)} for consecutive indices returns nearly
     * IDENTICAL first outputs (~0.083 for 15 in a row), which made wall jitter uniform
     * and pop-outs all-or-nothing (15/15 or 0/15 blocks) instead of scattered.
     * SplitMix64 restores the intended scatter (8/15 missing at p=0.55, etc.).
     */
    private static long mixSeed(final long z) {
        long m = z + 0x9E3779B97F4A7C15L;
        m = (m ^ (m >>> 30)) * 0xBF58476D1CE4E5B9L;
        m = (m ^ (m >>> 27)) * 0x94D049BB133111EBL;
        return m ^ (m >>> 31);
    }

    /** Deterministic, decorrelated RNG for one wall block (same seed + index = same stream). */
    private static Random randomFor(final long seed, final int index) {
        return new Random(mixSeed(seed * 31L + index));
    }

    /**
     * Deterministic per-block wear jitter (±maxJitter condition points) so a wall's
     * blocks weather unevenly instead of uniformly. Same seed + index = same jitter.
     */
    public static double blockJitter(final long seed, final int index, final double maxJitter) {
        return (randomFor(seed, index).nextDouble() * 2.0 - 1.0) * maxJitter;
    }

    /**
     * Whether block {@code index} of a wall pops out (becomes air) at visual tier:
     * tier < 3 never pops; tier 3 pops {@link #MISSING_FRACTION_TIER3} of blocks;
     * tier 4 pops {@link #MISSING_FRACTION_TIER4}. Deterministic (seeded).
     */
    public static boolean shouldBlockBeMissing(final long seed, final int index, final int tier) {
        if (tier < 3) {
            return false;
        }
        final double fraction = tier == 3 ? MISSING_FRACTION_TIER3 : MISSING_FRACTION_TIER4;
        return randomFor(seed, index).nextDouble() < fraction;
    }

    /** Deterministic list of popped-out block indices for a uniform-tier wall (lab-friendly). */
    public static List<Integer> missingBlocks(final long seed, final int blockCount, final int tier) {
        final List<Integer> missing = new ArrayList<>();
        for (int i = 0; i < blockCount; i++) {
            if (shouldBlockBeMissing(seed, i, tier)) {
                missing.add(i);
            }
        }
        return missing;
    }

    /**
     * Legibility string (educational pillar): why this room is decaying and how fast.
     * Example: "Worn 53/100: Apprentice batch + Oak Planks (~0.39 condition/day) — repair recommended".
     */
    public static String describe(final ATLCRoomInstance room, final ATLCCatalogs catalogs) {
        final double wear = wearPerDay(room, catalogs);
        final Double batch = room.avgBatchQuality();
        final String batchName = batch == null ? "unmeasured" : ATLCBatchQuality.tierName(batch);
        final String materialName = dominantMaterialDisplay(room, catalogs);
        return String.format("Worn %.0f/100: %s batch + %s (~%.2f condition/day) — repair recommended",
                room.condition(), batchName, materialName, wear);
    }

    /** Display name of the thickest wall layer (the wall "is" its dominant material). */
    private static String dominantMaterialDisplay(final ATLCRoomInstance room, final ATLCCatalogs catalogs) {
        ATLCRoomInstance.WallLayer dominant = null;
        for (final ATLCRoomInstance.WallLayer layer : room.wallLayers()) {
            if (dominant == null || layer.thickness() > dominant.thickness()) {
                dominant = layer;
            }
        }
        return dominant == null ? "mixed" : catalogs.material(dominant.materialId()).display();
    }
}
package com.allthechoices.core.bridge;

import com.allthechoices.core.quality.ATLCCitizenStats;
import com.allthechoices.core.quality.ATLCQualityMath;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.entity.citizen.happiness.IHappinessModifier;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

/**
 * The Phase 1b bridge (docs/07_PHASE_SPECS/phase1b_live_citizen_bridge.md): turns
 * ATLC housing quality into a MineColonies engine happiness modifier.
 *
 * <p>The engine aggregates modifiers as
 * {@code happiness = min(10, 10 * (sum factor*weight / sum weight) * (1 + research))}
 * (bytecode-verified, 1.21.1 jar). Two engine quirks shape the mapping:
 * <ul>
 *   <li>a factor of EXACTLY 1.0 is treated as neutral and skipped — an all-neutral
 *       handler then computes 0/0 = NaN;</li>
 *   <li>happiness is capped at {@code HappinessConstants.MAX_HAPPINESS} = 10.</li>
 * </ul>
 * So {@link #factorFor} maps housing satisfaction (0-100) into (0.05, 0.95) —
 * never exactly 1.0 (no NaN trap), never near the cap (full quality range stays
 * readable: 0 -> 0.5 happiness, 100 -> 9.5).
 *
 * <p><b>Derived-state design.</b> The source of truth is the {@link ATLCCitizenStats}
 * block this modifier is constructed with; the modifier is a thin bridge the engine
 * reads. The engine's own save/load only rebuilds modifiers whose id is in its fixed
 * {@code VALID_HAPPINESS_MODIFIERS} set (15 engine ids, not extensible) — unknown ids
 * are silently dropped on load. Persistence of ATLC state across save/load is
 * therefore Phase 2's job (re-attach the modifier from persistent stats); this class
 * persists its own state in the engine's tag conventions ({@code id}/{@code weight}
 * keys, like {@code AbstractHappinessModifier}) so the tag is format-compatible and
 * the lab's round-trip kill criterion is provable at the modifier level.
 *
 * <p>Lifetime facts (bytecode-verified): {@code addModifier} invalidates the
 * happiness cache; {@code processDailyHappiness}/{@code resetModifier} only touch
 * time-based modifiers — this one survives daily processing untouched.
 */
public final class ATLCHousingHappinessModifier implements IHappinessModifier {

    public static final String ID = "atlc_housing_quality";

    /** Tag keys — engine conventions (id/weight) so the tag is format-compatible. */
    public static final String NBT_ID = "id";
    public static final String NBT_WEIGHT = "weight";
    public static final String NBT_FACTOR = "factor";
    public static final String NBT_HOUSING_SAT = "housingSat";

    /**
     * Base housing weight (DEC-040, user Q1 answer): a strong, ALWAYS-PRESENT voice but
     * never as essential as food. The engine's food modifier is weight 3, the quiet
     * defaults (school/mysticalsite) are weight 1 — so 2.0 sits meaningfully above the
     * quiet defaults and clearly below food. Supersedes the earlier 1.0/3.0 proposals.
     */
    public static final double WEIGHT = 2.0;

    /** Baseline season multiplier (Phase 2): 1.0 — seasons don't exist yet (real seasons = Phase 3). */
    public static final double SEASON_BASELINE = 1.0;

    /** factor = FACTOR_BASE + FACTOR_SPAN * (housingSat / 100), strictly inside (0, 1). */
    public static final double FACTOR_BASE = 0.05;
    public static final double FACTOR_SPAN = 0.90;

    private final ATLCCitizenStats stats;
    private String id = ID;
    private double weight = WEIGHT;
    /** Season-dependent weight multiplier (DEC-040): winter up, summer down, always under food. */
    private double seasonMultiplier = SEASON_BASELINE;

    public ATLCHousingHappinessModifier(final ATLCCitizenStats stats) {
        if (stats == null) {
            throw new IllegalArgumentException("stats must not be null");
        }
        this.stats = stats;
    }

    @Override
    public String getId() {
        return id;
    }

    /** Effective weight = base weight × season multiplier (baseline 1.0 until real seasons, Phase 3). */
    @Override
    public double getWeight() {
        return weight * seasonMultiplier;
    }

    /**
     * Set the season multiplier (DEC-040). Phase 3 (Serene Seasons, DEC-020) will drive this
     * up in winter / down in summer; it must keep the effective weight below food's 3 even at
     * the winter peak, so it is clamped to a sane range here.
     */
    public void setSeasonMultiplier(final double multiplier) {
        this.seasonMultiplier = Math.max(0.0, Math.min(1.49, multiplier));
    }

    public double seasonMultiplier() {
        return seasonMultiplier;
    }

    /**
     * The citizenData argument is intentionally unused: the source of truth is the
     * stats block this modifier was constructed with (derived-state design, spec §1).
     * Phase 2 will resolve stats per-citizen via persistent attachments instead.
     */
    @Override
    public double getFactor(final ICitizenData citizenData) {
        return factorFor(stats.housingSatisfaction());
    }

    /**
     * The single mapping formula — pure, testable without Minecraft or MineColonies.
     * Clamped input, factor strictly inside (0.05, 0.95): avoids the engine's
     * exactly-1.0 neutral skip (0/0 NaN) and stays under the happiness cap.
     */
    public static double factorFor(final double housingSatisfaction) {
        final double q = ATLCQualityMath.clamp100(housingSatisfaction);
        return FACTOR_BASE + FACTOR_SPAN * (q / 100.0);
    }

    @Override
    public void write(final HolderLookup.Provider provider, final CompoundTag tag, final boolean clientSide) {
        tag.putString(NBT_ID, id);
        tag.putDouble(NBT_WEIGHT, weight);
        tag.putDouble(NBT_FACTOR, getFactor(null));
        tag.putDouble(NBT_HOUSING_SAT, stats.housingSatisfaction());
    }

    @Override
    public void read(final HolderLookup.Provider provider, final CompoundTag tag, final boolean clientSide) {
        // Missing keys = keep defaults, never crash (same rule as ATLCCitizenStats).
        final String savedId = tag.getString(NBT_ID);
        if (!savedId.isEmpty()) {
            id = savedId;
        }
        if (tag.contains(NBT_WEIGHT)) {
            weight = tag.getDouble(NBT_WEIGHT);
        }
        if (tag.contains(NBT_HOUSING_SAT)) {
            // Restoring the persisted satisfaction into the stats block makes the
            // round-trip exact: getFactor() recomputes to the pre-write value.
            stats.setHousingSatisfaction(tag.getDouble(NBT_HOUSING_SAT));
        }
    }

    /** Convenience for reports: the factor this modifier currently contributes. */
    public double currentFactor() {
        return getFactor(null);
    }
}
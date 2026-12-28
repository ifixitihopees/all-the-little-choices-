package com.allthechoices.core.item;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.allthechoices.core.quality.ATLCBatchQuality;
import com.allthechoices.core.quality.ATLCBuildingComposition;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCCitizenStats;
import com.allthechoices.core.quality.ATLCInfluenceEngine;
import com.allthechoices.core.quality.ATLCMaterial;
import com.allthechoices.core.quality.ATLCRoomInstance;
import com.mojang.logging.LogUtils;

import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Dev-only verification of Phase 2B batch quality
 * (docs/07_PHASE_SPECS/phase2_status_and_skills.md §2B, DEC-037). Runs at server start when
 * {@code batchLab=true}, on a real running server. Re-run-safe: pure computation + one
 * ItemStack round-trip in memory — no world writes, so re-running is always safe.
 *
 * <p>Prints a numbered PASS/FAIL report in the QualityLab/BridgeLab style. Kill criteria (spec §2B):
 * <ol>
 *   <li>skill -> batch: apprentice vs master (same tools/facility/era) -> different batch quality</li>
 *   <li>batch -> room: same room, master vs apprentice batch -> different room quality</li>
 *   <li>full loop: higher room quality -> higher citizen housing satisfaction after 30 days</li>
 *   <li>era gate: an era-2 material rejected at era 1, accepted at era 2 — data-only</li>
 *   <li>legibility: a batch's quality is visible (describe string — educational pillar)</li>
 * </ol>
 *
 * <p>Plus: the batch data component survives an ItemStack NBT round-trip, builder skill rises with
 * work and flows into batch quality, and Phase 1 backward compatibility (no batch = catalog default).
 *
 * <p>Vanilla NeoForge only (ItemStack data components, registries) — no MineColonies, so this lab
 * runs even in a MineColonies-less dev environment. Needs a running server for registry access
 * (ItemStack serialization).
 */
public final class ATLCBatchLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC BatchLab] ";

    private final List<String> results = new ArrayList<>();
    private int passed;
    private int failed;

    public static void run(ServerLevel level) {
        new ATLCBatchLab().execute(level);
    }

    private void execute(ServerLevel level) {
        LOGGER.info(TAG + "=== Phase 2B batch quality verification starting ===");
        try {
            ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            checkBatchFormula();
            checkSkillToBatch();
            checkStackRoundTrip(level);
            checkRoomConsumesBatch(catalogs);
            checkSkillGrowsIntoBatch();
            checkFullLoop(catalogs);
            checkEraGate(catalogs);
            checkLegibility();
            checkBackwardCompat(catalogs);
        } catch (RuntimeException e) {
            fail("lab crashed: " + e.getMessage());
            LOGGER.error(TAG + "lab crashed", e);
        }
        report();
    }

    // ---- checks ----

    /** Formula sanity: weights sum to 1.0, so perfect inputs = 100 and rough inputs = 0. */
    private void checkBatchFormula() {
        ATLCBatchQuality perfect = new ATLCBatchQuality(10, 100, 100, 100);
        ATLCBatchQuality rough = new ATLCBatchQuality(0, 0, 0, 0);
        check("batch formula: perfect inputs = 100, rough inputs = 0 (weights sum to 1.0)",
                Math.abs(perfect.quality() - 100.0) < 0.001 && Math.abs(rough.quality()) < 0.001,
                String.format("perfect=%.1f rough=%.1f", perfect.quality(), rough.quality()));
    }

    /** Kill criterion 1: skill -> batch. Apprentice vs master, same tools/facility/era. */
    private void checkSkillToBatch() {
        ATLCBatchQuality apprentice = new ATLCBatchQuality(1, 50, 50, 50);
        ATLCBatchQuality master = new ATLCBatchQuality(10, 50, 50, 50);
        check("KILL 1: skill -> batch quality (apprentice vs master, same tools/facility/era)",
                master.quality() > apprentice.quality() + 10.0,
                String.format("apprentice=%.1f vs master=%.1f (delta %.1f)",
                        apprentice.quality(), master.quality(), master.quality() - apprentice.quality()));
        LOGGER.info(TAG + "apprentice batch: " + apprentice.describe());
        LOGGER.info(TAG + "master batch:     " + master.describe());
    }

    /** The batch data component survives an ItemStack NBT round-trip (DEC-037 rule 1). */
    private void checkStackRoundTrip(ServerLevel level) {
        ItemStack stack = new ItemStack(Items.BRICKS, 1);
        stack.set(ATLCDataComponents.batchQuality(), 87.5f);
        RegistryAccess provider = level.registryAccess();
        Tag saved = stack.save(provider);
        if (!(saved instanceof CompoundTag tag)) {
            check("batch component survives ItemStack NBT round-trip", false,
                    "ItemStack.save did not return a CompoundTag: "
                            + (saved == null ? "null" : saved.getClass().getName()));
            return;
        }
        ItemStack restored = ItemStack.parseOptional(provider, tag);
        Float q = restored == null ? null : restored.get(ATLCDataComponents.batchQuality());
        check("batch component survives ItemStack NBT round-trip",
                q != null && Math.abs(q - 87.5f) < 0.001f,
                "saved+loaded batch_quality=" + q);
    }

    /** Kill criterion 2: batch -> room. Same room/catalog material, master vs apprentice batch. */
    private void checkRoomConsumesBatch(ATLCCatalogs catalogs) {
        ATLCRoomInstance masterRoom = masterBatchRoom(catalogs);
        ATLCRoomInstance apprenticeRoom = apprenticeBatchRoom(catalogs);
        double mq = masterRoom.quality(catalogs);
        double aq = apprenticeRoom.quality(catalogs);
        check("KILL 2: batch -> room quality (master vs apprentice, same catalog material)",
                mq > aq,
                String.format("master-batch room=%.1f vs apprentice-batch room=%.1f (delta %.1f)",
                        mq, aq, mq - aq));
    }

    /** Builder skill rises with work (influence-engine hook) and flows into batch quality. */
    private void checkSkillGrowsIntoBatch() {
        ATLCCitizenStats builder = new ATLCCitizenStats();
        for (int day = 0; day < 30; day++) {
            ATLCInfluenceEngine.advanceDay(builder, new ATLCInfluenceEngine.DailyInputs(
                    50, 0, 60, 10, 40, ATLCCitizenStats.SKILL_BRICKLAYING));
        }
        double xp = builder.skillXp(ATLCCitizenStats.SKILL_BRICKLAYING);
        int level = ATLCCitizenStats.skillLevel(xp);
        ATLCBatchQuality early = new ATLCBatchQuality(0, 50, 50, 50);
        ATLCBatchQuality late = new ATLCBatchQuality(level, 50, 50, 50);
        check("builder skill rises with work and flows into batch quality",
                level > 0 && late.quality() > early.quality(),
                String.format("30d bricklaying: xp=%.0f -> L%d, batch %.1f -> %.1f",
                        xp, level, early.quality(), late.quality()));
    }

    /** Kill criterion 3: the full loop — labor -> materials -> housing -> citizens, in one proof. */
    private void checkFullLoop(ATLCCatalogs catalogs) {
        ATLCBuildingComposition masterHome =
                new ATLCBuildingComposition("master_home", 4000).addRoom(masterBatchRoom(catalogs));
        ATLCBuildingComposition apprenticeHome =
                new ATLCBuildingComposition("apprentice_home", 4000).addRoom(apprenticeBatchRoom(catalogs));
        ATLCCitizenStats masterCitizen = new ATLCCitizenStats();
        ATLCCitizenStats apprenticeCitizen = new ATLCCitizenStats();
        for (int day = 0; day < 30; day++) {
            ATLCInfluenceEngine.advanceDay(masterCitizen, new ATLCInfluenceEngine.DailyInputs(
                    masterHome.qualityIndex(catalogs), 0, 60, 10));
            ATLCInfluenceEngine.advanceDay(apprenticeCitizen, new ATLCInfluenceEngine.DailyInputs(
                    apprenticeHome.qualityIndex(catalogs), 0, 60, 10));
        }
        check("KILL 3: full loop labor->materials->housing->citizens (master-batch housing satisfaction higher)",
                masterCitizen.housingSatisfaction() > apprenticeCitizen.housingSatisfaction(),
                String.format("master=%.1f vs apprentice=%.1f (room q %.1f vs %.1f) after 30d",
                        masterCitizen.housingSatisfaction(), apprenticeCitizen.housingSatisfaction(),
                        masterHome.qualityIndex(catalogs), apprenticeHome.qualityIndex(catalogs)));
    }

    /** Kill criterion 4: era gate — insulation_board (era_min 2) rejected at era 1, accepted at era 2. */
    private void checkEraGate(ATLCCatalogs catalogs) {
        boolean rejectedAtEra1 = false;
        String eraError = "";
        try {
            catalogs.material("atlc:insulation_board", 1);
        } catch (IllegalArgumentException e) {
            rejectedAtEra1 = true;
            eraError = e.getMessage();
        }
        ATLCMaterial acceptedAtEra2 = null;
        try {
            acceptedAtEra2 = catalogs.material("atlc:insulation_board", 2);
        } catch (IllegalArgumentException e) {
            // era 2 should accept it; if not, the check below fails readably
        }
        check("KILL 4: era gate — insulation_board (era_min 2) rejected at era 1, accepted at era 2",
                rejectedAtEra1 && acceptedAtEra2 != null && acceptedAtEra2.eraMin() == 2,
                "era1 rejected=" + rejectedAtEra1
                        + (eraError.isEmpty() ? "" : " (\"" + eraError + "\")")
                        + ", era2 accepted=" + (acceptedAtEra2 != null));
    }

    /** Kill criterion 5: legibility — a batch's quality is visible (describe string). */
    private void checkLegibility() {
        ATLCBatchQuality batch = new ATLCBatchQuality(10, 80, 70, 60);
        String desc = batch.describe();
        check("KILL 5: batch quality is legible (describe string — educational pillar)",
                desc != null && desc.contains(ATLCBatchQuality.tierName(batch.quality())) && desc.contains("skill"),
                desc);
        LOGGER.info(TAG + "legible batch: " + desc);
    }

    /** Phase 1 backward compatibility: no batch data = catalog default (room quality unadjusted). */
    private void checkBackwardCompat(ATLCCatalogs catalogs) {
        ATLCRoomInstance plainRoom = new ATLCRoomInstance(catalogs.roomType("atlc:bedroom"), 70, 36)
                .withWallLayer("atlc:oak_planks", 1);
        check("backward compat: room without batch data has null avgBatchQuality (phase 1 unchanged)",
                plainRoom.avgBatchQuality() == null,
                "avgBatchQuality=" + plainRoom.avgBatchQuality());
    }

    // ---- fixtures (pure catalog data — the rooms a player/designer would make) ----

    /** A bedroom whose walls are master-batch (90/100) oak planks. */
    private ATLCRoomInstance masterBatchRoom(ATLCCatalogs catalogs) {
        return new ATLCRoomInstance(catalogs.roomType("atlc:bedroom"), 70, 36)
                .withWallLayer("atlc:oak_planks", 1, 90.0);
    }

    /** The same bedroom, but its walls are apprentice-batch (20/100) oak planks. */
    private ATLCRoomInstance apprenticeBatchRoom(ATLCCatalogs catalogs) {
        return new ATLCRoomInstance(catalogs.roomType("atlc:bedroom"), 70, 36)
                .withWallLayer("atlc:oak_planks", 1, 20.0);
    }

    // ---- report ----

    private void check(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        results.add((ok ? "PASS" : "FAIL") + " | " + name + " | " + detail);
        LOGGER.info(TAG + (ok ? "PASS" : "FAIL") + " | " + name + " | " + detail);
    }

    private void fail(String name) {
        failed++;
        results.add("FAIL | " + name);
    }

    private void report() {
        LOGGER.info(TAG + "---------------------------------------------");
        for (String line : results) {
            LOGGER.info(TAG + line);
        }
        LOGGER.info(TAG + "BATCH QUALITY: " + (failed == 0 ? "PASS" : "FAIL")
                + " (" + passed + "/" + (passed + failed) + " checks passed)");
        LOGGER.info(TAG + "=== Phase 2B batch quality verification complete ===");
    }

    private ATLCBatchLab() {
    }
}
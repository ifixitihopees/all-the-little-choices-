package com.allthechoices.core.item;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.allthechoices.core.Config;
import com.allthechoices.core.building.ATLCWearBlocks;
import com.allthechoices.core.building.ATLCWearWall;
import com.allthechoices.core.building.ATLCWearYard;
import com.allthechoices.core.quality.ATLCBatchQuality;
import com.allthechoices.core.quality.ATLCBuildingComposition;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCCitizenStats;
import com.allthechoices.core.quality.ATLCInfluenceEngine;
import com.allthechoices.core.quality.ATLCMaterial;
import com.allthechoices.core.quality.ATLCQualityMath;
import com.allthechoices.core.quality.ATLCRoomInstance;
import com.allthechoices.core.quality.ATLCRoomWear;
import com.allthechoices.core.quality.ATLCWearEngine;
import com.allthechoices.core.status.ATLCColonyStatus;
import com.allthechoices.core.status.ATLCStatusStore;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Dev-only verification of Phase 3A degradation
 * (docs/07_PHASE_SPECS/phase3a_degradation.md, DEC-041). Runs at server start when
 * {@code wearLab=true}, on a real running server. Re-run-safe: pure computation + an
 * in-memory NBT round-trip + READ-ONLY world queries (the yard builder owns all writes).
 *
 * <p>Prints a numbered PASS/FAIL report in the BatchLab style. Kill criteria (spec §Kill
 * criteria):
 * <ol>
 *   <li>KILL 1: quality -> decay rate — apprentice vs master oak, 100d, Δ ≥ 25 condition</li>
 *   <li>KILL 2: materials matter — same batch, oak vs stone, 100d, Δ ≥ 15 condition</li>
 *   <li>KILL 3: condition -> people — worn room: quality, housing satisfaction AND colony
 *       quality-of-life all lower, via the EXISTING influence engine + status cascade</li>
 *   <li>KILL 4: persistence — room wear survives ledger NBT round-trip exactly; a schema-v1
 *       save with no rooms section loads clean (condition 100 default)</li>
 *   <li>KILL 5: legibility — the describe string says what is decaying, why, and how fast</li>
 *   <li>KILL 6: visual wear is REAL — tier boundaries, full crumble reachable + seeded
 *       pop-out determinism, and the in-world Wear Yard's blockstates match the model
 *       block-for-block (6c reads the yard back from the world)</li>
 * </ol>
 *
 * <p>Plus: the wear formula's endpoints and Phase 1/2 backward compatibility (new room =
 * condition 100 = quality unchanged; catalog durability values; 6-arg ctor default).
 *
 * <p>Vanilla NeoForge only — no MineColonies, so this lab runs even in a MineColonies-less
 * dev environment (DEC-013). Needs a running server for world reads (kill 6c).
 */
public final class ATLCWearLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC WearLab] ";

    /** Days used by the decay-rate kills (both builds survive the run; separation is the proof). */
    private static final int DECAY_PROOF_DAYS = 100;
    private static final int PEOPLE_PROOF_DAYS = 30;

    private final List<String> results = new ArrayList<>();
    private int passed;
    private int failed;

    public static void run(final ServerLevel level) {
        new ATLCWearLab().execute(level);
    }

    private void execute(final ServerLevel level) {
        LOGGER.info(TAG + "=== Phase 3A wear verification starting ===");
        try {
            final ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            checkWearFormula();
            checkQualityToDecay(catalogs);
            checkMaterialsMatter(catalogs);
            checkConditionToPeople(catalogs);
            checkPersistence();
            checkLegibility(catalogs);
            checkTierBoundaries();
            checkFullCrumbleAndDeterminism();
            checkInWorldYard(level);
            checkBackwardCompat(catalogs);
        } catch (final RuntimeException e) {
            fail("lab crashed: " + e.getMessage());
            LOGGER.error(TAG + "lab crashed", e);
        }
        report();
    }

    // ---- checks ----

    /** Formula endpoints: the worst possible build loses 1.0 condition/day; a perfect one loses nothing. */
    private void checkWearFormula() {
        final double worst = ATLCQualityMath.wearPerDay(0, 0);
        final double best = ATLCQualityMath.wearPerDay(100, 100);
        check("wear formula: worst build (batch 0, durability 0) = 1.0/day, perfect build = 0.0/day",
                Math.abs(worst - 1.0) < 1e-9 && Math.abs(best) < 1e-9,
                String.format("worst=%.3f best=%.3f", worst, best));
    }

    /** KILL 1: quality -> decay rate. Same oak design, apprentice batch (20) vs master batch (90). */
    private void checkQualityToDecay(final ATLCCatalogs catalogs) {
        final ATLCRoomInstance apprenticeOak = roomWithBatch(catalogs, "atlc:oak_planks", 20.0);
        final ATLCRoomInstance masterOak = roomWithBatch(catalogs, "atlc:oak_planks", 90.0);
        ATLCWearEngine.advanceDays(apprenticeOak, catalogs, DECAY_PROOF_DAYS);
        ATLCWearEngine.advanceDays(masterOak, catalogs, DECAY_PROOF_DAYS);
        // Positive delta = the master build ended the run in better condition.
        final double delta = masterOak.condition() - apprenticeOak.condition();
        check("KILL 1: quality -> decay rate (master ends better than apprentice, oak walls, " + DECAY_PROOF_DAYS + "d)",
                delta >= 25.0,
                String.format("master condition %.1f vs apprentice %.1f (delta %.1f, target >= 25)",
                        masterOak.condition(), apprenticeOak.condition(), delta));
        LOGGER.info(TAG + "after " + DECAY_PROOF_DAYS + "d: " + apprenticeOak + " vs " + masterOak);
    }

    /** KILL 2: materials matter. Same batch quality (50), rotting oak vs enduring stone. */
    private void checkMaterialsMatter(final ATLCCatalogs catalogs) {
        final ATLCRoomInstance oak = roomWithBatch(catalogs, "atlc:oak_planks", 50.0);
        final ATLCRoomInstance stone = roomWithBatch(catalogs, "atlc:stone_bricks", 50.0);
        ATLCWearEngine.advanceDays(oak, catalogs, DECAY_PROOF_DAYS);
        ATLCWearEngine.advanceDays(stone, catalogs, DECAY_PROOF_DAYS);
        // Positive delta = the durable material ended the run in better condition.
        final double delta = stone.condition() - oak.condition();
        check("KILL 2: materials matter (stone ends better than oak, same batch 50, " + DECAY_PROOF_DAYS + "d)",
                delta >= 15.0,
                String.format("stone condition %.1f vs oak %.1f (delta %.1f, target >= 15)",
                        stone.condition(), oak.condition(), delta));
    }

    /**
     * KILL 3: condition -> people. A master oak room worn by 100 days scores worse than a
     * new one; identical citizens living in each, 30 days later, show it at EVERY rung:
     * building quality index, housing satisfaction, and colony quality-of-life.
     */
    private void checkConditionToPeople(final ATLCCatalogs catalogs) {
        final ATLCRoomInstance newRoom = roomWithBatch(catalogs, "atlc:oak_planks", 90.0);
        final ATLCRoomInstance wornRoom = roomWithBatch(catalogs, "atlc:oak_planks", 90.0);
        ATLCWearEngine.advanceDays(wornRoom, catalogs, DECAY_PROOF_DAYS);
        final double newQ = new ATLCBuildingComposition("wear_new", 4000).addRoom(newRoom).qualityIndex(catalogs);
        final double wornQ = new ATLCBuildingComposition("wear_worn", 4000).addRoom(wornRoom).qualityIndex(catalogs);

        final ATLCCitizenStats newCitizen = new ATLCCitizenStats();
        final ATLCCitizenStats wornCitizen = new ATLCCitizenStats();
        for (int day = 0; day < PEOPLE_PROOF_DAYS; day++) {
            ATLCInfluenceEngine.advanceDay(newCitizen,
                    new ATLCInfluenceEngine.DailyInputs(newQ, 0, 60, 10));
            ATLCInfluenceEngine.advanceDay(wornCitizen,
                    new ATLCInfluenceEngine.DailyInputs(wornQ, 0, 60, 10));
        }
        final ATLCColonyStatus newColony = ATLCColonyStatus.aggregate(List.of(newCitizen), 1, newQ);
        final ATLCColonyStatus wornColony = ATLCColonyStatus.aggregate(List.of(wornCitizen), 1, wornQ);

        final boolean monotonic = wornQ < newQ
                && wornCitizen.housingSatisfaction() < newCitizen.housingSatisfaction()
                && wornColony.qualityOfLife() < newColony.qualityOfLife();
        check("KILL 3: condition -> people (worn room: building quality, housing satisfaction, "
                + "quality-of-life ALL lower than new, after " + PEOPLE_PROOF_DAYS + "d)",
                monotonic,
                String.format("roomQ worn %.1f < new %.1f; housing worn %.1f < new %.1f; "
                                + "qualityOfLife worn %.1f < new %.1f (oak condition %.1f vs %.1f)",
                        wornQ, newQ, wornCitizen.housingSatisfaction(), newCitizen.housingSatisfaction(),
                        wornColony.qualityOfLife(), newColony.qualityOfLife(),
                        wornRoom.condition(), newRoom.condition()));
    }

    /** KILL 4: persistence. Room wear survives the ledger NBT round-trip exactly; a v1 save loads clean. */
    private void checkPersistence() {
        final ATLCStatusStore store = new ATLCStatusStore();
        store.putRoomWear(new ATLCRoomWear("ATLC-Wear-Test-1", 53.5, 20.0, 25.0));
        store.putRoomWear(new ATLCRoomWear("ATLC-Wear-Test-2", 86.5, null, 65.0));
        final CompoundTag tag = new CompoundTag();
        store.writeToNBT(tag);
        final ATLCStatusStore loaded = ATLCStatusStore.readFromNBT(tag);
        final ATLCRoomWear w1 = loaded.getRoomWear("ATLC-Wear-Test-1");
        final ATLCRoomWear w2 = loaded.getRoomWear("ATLC-Wear-Test-2");
        final boolean roundTrip = w1 != null && w1.condition() == 53.5 && Double.valueOf(20.0).equals(w1.avgBatchQuality())
                && w1.durabilitySnapshot() == 25.0
                && w2 != null && w2.condition() == 86.5 && w2.avgBatchQuality() == null && w2.durabilitySnapshot() == 65.0
                && loaded.roomWearCount() == 2;

        // A Phase 2A-shaped save: schema v1, no "rooms" section at all.
        final CompoundTag v1 = new CompoundTag();
        v1.putInt(ATLCStatusStore.NBT_SCHEMA, 1);
        v1.put(ATLCStatusStore.NBT_COLONIES, new ListTag());
        v1.put(ATLCStatusStore.NBT_NATION, new CompoundTag());
        v1.put(ATLCStatusStore.NBT_CITIZENS, new ListTag());
        final ATLCStatusStore v1Loaded = ATLCStatusStore.readFromNBT(v1);
        final boolean v1Ok = v1Loaded.roomWearCount() == 0;

        check("KILL 4: persistence — room wear survives ledger NBT round-trip exactly; "
                + "v1 save (no rooms section) loads clean",
                roundTrip && v1Ok,
                String.format("round-trip exact=%s (w1 batch=%.1f dur=%.0f; w2 batch=%s dur=%.0f), "
                                + "v1 loaded rooms=%d",
                        roundTrip,
                        w1 == null ? -1 : w1.avgBatchQuality(), w1 == null ? -1 : w1.durabilitySnapshot(),
                        w2 == null ? "null" : String.valueOf(w2.avgBatchQuality()),
                        w2 == null ? -1 : w2.durabilitySnapshot(),
                        v1Loaded.roomWearCount()));
    }

    /** KILL 5: legibility — the describe string says what is decaying, why, and how fast. */
    private void checkLegibility(final ATLCCatalogs catalogs) {
        final ATLCRoomInstance worn = roomWithBatch(catalogs, "atlc:oak_planks", 20.0).withCondition(53.5);
        final String desc = ATLCWearEngine.describe(worn, catalogs);
        check("KILL 5: legibility — describe names the state, the batch tier, and the rate (educational pillar)",
                desc != null && desc.contains("Worn") && desc.contains("/day")
                        && desc.contains(ATLCBatchQuality.tierName(20.0)),
                desc);
        LOGGER.info(TAG + "legible wear: " + desc);
    }

    /** KILL 6a: visual tier boundaries (the knob the blockstate renders). */
    private void checkTierBoundaries() {
        final boolean ok = ATLCQualityMath.conditionTier(100) == 0 && ATLCQualityMath.conditionTier(80) == 0
                && ATLCQualityMath.conditionTier(79.9) == 1 && ATLCQualityMath.conditionTier(60) == 1
                && ATLCQualityMath.conditionTier(40) == 2 && ATLCQualityMath.conditionTier(20) == 3
                && ATLCQualityMath.conditionTier(19.9) == 4 && ATLCQualityMath.conditionTier(0) == 4;
        check("KILL 6a: condition tiers — 100/80->0, 79.9/60->1, 40->2, 20->3, 19.9/0->4",
                ok,
                String.format("tiers: 100=%d 80=%d 79.9=%d 60=%d 40=%d 20=%d 19.9=%d 0=%d",
                        ATLCQualityMath.conditionTier(100), ATLCQualityMath.conditionTier(80),
                        ATLCQualityMath.conditionTier(79.9), ATLCQualityMath.conditionTier(60),
                        ATLCQualityMath.conditionTier(40), ATLCQualityMath.conditionTier(20),
                        ATLCQualityMath.conditionTier(19.9), ATLCQualityMath.conditionTier(0)));
    }

    /**
     * KILL 6b: the full crumble is reachable and deterministic — an apprentice oak room
     * aged past ruin reaches tier 4 with seeded pop-outs; the master stone wall at the
     * default yard age stays pristine; pop-outs are seeded (same seed = same list) and
     * strictly grow with tier.
     */
    private void checkFullCrumbleAndDeterminism() {
        final double oakRuin = ATLCWearEngine.simulateCondition(100, 20, 25, 130, 1.0);
        final int ruinTier = ATLCQualityMath.conditionTier(oakRuin);
        final List<Integer> ruinMissing = ATLCWearEngine.missingBlocks(999L, 15, 4);
        final double stone60 = ATLCWearEngine.simulateCondition(100, 90, 65, 60, 1.0);
        final int stoneTier = ATLCQualityMath.conditionTier(stone60);

        final List<Integer> a = ATLCWearEngine.missingBlocks(12345L, 15, 3);
        final List<Integer> b = ATLCWearEngine.missingBlocks(12345L, 15, 3);
        final boolean deterministic = a.equals(b);
        final boolean tierOrder = ATLCWearEngine.missingBlocks(12345L, 15, 2).isEmpty()
                && ruinMissing.size() >= ATLCWearEngine.missingBlocks(12345L, 15, 3).size();
        // Distribution regression (Phase 3A bug #1): java.util.Random with CONSECUTIVE seeds
        // returns nearly identical first outputs, which made pop-outs all-or-nothing. Over a
        // 60-block wall the counts must land near their expectations (15 @ p=0.25, 33 @ p=0.55)
        // — the old correlated code scored 0 or 60 here and fails this band.
        final int dist3 = ATLCWearEngine.missingBlocks(999L, 60, 3).size();
        final int dist4 = ATLCWearEngine.missingBlocks(999L, 60, 4).size();
        final boolean distributed = dist3 >= 7 && dist3 <= 24 && dist4 >= 22 && dist4 <= 44;

        check("KILL 6b: full crumble reachable + seeded determinism + SCATTERED pop-outs "
                + "(oak 130d -> tier 4; stone 60d -> tier <= 1; same seed = same pop-outs; "
                + "60-block counts near expectation, not all-or-nothing)",
                ruinTier == 4 && !ruinMissing.isEmpty() && stoneTier <= 1 && deterministic && tierOrder
                        && distributed,
                String.format("oak 130d condition %.1f -> tier %d (%d/15 missing); stone 60d condition %.1f "
                                + "-> tier %d; deterministic=%s; tier2 empty=%s, tier4(%d) >= tier3(%d); "
                                + "60-block scatter: tier3=%d (exp ~15), tier4=%d (exp ~33)",
                        oakRuin, ruinTier, ruinMissing.size(), stone60, stoneTier, deterministic,
                        ATLCWearEngine.missingBlocks(12345L, 15, 2).isEmpty(),
                        ruinMissing.size(), ATLCWearEngine.missingBlocks(12345L, 15, 3).size(),
                        dist3, dist4));
    }

    /**
     * KILL 6c: the in-world Wear Yard matches the model — every wall block's blockstate
     * (material + condition tier, or AIR where the model says it popped out) is recomputed
     * independently from the pure wear engine and compared against what the world holds.
     * Read-only: the yard builder owns all writes.
     */
    private void checkInWorldYard(final ServerLevel level) {
        if (!Config.WEAR_YARD.get()) {
            LOGGER.info(TAG + "KILL 6c: wearYard config disabled — in-world check skipped");
            return;
        }
        if (!ATLCWearYard.isBuilt()) {
            check("KILL 6c: in-world Wear Yard matches the wear model", false,
                    "yard was not built at server start (see [ATLC WearYard] log lines)");
            return;
        }
        final BlockPos origin = ATLCWearYard.origin(level);
        final int mismatchesOak = checkWall(level, origin, ATLCWearYard.OAK_X_OFFSET,
                ATLCWearWall.WearMaterial.OAK, ATLCWearYard.oakBaseCondition(), ATLCWearYard.OAK_SEED);
        final int mismatchesStone = checkWall(level, origin, ATLCWearYard.STONE_X_OFFSET,
                ATLCWearWall.WearMaterial.STONE, ATLCWearYard.stoneBaseCondition(), ATLCWearYard.STONE_SEED);
        final int mismatches = mismatchesOak + mismatchesStone;
        check("KILL 6c: in-world Wear Yard matches the wear model (every blockstate == computed tier)",
                mismatches == 0,
                String.format("age %dd: oak condition %.1f (tier %d) mismatches %d; stone condition %.1f "
                                + "(tier %d) mismatches %d — of %d blocks each",
                        ATLCWearYard.currentAge(),
                        ATLCWearYard.oakBaseCondition(), ATLCQualityMath.conditionTier(ATLCWearYard.oakBaseCondition()),
                        mismatchesOak,
                        ATLCWearYard.stoneBaseCondition(), ATLCQualityMath.conditionTier(ATLCWearYard.stoneBaseCondition()),
                        mismatchesStone, ATLCWearYard.WALL_BLOCKS));
    }

    /** Recompute one wall's expected blockstates from the pure model; count world mismatches. */
    private int checkWall(final ServerLevel level, final BlockPos origin, final int xOffset,
            final ATLCWearWall.WearMaterial material, final double baseCondition, final long wallSeed) {
        final ATLCWearWall block = ATLCWearBlocks.WEAR_WALL.get();
        int mismatches = 0;
        for (int y = 0; y < ATLCWearYard.WALL_HEIGHT; y++) {
            for (int x = 0; x < ATLCWearYard.WALL_WIDTH; x++) {
                final int index = y * ATLCWearYard.WALL_WIDTH + x;
                final double jittered = ATLCQualityMath.clamp100(
                        baseCondition + ATLCWearEngine.blockJitter(wallSeed, index, ATLCWearYard.BLOCK_JITTER));
                final int expectedTier = ATLCQualityMath.conditionTier(jittered);
                final boolean expectedMissing = ATLCWearEngine.shouldBlockBeMissing(wallSeed, index, expectedTier);
                final BlockState actual = level.getBlockState(origin.offset(xOffset + x, y, 0));
                final boolean ok = expectedMissing
                        ? actual.is(Blocks.AIR)
                        : actual.is(block)
                                && actual.getValue(ATLCWearWall.CONDITION_TIER) == expectedTier
                                && actual.getValue(ATLCWearWall.MATERIAL) == material;
                if (!ok) {
                    mismatches++;
                    LOGGER.warn(TAG + "wall {} block ({},{}): expected {} tier {} missing={}, world has {}",
                            material, x, y, material, expectedTier, expectedMissing, actual.getBlock());
                }
            }
        }
        return mismatches;
    }

    /** Phase 1/2 backward compatibility: new room = condition 100 = quality unchanged; catalog durability. */
    private void checkBackwardCompat(final ATLCCatalogs catalogs) {
        final ATLCRoomInstance fresh = roomWithBatch(catalogs, "atlc:oak_planks", 90.0);
        final boolean condDefault = fresh.condition() == 100.0;
        final double qDefault = fresh.quality(catalogs);
        final double qExplicit = roomWithBatch(catalogs, "atlc:oak_planks", 90.0).withCondition(100).quality(catalogs);
        final boolean qualityUnchanged = Math.abs(qDefault - qExplicit) < 1e-9;

        final boolean durOk = catalogs.material("atlc:oak_planks").durability() == 25
                && catalogs.material("atlc:stone_bricks").durability() == 65
                && catalogs.material("atlc:glass_pane").durability() == 10
                && catalogs.material("atlc:cut_copper").durability() == 90;

        final ATLCMaterial legacy = new ATLCMaterial("atlc:test_legacy", "Test Legacy", 1.0,
                "minecraft:stone", "wall", 0);
        final boolean legacyOk = legacy.durability() == ATLCMaterial.DURABILITY_DEFAULT;

        check("backward compat: new room condition 100 (quality unchanged), catalog durabilities "
                + "(oak 25 / stone 65 / glass 10 / copper 90), 6-arg ctor defaults to 50",
                condDefault && qualityUnchanged && durOk && legacyOk,
                String.format("condDefault=%s qualityUnchanged=%s (q=%.2f) durOk=%s legacyDur=%d",
                        condDefault, qualityUnchanged, qDefault, durOk, legacy.durability()));
    }

    // ---- fixtures (pure catalog data — the rooms a player/designer would make) ----

    /** A bedroom whose walls are one material at an explicit batch quality (DEC-037 pattern). */
    private ATLCRoomInstance roomWithBatch(final ATLCCatalogs catalogs, final String materialId, final double batch) {
        return new ATLCRoomInstance(catalogs.roomType("atlc:bedroom"), 70, 36)
                .withWallLayer(materialId, 1, batch);
    }

    // ---- report ----

    private void check(final String name, final boolean ok, final String detail) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        results.add((ok ? "PASS" : "FAIL") + " | " + name + " | " + detail);
        LOGGER.info(TAG + (ok ? "PASS" : "FAIL") + " | " + name + " | " + detail);
    }

    private void fail(final String name) {
        failed++;
        results.add("FAIL | " + name);
    }

    private void report() {
        LOGGER.info(TAG + "---------------------------------------------");
        for (final String line : results) {
            LOGGER.info(TAG + line);
        }
        LOGGER.info(TAG + "WEAR LAB: " + (failed == 0 ? "PASS" : "FAIL")
                + " (" + passed + "/" + (passed + failed) + " checks passed)");
        LOGGER.info(TAG + "=== Phase 3A wear verification complete ===");
    }

    private ATLCWearLab() {
    }
}
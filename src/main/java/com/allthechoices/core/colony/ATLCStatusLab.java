package com.allthechoices.core.colony;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;

import com.allthechoices.core.bridge.ATLCHousingHappinessModifier;
import com.allthechoices.core.quality.ATLCBuildingComposition;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCCitizenStats;
import com.allthechoices.core.quality.ATLCInfluenceEngine;
import com.allthechoices.core.quality.ATLCRoomInstance;
import com.allthechoices.core.status.ATLCColonyStatus;
import com.allthechoices.core.status.ATLCNationStatus;
import com.allthechoices.core.status.ATLCStatusStore;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.managers.interfaces.ICitizenManager;
import com.minecolonies.api.colony.savedata.IServerColonySaveData;
import com.minecolonies.api.entity.citizen.happiness.IHappinessModifier;
import com.minecolonies.core.colony.Colony;
import com.minecolonies.core.util.ChunkDataHelper;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Dev-only in-world verification of the Phase 2A status cascade + bridge completion
 * (docs/07_PHASE_SPECS/phase2_status_and_skills.md §2A). Runs at server start when
 * {@code statusLab=true}, inside the MineColonies+Structurize class-presence guard.
 *
 * <p>Proves the five kill criteria on a REAL server with REAL engine citizens:
 * <ol>
 *   <li>colony quality-of-life diverges by housing quality;</li>
 *   <li>nation status diverges + reach tracks colony count;</li>
 *   <li>ledger + SavedData survive NBT round-trip; re-attach rebuilds an identical modifier;</li>
 *   <li>status recompute is event-driven + bounded (counted), never per-tick;</li>
 *   <li>the housing modifier (weight 2.0, DEC-040) is a measurable, non-dominating voice.</li>
 * </ol>
 *
 * <p>No structures are placed — colony + data-only citizens only. Re-run-safe via its own
 * colony-name guard ({@link #COLONY_A}/{@link #COLONY_B}). Numbered PASS/FAIL report in the
 * QualityLab/BridgeLab style.
 */
public final class ATLCStatusLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC StatusLab] ";

    /** Two lab sites, far apart and clear of the bridge lab (500,500) / growth lab (200,200). */
    private static final int SITE_A_X = 800;
    private static final int SITE_A_Z = 800;
    private static final int SITE_B_X = 1400;
    private static final int SITE_B_Z = 1400;

    /** Colony names — also the re-run guard keys. */
    private static final String COLONY_A = "ATLC-Status-Well";
    private static final String COLONY_B = "ATLC-Status-Poor";

    private static final int SIM_DAYS = 30;

    private final List<String> results = new ArrayList<>();
    private int passed;
    private int failed;

    public static void run(final ServerLevel level) {
        new ATLCStatusLab().execute(level);
    }

    private void execute(final ServerLevel level) {
        LOGGER.info(TAG + "=== Phase 2A status cascade verification starting ===");
        try {
            // Re-run guard: a previous run already minted the lab colonies.
            for (final IColony existing : IServerColonySaveData.getOrComputeSaveData(level).getColonies()) {
                if (COLONY_A.equals(existing.getName()) || COLONY_B.equals(existing.getName())) {
                    LOGGER.info(TAG + "SKIP — lab colony '{}' already exists (id {}); delete runs/server/world "
                            + "or set atlc_core.statusLab=false to re-run", existing.getName(), existing.getID());
                    return;
                }
            }

            final IColony colonyA = createColony(level, COLONY_A, SITE_A_X, SITE_A_Z);
            final IColony colonyB = createColony(level, COLONY_B, SITE_B_X, SITE_B_Z);
            if (colonyA == null || colonyB == null) {
                return; // failure already reported
            }
            check("two lab colonies created", COLONY_A.equals(colonyA.getName()) && COLONY_B.equals(colonyB.getName()),
                    "A=" + colonyA.getName() + " B=" + colonyB.getName());

            final ICitizenManager managerA = colonyA.getCitizenManager();
            final ICitizenManager managerB = colonyB.getCitizenManager();
            final ICitizenData a1 = managerA.createAndRegisterCivilianData();
            final ICitizenData a2 = managerA.createAndRegisterCivilianData();
            final ICitizenData b1 = managerB.createAndRegisterCivilianData();
            final ICitizenData b2 = managerB.createAndRegisterCivilianData();
            check("four data-only citizens created + registered",
                    a1 != null && a2 != null && b1 != null && b2 != null
                            && managerA.getCitizens().size() >= 2 && managerB.getCitizens().size() >= 2,
                    "colonyA citizens=" + managerA.getCitizens().size() + " colonyB citizens=" + managerB.getCitizens().size());

            // --- the ledger + collector ---
            final ATLCStatusSavedData savedData = ATLCStatusSavedData.get(level);
            final ATLCStatusStore store = savedData.store();
            final ATLCStatusCollector collector = new ATLCStatusCollector(savedData);

            // --- compositions + influence-engine stats (30 days) ---
            final ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            final ATLCBuildingComposition good = goodCottage(catalogs);
            final ATLCBuildingComposition poor = poorShack(catalogs);
            final double goodQ = good.qualityIndex(catalogs);
            final double poorQ = poor.qualityIndex(catalogs);
            check("compositions compose from catalog data (good > poor)", goodQ > poorQ,
                    String.format("good=%.1f poor=%.1f", goodQ, poorQ));

            final ATLCCitizenStats statsA1 = runStats(goodQ, good, SIM_DAYS);
            final ATLCCitizenStats statsA2 = runStats(goodQ, good, SIM_DAYS);
            final ATLCCitizenStats statsB1 = runStats(poorQ, poor, SIM_DAYS);
            final ATLCCitizenStats statsB2 = runStats(poorQ, poor, SIM_DAYS);
            check("influence engine diverges stats by housing over " + SIM_DAYS + "d",
                    statsA1.housingSatisfaction() > statsB1.housingSatisfaction(),
                    String.format("well housingSat=%.1f poor housingSat=%.1f",
                            statsA1.housingSatisfaction(), statsB1.housingSatisfaction()));

            store.putCitizenStats(colonyA.getID(), a1.getId(), statsA1);
            store.putCitizenStats(colonyA.getID(), a2.getId(), statsA2);
            store.putCitizenStats(colonyB.getID(), b1.getId(), statsB1);
            store.putCitizenStats(colonyB.getID(), b2.getId(), statsB2);
            check("citizen stats stored in ledger (4)", store.citizenCount() == 4,
                    "ledger=" + store.describe());

            // --- KILL 1 + 2: colony + nation divergence (reach tracked 1 -> 2) ---
            collector.recomputeColony(colonyA, goodQ);
            collector.recomputeNation();
            final double solOneColony = store.nationStatus().standardOfLiving();
            check("KILL 2a: nation reach tracks colony count (1 colony)",
                    store.nationStatus().reach() == 1,
                    "reach=" + store.nationStatus().reach());

            collector.recomputeColony(colonyB, poorQ);
            collector.recomputeNation();
            final ATLCColonyStatus statusA = store.getColonyStatus(colonyA.getID());
            final ATLCColonyStatus statusB = store.getColonyStatus(colonyB.getID());
            final ATLCNationStatus nation = store.nationStatus();
            LOGGER.info(TAG + "colony A status: " + statusA.describe());
            LOGGER.info(TAG + "colony B status: " + statusB.describe());
            LOGGER.info(TAG + "nation status:   " + nation.describe());

            check("KILL 1: colony qualityOfLife diverges (well-housed > poorly-housed)",
                    statusA.qualityOfLife() > statusB.qualityOfLife(),
                    String.format("well=%.1f poor=%.1f", statusA.qualityOfLife(), statusB.qualityOfLife()));
            check("households tracked (unrelated citizens are each their own household)",
                    statusA.households() == statusA.population() && statusB.households() == statusB.population(),
                    String.format("A households=%d/%d  B households=%d/%d",
                            statusA.households(), statusA.population(), statusB.households(), statusB.population()));
            check("KILL 2b: nation reach tracks colony count (2 colonies)",
                    nation.reach() == 2, "reach=" + nation.reach());
            check("KILL 2c: nation standardOfLiving diverges as a differing colony joins",
                    nation.standardOfLiving() != solOneColony,
                    String.format("1-colony=%.1f 2-colony=%.1f", solOneColony, nation.standardOfLiving()));

            // --- KILL 5: weight tuning — same-citizen delta isolates OUR modifier ---
            // (cross-citizen total-happiness comparison is confounded by the engine's
            // per-citizen default baselines, which vary between identical new citizens;
            // a same-citizen before/after delta removes that confound entirely.)
            final double baseA = a1.getCitizenHappinessHandler().getHappiness(colonyA, a1);
            final double baseB = b1.getCitizenHappinessHandler().getHappiness(colonyB, b1);
            final int attachedA = collector.reAttachHappinessModifiers(colonyA);
            final int attachedB = collector.reAttachHappinessModifiers(colonyB);
            check("re-attach path attaches the modifier to ledger citizens",
                    attachedA >= 1 && attachedB >= 1,
                    "attachedA=" + attachedA + " attachedB=" + attachedB);

            final double afterA = a1.getCitizenHappinessHandler().getHappiness(colonyA, a1);
            final double afterB = b1.getCitizenHappinessHandler().getHappiness(colonyB, b1);
            final double deltaA = afterA - baseA;
            final double deltaB = afterB - baseB;
            final IHappinessModifier modA = a1.getCitizenHappinessHandler().getModifier(ATLCHousingHappinessModifier.ID);
            check("KILL 5a: housing weight = 2.0 (DEC-040: above quiet defaults w1, below food w3)",
                    modA != null && modA.getWeight() == ATLCHousingHappinessModifier.WEIGHT
                            && ATLCHousingHappinessModifier.WEIGHT == 2.0,
                    String.format("weight=%.1f (food=3.0, quiet defaults=1.0)",
                            modA != null ? modA.getWeight() : -1));
            check("KILL 5b: well-housed modifier lifts happiness more than poor (same-citizen delta, non-dominating)",
                    deltaA > deltaB && Double.isFinite(afterA) && Double.isFinite(afterB)
                            && afterA >= 0 && afterA <= 10 && afterB >= 0 && afterB <= 10,
                    String.format("deltaWell=%.3f deltaPoor=%.3f  happiness well=%.2f poor=%.2f (cap=10)",
                            deltaA, deltaB, afterA, afterB));

            a1.getCitizenHappinessHandler().processDailyHappiness(a1);
            check("KILL 5c: modifier is always-attached (survives daily processing)",
                    a1.getCitizenHappinessHandler().getModifiers().contains(ATLCHousingHappinessModifier.ID),
                    "modifiers=" + a1.getCitizenHappinessHandler().getModifiers());

            // --- KILL 3: persistence + re-attach (exact round-trips; no cross-instance
            // happiness comparison — see the baseline-variance note in KILL 5) ---
            final CompoundTag tag = new CompoundTag();
            store.writeToNBT(tag);
            final ATLCStatusStore fresh = ATLCStatusStore.readFromNBT(tag);
            check("KILL 3a: ledger NBT round-trip lossless (colonies + nation)",
                    fresh.colonyCount() == store.colonyCount()
                            && fresh.getColonyStatus(colonyA.getID()) != null
                            && fresh.getColonyStatus(colonyB.getID()) != null
                            && fresh.getColonyStatus(colonyA.getID()).qualityOfLife() == statusA.qualityOfLife()
                            && fresh.getColonyStatus(colonyB.getID()).qualityOfLife() == statusB.qualityOfLife()
                            && fresh.getColonyStatus(colonyA.getID()).population() == statusA.population()
                            && fresh.nationStatus().standardOfLiving() == nation.standardOfLiving()
                            && fresh.nationStatus().reach() == nation.reach(),
                    fresh.describe());

            final ATLCCitizenStats freshA1 = fresh.getCitizenStats(colonyA.getID(), a1.getId());
            check("KILL 3b: citizen stats round-trip lossless",
                    freshA1 != null
                            && freshA1.housingSatisfaction() == statsA1.housingSatisfaction()
                            && freshA1.morale() == statsA1.morale()
                            && freshA1.health() == statsA1.health()
                            && freshA1.educationLevel() == statsA1.educationLevel(),
                    String.format("housingSat=%.2f morale=%.2f health=%.2f",
                            freshA1 != null ? freshA1.housingSatisfaction() : -1,
                            freshA1 != null ? freshA1.morale() : -1,
                            freshA1 != null ? freshA1.health() : -1));

            final CompoundTag savedTag = new CompoundTag();
            savedData.save(savedTag, level.registryAccess());
            final ATLCStatusSavedData loaded = ATLCStatusSavedData.load(savedTag, level.registryAccess());
            check("KILL 3c: SavedData save->load round-trip lossless",
                    loaded.store().colonyCount() == store.colonyCount()
                            && loaded.store().getColonyStatus(colonyA.getID()).qualityOfLife() == statusA.qualityOfLife()
                            && loaded.store().citizenCount() == store.citizenCount(),
                    "loaded=" + loaded.store().describe());

            // Simulated restart: a fresh citizen whose stats live in the (round-tripped)
            // ledger gets the modifier re-attached; its contribution must be identical.
            final ICitizenData r = managerA.createAndRegisterCivilianData();
            final ATLCCitizenStats rStats = new ATLCCitizenStats(statsA1);
            store.putCitizenStats(colonyA.getID(), r.getId(), rStats);
            final int attachedR = collector.reAttachHappinessModifiers(colonyA);
            final IHappinessModifier modR = r.getCitizenHappinessHandler().getModifier(ATLCHousingHappinessModifier.ID);
            final IHappinessModifier modA1 = a1.getCitizenHappinessHandler().getModifier(ATLCHousingHappinessModifier.ID);
            final ATLCHousingHappinessModifier rebuilt = new ATLCHousingHappinessModifier(freshA1);
            check("KILL 3d: re-attach rebuilds an identical modifier (id/weight/factor exact)",
                    modR != null && modA1 != null && rebuilt != null && attachedR >= 1
                            && modR.getId().equals(modA1.getId())
                            && modR.getWeight() == modA1.getWeight()
                            && modR.getFactor(null) == rebuilt.getFactor(null)
                            && rebuilt.getFactor(null) == modA1.getFactor(null),
                    String.format("factor original=%.4f rebuilt-from-roundtrip=%.4f attachedR=%d",
                            modA1 != null ? modA1.getFactor(null) : -1,
                            rebuilt.getFactor(null), attachedR));

            final double baseR = r.getCitizenHappinessHandler().getHappiness(colonyA, r);
            check("re-attached citizen's happiness is finite and in range",
                    Double.isFinite(baseR) && baseR >= 0 && baseR <= 10,
                    String.format("happiness=%.2f (modifier contribution preserved; cross-instance totals "
                            + "are not compared — engine baselines vary per citizen)", baseR));

            // --- KILL 4: event-driven, not per-tick (counted recomputes) ---
            final Map<Integer, Double> bq = Map.of(colonyA.getID(), goodQ, colonyB.getID(), poorQ);
            final List<IColony> both = List.of(colonyA, colonyB);
            collector.resetRecomputeCount();
            collector.flush(both, bq); // nothing dirty
            check("KILL 4a: no change -> zero recomputes",
                    collector.recomputeCount() == 0, "recomputeCount=" + collector.recomputeCount());

            collector.markColonyDirty(colonyA.getID());
            collector.flush(both, bq);
            final int afterFlush = collector.recomputeCount();
            check("KILL 4b: a change -> bounded recompute (colony + nation, <= 2)",
                    afterFlush >= 1 && afterFlush <= 2, "recomputeCount=" + afterFlush);

            collector.flush(both, bq); // nothing dirty now
            check("KILL 4c: repeated flush with no change -> zero additional recomputes",
                    collector.recomputeCount() == afterFlush, "recomputeCount=" + collector.recomputeCount());

        } catch (final Throwable t) {
            fail("lab crashed: " + t);
            LOGGER.error(TAG + "lab crashed", t);
        }
        report();
    }

    /** Run the influence engine for {@code days} days against a housing quality. */
    private ATLCCitizenStats runStats(final double qualityIndex, final ATLCBuildingComposition comp, final int days) {
        final ATLCCitizenStats stats = new ATLCCitizenStats();
        for (int day = 0; day < days; day++) {
            ATLCInfluenceEngine.advanceDay(stats, new ATLCInfluenceEngine.DailyInputs(
                    qualityIndex, comp.heatDeficitFor(comp.rooms().get(0)), 60, 10));
        }
        return stats;
    }

    /** Colony creation — the GrowthLab/BridgeLab pattern (createColony + claim chunks). */
    private IColony createColony(final ServerLevel level, final String name, final int x, final int z) {
        try {
            level.getChunk(x >> 4, z >> 4);
            final int groundY = topSolidY(level, x, z);
            final BlockPos center = new BlockPos(x, groundY + 1, z);
            final IColony colony = IServerColonySaveData.getOrComputeSaveData(level)
                    .createColony(level, name, center);
            ChunkDataHelper.claimColonyChunks(level, true, (Colony) colony, colony.getCenter());
            return colony;
        } catch (final Throwable t) {
            fail("colony creation failed (" + name + "): " + t);
            LOGGER.error(TAG + "colony creation failed (" + name + ")", t);
            return null;
        }
    }

    private static int topSolidY(final ServerLevel level, final int x, final int z) {
        for (int y = level.getMaxBuildHeight() - 1; y >= level.getMinBuildHeight(); y--) {
            final BlockState state = level.getBlockState(new BlockPos(x, y, z));
            if (!state.isAir() && !state.getFluidState().isEmpty()) {
                return y;
            }
        }
        return level.getMinBuildHeight();
    }

    // ---- fixtures (same proven data as ATLCQualityLab / ATLCBridgeLab) ----

    private ATLCBuildingComposition goodCottage(final ATLCCatalogs catalogs) {
        final ATLCBuildingComposition c = new ATLCBuildingComposition("good_cottage", 4000);
        c.addRoom(room(catalogs, "atlc:bedroom", 36, 75,
                layer("atlc:oak_planks", 1), layer("atlc:insulation_board", 1)));
        c.addRoom(room(catalogs, "atlc:living_room", 48, 80,
                layer("atlc:oak_planks", 1), layer("atlc:insulation_board", 1)));
        c.addRoom(room(catalogs, "atlc:kitchen", 30, 70,
                layer("atlc:stone_bricks", 1)));
        c.addRoom(room(catalogs, "atlc:storage", 24, 40,
                layer("atlc:oak_planks", 1)));
        return c;
    }

    private ATLCBuildingComposition poorShack(final ATLCCatalogs catalogs) {
        final ATLCBuildingComposition c = new ATLCBuildingComposition("poor_shack", 800);
        c.addRoom(room(catalogs, "atlc:bedroom", 36, 15,
                layer("atlc:mud_bricks", 1)));
        c.addRoom(room(catalogs, "atlc:kitchen", 30, 10,
                layer("atlc:mud_bricks", 1)));
        c.addRoom(room(catalogs, "atlc:storage", 24, 5,
                layer("atlc:mud_bricks", 1)));
        return c;
    }

    private ATLCRoomInstance room(final ATLCCatalogs catalogs, final String typeId, final int volume,
            final double furniture, final ATLCRoomInstance.WallLayer... walls) {
        final ATLCRoomInstance r = new ATLCRoomInstance(catalogs.roomType(typeId), furniture, volume);
        for (final ATLCRoomInstance.WallLayer w : walls) {
            r.withWallLayer(w.materialId(), w.thickness());
        }
        return r;
    }

    private ATLCRoomInstance.WallLayer layer(final String materialId, final double thickness) {
        return new ATLCRoomInstance.WallLayer(materialId, thickness);
    }

    // ---- report (QualityLab/BridgeLab style) ----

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
        LOGGER.info(TAG + "STATUS: " + (failed == 0 ? "PASS" : "FAIL")
                + " (" + passed + "/" + (passed + failed) + " checks passed)");
        LOGGER.info(TAG + "=== Phase 2A status cascade verification complete ===");
    }

    private ATLCStatusLab() {
    }
}
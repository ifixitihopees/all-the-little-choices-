package com.allthechoices.core.bridge;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.allthechoices.core.quality.ATLCBuildingComposition;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCCitizenStats;
import com.allthechoices.core.quality.ATLCInfluenceEngine;
import com.allthechoices.core.quality.ATLCRoomInstance;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.managers.interfaces.ICitizenManager;
import com.minecolonies.api.colony.savedata.IServerColonySaveData;
import com.minecolonies.api.util.constant.HappinessConstants;
import com.minecolonies.core.colony.Colony;
import com.minecolonies.core.util.ChunkDataHelper;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Dev-only in-world verification of the Phase 1b live-citizen happiness bridge
 * (docs/07_PHASE_SPECS/phase1b_live_citizen_bridge.md). Runs at server start when
 * {@code bridgeLab=true}, inside the MineColonies+Structurize class-presence guard.
 *
 * <p>Proves the full chain on a REAL colony with REAL engine citizens:
 * catalog -> composition -> quality index -> influence engine stats ->
 * {@link ATLCHousingHappinessModifier} -> the engine's own happiness calculation.
 *
 * <p>No structures are placed — colony + data-only citizens only
 * ({@code createAndRegisterCivilianData()} is bytecode-verified data-only: no
 * entity, hut, or job needed). Re-run-safe via its own colony-name guard
 * ({@link #LAB_COLONY_NAME}, distinct from the growth lab's).
 *
 * <p>Prints a numbered PASS/FAIL report in the style of ATLCQualityLab/ATLCGrowthLab.
 */
public final class ATLCBridgeLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC BridgeLab] ";

    /** Fixed x/z of the lab site; distinct from the growth lab (200,200) to avoid collisions. */
    private static final int SITE_X = 500;
    private static final int SITE_Z = 500;

    /** Colony name used for the lab; also the re-run guard key. */
    private static final String LAB_COLONY_NAME = "ATLC-Bridge-Lab";

    /** Days the influence engine runs before measuring (same horizon as the quality lab). */
    private static final int SIM_DAYS = 30;

    private final List<String> results = new ArrayList<>();
    private int passed;
    private int failed;

    public static void run(final ServerLevel level) {
        new ATLCBridgeLab().execute(level);
    }

    private void execute(final ServerLevel level) {
        LOGGER.info(TAG + "=== Phase 1b live-citizen bridge verification starting ===");
        try {
            // Re-run guard: a previous run already minted the lab colony + citizens.
            for (final IColony existing : IServerColonySaveData.getOrComputeSaveData(level).getColonies()) {
                if (LAB_COLONY_NAME.equals(existing.getName())) {
                    LOGGER.info(TAG + "SKIP — lab colony '{}' already exists in this world (id {}); "
                            + "delete runs/server/world or set atlc_core.bridgeLab=false to re-run",
                            LAB_COLONY_NAME, existing.getID());
                    return;
                }
            }

            final IColony colony = createColony(level);
            if (colony == null) {
                return; // failure already reported
            }
            check("lab colony created + registered", LAB_COLONY_NAME.equals(colony.getName()),
                    "name=" + colony.getName() + " center=" + colony.getCenter().toShortString());

            final ICitizenManager manager = colony.getCitizenManager();
            final ICitizenData citizenA = manager.createAndRegisterCivilianData();
            final ICitizenData citizenB = manager.createAndRegisterCivilianData();
            check("two data-only citizens created + registered",
                    citizenA != null && citizenB != null && manager.getCitizens().size() >= 2,
                    "citizens=" + manager.getCitizens().size());
            check("citizens have happiness handlers",
                    citizenA.getCitizenHappinessHandler() != null && citizenB.getCitizenHappinessHandler() != null,
                    "handlerA=" + (citizenA.getCitizenHappinessHandler() != null)
                            + " handlerB=" + (citizenB.getCitizenHappinessHandler() != null));

            // --- the chain (kill criterion 3): catalog -> composition -> stats --------
            final ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            final ATLCBuildingComposition good = goodCottage(catalogs);
            final ATLCBuildingComposition poor = poorShack(catalogs);
            final double goodQ = good.qualityIndex(catalogs);
            final double poorQ = poor.qualityIndex(catalogs);
            check("compositions compose from catalog data", goodQ > poorQ,
                    String.format("good=%.1f poor=%.1f", goodQ, poorQ));

            final ATLCCitizenStats statsA = new ATLCCitizenStats();
            final ATLCCitizenStats statsB = new ATLCCitizenStats();
            for (int day = 0; day < SIM_DAYS; day++) {
                ATLCInfluenceEngine.advanceDay(statsA, new ATLCInfluenceEngine.DailyInputs(
                        goodQ, good.heatDeficitFor(good.rooms().get(0)), 60, 10));
                ATLCInfluenceEngine.advanceDay(statsB, new ATLCInfluenceEngine.DailyInputs(
                        poorQ, poor.heatDeficitFor(poor.rooms().get(0)), 60, 10));
            }
            check("influence engine produces divergent stats over " + SIM_DAYS + "d",
                    statsA.housingSatisfaction() > statsB.housingSatisfaction(),
                    String.format("A(housed well) housingSat=%.1f, B(housed poorly) housingSat=%.1f",
                            statsA.housingSatisfaction(), statsB.housingSatisfaction()));
            LOGGER.info(TAG + "citizen A stats: " + statsA.describe());
            LOGGER.info(TAG + "citizen B stats: " + statsB.describe());

            // --- baseline: the engine PRE-POPULATES ~10 default modifiers per citizen
            // (school/security/social/mysticalsite/food/homelessness/unemployment/...,
            // weights 1-4, some time-based — verified in the handler constructor). Their
            // values are engine-internal; we record, not assume. ---
            check("engine pre-populates default modifiers (bridge coexists, not replaces)",
                    !citizenA.getCitizenHappinessHandler().getModifiers().isEmpty()
                            && !citizenB.getCitizenHappinessHandler().getModifiers().isEmpty(),
                    "defaults on A=" + citizenA.getCitizenHappinessHandler().getModifiers().size());
            final double baseA = citizenA.getCitizenHappinessHandler().getHappiness(colony, citizenA);
            final double baseB = citizenB.getCitizenHappinessHandler().getHappiness(colony, citizenB);
            LOGGER.info(TAG + String.format(
                    "baseline engine happiness (engine defaults only, no ATLC modifier yet): A=%.3f B=%.3f",
                    baseA, baseB));

            // --- attach the bridge (kill criterion 1) ---------------------------------
            final ATLCHousingHappinessModifier modA = new ATLCHousingHappinessModifier(statsA);
            final ATLCHousingHappinessModifier modB = new ATLCHousingHappinessModifier(statsB);
            citizenA.getCitizenHappinessHandler().addModifier(modA);
            citizenB.getCitizenHappinessHandler().addModifier(modB);
            check("modifier present in both handlers",
                    citizenA.getCitizenHappinessHandler().getModifiers().contains(ATLCHousingHappinessModifier.ID)
                            && citizenB.getCitizenHappinessHandler().getModifiers()
                                    .contains(ATLCHousingHappinessModifier.ID),
                    "modifiers A=" + citizenA.getCitizenHappinessHandler().getModifiers()
                            + " B=" + citizenB.getCitizenHappinessHandler().getModifiers());

            final double hapA = citizenA.getCitizenHappinessHandler().getHappiness(colony, citizenA);
            final double hapB = citizenB.getCitizenHappinessHandler().getHappiness(colony, citizenB);
            final boolean finite = Double.isFinite(hapA) && Double.isFinite(hapB);
            check("KILL 1: engine happiness diverges by housing quality",
                    finite && hapA > hapB && hapA >= 0 && hapA <= 10 && hapB >= 0 && hapB <= 10,
                    String.format("well-housed=%.2f poorly-housed=%.2f (factors %.3f vs %.3f)",
                            hapA, hapB, modA.currentFactor(), modB.currentFactor()));
            LOGGER.info(TAG + String.format(
                    "engine happiness: A(well)=%.3f  B(poor)=%.3f  cap=%d  [engine defaults dilute any single modifier — weight tuning is Phase 2]",
                    hapA, hapB, HappinessConstants.MAX_HAPPINESS));

            // --- modifier survives daily processing (bytecode claim, now proven) ------
            citizenA.getCitizenHappinessHandler().processDailyHappiness(citizenA);
            final double hapAAfterDay = citizenA.getCitizenHappinessHandler().getHappiness(colony, citizenA);
            check("modifier survives processDailyHappiness (not time-based)",
                    citizenA.getCitizenHappinessHandler().getModifiers().contains(ATLCHousingHappinessModifier.ID)
                            && hapAAfterDay == hapA,
                    "happiness unchanged: " + hapA + " -> " + hapAAfterDay);

            // --- kill criterion 2: modifier NBT round-trip ----------------------------
            final CompoundTag tag = new CompoundTag();
            modA.write(level.registryAccess(), tag, false);
            final ATLCCitizenStats freshStats = new ATLCCitizenStats();
            final ATLCHousingHappinessModifier restored = new ATLCHousingHappinessModifier(freshStats);
            restored.read(level.registryAccess(), tag, false);
            final boolean lossless = restored.getId().equals(modA.getId())
                    && restored.getWeight() == modA.getWeight()
                    && restored.currentFactor() == modA.currentFactor()
                    && freshStats.housingSatisfaction() == statsA.housingSatisfaction();
            check("KILL 2: modifier NBT round-trip lossless (id/weight/factor/housingSat)", lossless,
                    String.format("id=%s weight=%.1f factor=%.4f housingSat=%.2f",
                            restored.getId(), restored.getWeight(), restored.currentFactor(),
                            freshStats.housingSatisfaction()));

            // missing keys = defaults, never a crash (same rule as ATLCCitizenStats)
            final ATLCCitizenStats fresh2 = new ATLCCitizenStats();
            final ATLCHousingHappinessModifier empty = new ATLCHousingHappinessModifier(fresh2);
            empty.read(level.registryAccess(), new CompoundTag(), false);
            check("read from empty tag yields defaults (no crash)",
                    ATLCHousingHappinessModifier.ID.equals(empty.getId())
                            && empty.getWeight() == ATLCHousingHappinessModifier.WEIGHT
                            && empty.currentFactor() == ATLCHousingHappinessModifier.factorFor(50.0),
                    "id=" + empty.getId() + " factor=" + empty.currentFactor());

            // --- kill criterion 4 is structural: this class is only loaded inside the
            // hasMineColonies() guard in ATLCCore, so the mod boots without MC. -------
        } catch (final Throwable t) {
            fail("lab crashed: " + t);
            LOGGER.error(TAG + "lab crashed", t);
        }
        report();
    }

    /** Colony creation — the GrowthLab pattern (createColony + claim chunks). */
    private IColony createColony(final ServerLevel level) {
        try {
            // Force-load the site chunk so ground resolution + colony creation see real terrain.
            level.getChunk(SITE_X >> 4, SITE_Z >> 4);
            final int groundY = topSolidY(level, SITE_X, SITE_Z);
            final BlockPos center = new BlockPos(SITE_X, groundY + 1, SITE_Z);
            final IColony colony = IServerColonySaveData.getOrComputeSaveData(level)
                    .createColony(level, LAB_COLONY_NAME, center);
            ChunkDataHelper.claimColonyChunks(level, true, (Colony) colony, colony.getCenter());
            return colony;
        } catch (final Throwable t) {
            fail("colony creation failed: " + t);
            LOGGER.error(TAG + "colony creation failed", t);
            return null;
        }
    }

    /** Topmost non-air, non-fluid block y of a column (same approach as ATLCGrowthLab). */
    private static int topSolidY(final ServerLevel level, final int x, final int z) {
        for (int y = level.getMaxBuildHeight() - 1; y >= level.getMinBuildHeight(); y--) {
            final BlockState state = level.getBlockState(new BlockPos(x, y, z));
            if (!state.isAir() && !state.getFluidState().isEmpty()) {
                return y;
            }
        }
        return level.getMinBuildHeight();
    }

    // ---- fixtures (same data as ATLCQualityLab — the proven good/poor compositions) --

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

    // ---- report (QualityLab style) ----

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
        LOGGER.info(TAG + "BRIDGE: " + (failed == 0 ? "PASS" : "FAIL")
                + " (" + passed + "/" + (passed + failed) + " checks passed)");
        LOGGER.info(TAG + "=== Phase 1b live-citizen bridge verification complete ===");
    }

    private ATLCBridgeLab() {
    }
}
package com.allthechoices.core.quality;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * Dev-only verification of the Phase 1 quality slice
 * (docs/07_PHASE_SPECS/phase1_quality_slice.md, DEC-035). Runs at server start when
 * {@code qualityLab=true}, on a real running server, re-run-safe (pure computation +
 * registry reads — no world writes, so re-running is always safe).
 *
 * <p>Prints a numbered PASS/FAIL report in the style of ATLCGrowthLab's checks.
 * Kill criteria (spec §"Kill criteria"):
 * <ol>
 *   <li>room stats visibly change citizen stats (checks 6-7)</li>
 *   <li>stats survive save/load round-trip (check 8, DEC-021a)</li>
 *   <li>every material maps to a real registered block (check 3 — the AIR-killer)</li>
 *   <li>new room types/materials are data-only (check 9)</li>
 * </ol>
 *
 * <p>Only vanilla imports here (registries, NBT) — no MineColonies, so the lab runs
 * even in a MineColonies-less dev environment. Phase 1b (live-citizen happiness
 * attachment) will add the MineColonies-guarded bridge separately.
 */
public final class ATLCQualityLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC QualityLab] ";

    private final List<String> results = new ArrayList<>();
    private int passed;
    private int failed;

    public static void run() {
        new ATLCQualityLab().execute();
    }

    private void execute() {
        LOGGER.info(TAG + "=== Phase 1 quality slice verification starting ===");
        try {
            checkCatalogsLoad();
            checkSchemaVersions();
            checkPhysicalBlocksRegistered();
            ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            checkCompositionsAndQuality(catalogs);
            checkCitizenDivergence(catalogs);
            checkNbtRoundTrip();
            checkDataOnlyExtension();
            checkBottleneckRule();
        } catch (RuntimeException e) {
            fail("lab crashed: " + e.getMessage());
            LOGGER.error(TAG + "lab crashed", e);
        }
        report();
    }

    // ---- checks ----

    private void checkCatalogsLoad() {
        ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
        check("catalogs load from jar",
                catalogs.materials().size() >= 10 && catalogs.roomTypes().size() >= 6,
                catalogs.materials().size() + " materials, " + catalogs.roomTypes().size() + " room types");
    }

    private void checkSchemaVersions() {
        ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
        check("schema versions present (additive-only rule)",
                catalogs.materialsSchemaVersion() >= 1 && catalogs.roomsSchemaVersion() >= 1,
                "materials v" + catalogs.materialsSchemaVersion() + ", rooms v" + catalogs.roomsSchemaVersion());
    }

    /** Kill criterion 3: every material's physical_block is a REAL registered block. No AIR. */
    private void checkPhysicalBlocksRegistered() {
        ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
        List<String> missing = new ArrayList<>();
        for (ATLCMaterial m : catalogs.materials().values()) {
            ResourceLocation rl = ResourceLocation.tryParse(m.physicalBlock());
            if (rl == null || !BuiltInRegistries.BLOCK.containsKey(rl)) {
                missing.add(m.id() + " -> " + m.physicalBlock());
            }
        }
        check("every material maps to a registered block (AIR-killer)", missing.isEmpty(),
                missing.isEmpty()
                        ? catalogs.materials().size() + "/" + catalogs.materials().size() + " resolve"
                        : "UNRESOLVED: " + String.join(", ", missing));
    }

    /** Kill criteria 1+4 (setup): compose a good and a poor building purely from catalog data. */
    private void checkCompositionsAndQuality(ATLCCatalogs catalogs) {
        ATLCBuildingComposition good = goodCottage(catalogs);
        ATLCBuildingComposition poor = poorShack(catalogs);
        double gq = good.qualityIndex(catalogs);
        double pq = poor.qualityIndex(catalogs);
        check("good cottage composes + quality in 0-100", gq >= 0 && gq <= 100,
                String.format("quality=%.1f rooms=%d", gq, good.roomCount()));
        check("poor shack composes + quality in 0-100", pq >= 0 && pq <= 100,
                String.format("quality=%.1f rooms=%d", pq, poor.roomCount()));
        check("good cottage outscores poor shack", gq > pq,
                String.format("good=%.1f vs poor=%.1f (delta %.1f)", gq, pq, gq - pq));
        LOGGER.info(TAG + "good cottage: " + good);
        LOGGER.info(TAG + "poor shack:   " + poor);
    }

    /** Kill criterion 1: identical citizens, different housing -> divergent stats after 30 days. */
    private void checkCitizenDivergence(ATLCCatalogs catalogs) {
        ATLCBuildingComposition good = goodCottage(catalogs);
        ATLCBuildingComposition poor = poorShack(catalogs);

        ATLCCitizenStats wellHoused = new ATLCCitizenStats();
        ATLCCitizenStats badlyHoused = new ATLCCitizenStats();

        for (int day = 0; day < 30; day++) {
            ATLCInfluenceEngine.advanceDay(wellHoused, new ATLCInfluenceEngine.DailyInputs(
                    good.qualityIndex(catalogs), good.heatDeficitFor(good.rooms().get(0)), 60, 10));
            ATLCInfluenceEngine.advanceDay(badlyHoused, new ATLCInfluenceEngine.DailyInputs(
                    poor.qualityIndex(catalogs), poor.heatDeficitFor(poor.rooms().get(0)), 60, 10));
        }

        check("KILL 1: housing quality diverges citizen morale",
                wellHoused.morale() > badlyHoused.morale() + 5.0,
                String.format("well=%.1f vs poor=%.1f (delta %.1f) after 30d",
                        wellHoused.morale(), badlyHoused.morale(), wellHoused.morale() - badlyHoused.morale()));
        check("KILL 1b: housing satisfaction tracks building quality",
                wellHoused.housingSatisfaction() > badlyHoused.housingSatisfaction(),
                String.format("well=%.1f vs poor=%.1f", wellHoused.housingSatisfaction(), badlyHoused.housingSatisfaction()));
        check("cold erodes health (heat deficit penalty)",
                badlyHoused.health() < wellHoused.health(),
                String.format("well=%.1f vs poor=%.1f", wellHoused.health(), badlyHoused.health()));
        LOGGER.info(TAG + "citizen A (well housed):  " + wellHoused.describe());
        LOGGER.info(TAG + "citizen B (poorly housed): " + badlyHoused.describe());
    }

    /** Kill criterion 2 / DEC-021a: stats survive an NBT save/load round-trip. */
    private void checkNbtRoundTrip() {
        ATLCCitizenStats original = new ATLCCitizenStats();
        original.setMorale(63.5);
        original.setHousingSatisfaction(71.25);
        original.setHealth(80.0);
        original.setFatigue(33.3);
        original.addJobXp(1234.5);
        original.setEducationLevel(2);
        original.addSkillXp(ATLCCitizenStats.SKILL_BRICKLAYING, 800);
        original.addSkillXp(ATLCCitizenStats.SKILL_WOODWORK, 450);

        CompoundTag tag = new CompoundTag();
        original.writeToNBT(tag);
        ATLCCitizenStats restored = ATLCCitizenStats.readFromNBT(tag);

        boolean lossless = restored.morale() == original.morale()
                && restored.housingSatisfaction() == original.housingSatisfaction()
                && restored.health() == original.health()
                && restored.fatigue() == original.fatigue()
                && restored.jobXp() == original.jobXp()
                && restored.educationLevel() == original.educationLevel()
                && restored.skillXp(ATLCCitizenStats.SKILL_BRICKLAYING) == original.skillXp(ATLCCitizenStats.SKILL_BRICKLAYING)
                && restored.skillXp(ATLCCitizenStats.SKILL_WOODWORK) == original.skillXp(ATLCCitizenStats.SKILL_WOODWORK)
                && restored.skillXp().size() == original.skillXp().size();
        check("KILL 2: NBT save/load round-trip lossless (DEC-021a)", lossless,
                restored.describe());

        // missing tag = fresh stats, not a crash
        ATLCCitizenStats fresh = ATLCCitizenStats.readFromNBT(new CompoundTag());
        check("read from empty tag yields defaults (no crash)", fresh.morale() == 50.0, fresh.describe());
    }

    /** Kill criterion 4: new room type + material = JSON only, zero code. */
    private void checkDataOnlyExtension() {
        ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();

        String newMaterialJson = """
                { "id": "atlc:lab_test_panel", "display": "Lab Test Panel",
                  "conductivity_k": 0.10, "physical_block": "minecraft:oak_planks",
                  "category": "wall", "era_min": 0 }
                """;
        String newRoomJson = """
                { "id": "atlc:lab_test_room", "display": "Lab Test Room",
                  "category": "residential", "comfort_base": 50, "ideal_volume": 30,
                  "heat_demand_w": 500, "furniture_slots": ["chair"],
                  "satisfies": ["testing"], "era_min": 0 }
                """;

        ATLCMaterial mat = ATLCMaterial.fromJson(JsonParser.parseString(newMaterialJson).getAsJsonObject());
        ATLCRoomType room = ATLCRoomType.fromJson(JsonParser.parseString(newRoomJson).getAsJsonObject());
        catalogs.addMaterial(mat).addRoomType(room);

        ATLCRoomInstance testRoom = new ATLCRoomInstance(catalogs.roomType("atlc:lab_test_room"), 50, 30)
                .withWallLayer("atlc:lab_test_panel", 1);
        ATLCBuildingComposition composed = new ATLCBuildingComposition("lab_extension", 1000).addRoom(testRoom);

        double q = composed.qualityIndex(catalogs);
        check("KILL 4: data-only extension composes + scores", q >= 0 && q <= 100,
                String.format("new room '%s' + material '%s' -> quality=%.1f",
                        room.id(), mat.id(), q));

        // unknown material = readable error, never AIR/crash
        String errorMessage = "";
        try {
            new ATLCRoomInstance(catalogs.roomType("atlc:bedroom"), 50, 36)
                    .withWallLayer("atlc:definitely_not_a_material", 1).thermalResistance(catalogs);
        } catch (IllegalArgumentException e) {
            errorMessage = e.getMessage();
        }
        check("unknown material fails readably (no AIR, no crash)",
                errorMessage.contains("definitely_not_a_material"),
                errorMessage.isEmpty() ? "NO ERROR THROWN (bad)" : errorMessage);
    }

    /** DEC-027 bottleneck rule: one terrible room drags the building below its average. */
    private void checkBottleneckRule() {
        double[] balanced = { 70, 70, 70, 70 };
        double[] withBadRoom = { 70, 70, 70, 10 };
        double qBalanced = ATLCQualityMath.buildingQuality(balanced);
        double qBad = ATLCQualityMath.buildingQuality(withBadRoom);
        double plainAverageBad = 55.0; // (70*3+10)/4
        check("bottleneck rule: worst room drags score below plain average",
                qBad < plainAverageBad && qBalanced > qBad,
                String.format("balanced=%.1f, with bad room=%.1f (plain avg would be %.1f)", qBalanced, qBad, plainAverageBad));
    }

    // ---- fixtures (pure catalog data — the compositions a player/designer would make) ----

    private ATLCBuildingComposition goodCottage(ATLCCatalogs catalogs) {
        ATLCBuildingComposition c = new ATLCBuildingComposition("good_cottage", 4000);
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

    private ATLCBuildingComposition poorShack(ATLCCatalogs catalogs) {
        ATLCBuildingComposition c = new ATLCBuildingComposition("poor_shack", 800);
        c.addRoom(room(catalogs, "atlc:bedroom", 36, 15,
                layer("atlc:mud_bricks", 1)));
        c.addRoom(room(catalogs, "atlc:kitchen", 30, 10,
                layer("atlc:mud_bricks", 1)));
        c.addRoom(room(catalogs, "atlc:storage", 24, 5,
                layer("atlc:mud_bricks", 1)));
        return c;
    }

    private ATLCRoomInstance room(ATLCCatalogs catalogs, String typeId, int volume, double furniture,
            ATLCRoomInstance.WallLayer... walls) {
        ATLCRoomInstance r = new ATLCRoomInstance(catalogs.roomType(typeId), furniture, volume);
        for (ATLCRoomInstance.WallLayer w : walls) {
            r.withWallLayer(w.materialId(), w.thickness());
        }
        return r;
    }

    private ATLCRoomInstance.WallLayer layer(String materialId, double thickness) {
        return new ATLCRoomInstance.WallLayer(materialId, thickness);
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
        LOGGER.info(TAG + "QUALITY SLICE: " + (failed == 0 ? "PASS" : "FAIL")
                + " (" + passed + "/" + (passed + failed) + " checks passed)");
        LOGGER.info(TAG + "=== Phase 1 quality slice verification complete ===");
    }

    private ATLCQualityLab() {
    }
}
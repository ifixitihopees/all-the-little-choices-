package com.allthechoices.core.quality;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/**
 * Dev-only verification of the DEC-055 wall-segment foundation
 * (docs/07_PHASE_SPECS/phase3d_layered_wall_assembly.md). Runs at server start when
 * {@code wallSegmentLab=true}, on a real running server, re-run-safe (pure computation +
 * registry reads — no world writes, no halting, so re-running is always safe).
 *
 * <p>Prints a numbered PASS/FAIL report in the style of ATLCQualityLab's checks. Proves:
 * <ol>
 *   <li>the expanded catalog (DEC-055's 24 materials across the 4 roles) loads and every
 *       material maps to a REAL registered block (the AIR-killer — validates the 12 new entries)</li>
 *   <li>a player-chosen segment (any catalog block: frame -> insulation -> cladding) resolves
 *       through the EXISTING math into R/U/thermal score</li>
 *   <li>insulation CHOICE changes R/U materially (insulation_board vs gray_concrete core)</li>
 *   <li>HOW it was made matters: master batch vs apprentice batch diverges avg batch,
 *       resilience, wear rate AND reconstructed room quality (DEC-043 spine, unchanged)</li>
 *   <li>all 4 DEC-054 roles ride on layers; data-only extension + backward compat hold;
 *       unknown material fails readably</li>
 * </ol>
 *
 * <p>Only vanilla imports here (registries) — no MineColonies, no Structurize, so the lab
 * runs even in a bare dev environment (like QualityLab/BatchLab, no ModList guard needed).
 */
public final class ATLCWallSegmentLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC WallSegmentLab] ";

    private final List<String> results = new ArrayList<>();
    private int passed;
    private int failed;

    public static void run() {
        new ATLCWallSegmentLab().execute();
    }

    private void execute() {
        LOGGER.info(TAG + "=== DEC-055 wall-segment verification starting ===");
        try {
            checkCatalogsLoad();
            checkSchemaVersions();
            checkPhysicalBlocksRegistered();
            ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            checkAnyBlockSegmentResolves(catalogs);
            checkInsulationChoiceMatters(catalogs);
            checkBatchQualityDiverges(catalogs);
            checkAllFourRoles(catalogs);
            checkDataOnlyExtension();
            checkBackwardCompat();
            checkUnknownMaterialReadable();
            checkDescribeLegible(catalogs);
        } catch (RuntimeException e) {
            fail("lab crashed: " + e.getMessage());
            LOGGER.error(TAG + "lab crashed", e);
        }
        report();
    }

    // ---- checks ----

    private void checkCatalogsLoad() {
        ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
        check("catalogs load from jar (DEC-055 expansion)",
                catalogs.materials().size() >= 20,
                catalogs.materials().size() + " materials (expected >= 20 after DEC-055)");
    }

    private void checkSchemaVersions() {
        ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
        check("schema version present (additive-only rule)",
                catalogs.materialsSchemaVersion() >= 1,
                "materials v" + catalogs.materialsSchemaVersion());
    }

    /** The AIR-killer, copied from ATLCQualityLab: every material's physical_block is a REAL registered block. */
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

    /** (a) A player-chosen segment from ANY catalog blocks resolves through the existing math. */
    private void checkAnyBlockSegmentResolves(ATLCCatalogs catalogs) {
        ATLCWallSegment segment = ATLCWallSegment.builder()
                .addLayer("atlc:cobblestone", 1.0, "structure")
                .addLayer("atlc:insulation_board", 1.0, "insulation")
                .addLayer("atlc:birch_planks", 0.5, "exterior_finish")
                .addLayer("atlc:calcite", 0.5, "interior_finish")
                .build();
        double r = segment.thermalResistance(catalogs);
        double u = segment.uValue(catalogs);
        double score = segment.thermalScore(catalogs);
        boolean ok = r > 0 && u > 0 && score >= 0 && score <= 100
                && Math.abs(segment.totalThickness() - 3.0) < 1e-9;
        check("(a) any-block segment resolves R/U/score", ok,
                String.format("R=%.2f U=%.2f score=%.0f thickness=%.1f", r, u, score, segment.totalThickness()));
    }

    /** (b) Insulation choice changes R/U materially — same structure + finish, different core. */
    private void checkInsulationChoiceMatters(ATLCCatalogs catalogs) {
        ATLCWallSegment insulated = ATLCWallSegment.builder()
                .addLayer("atlc:cobblestone", 1.0, "structure")
                .addLayer("atlc:insulation_board", 1.0, "insulation")
                .addLayer("atlc:birch_planks", 0.5, "exterior_finish")
                .build();
        ATLCWallSegment poor = ATLCWallSegment.builder()
                .addLayer("atlc:cobblestone", 1.0, "structure")
                .addLayer("atlc:gray_concrete", 1.0, "insulation")
                .addLayer("atlc:birch_planks", 0.5, "exterior_finish")
                .build();
        double rGood = insulated.thermalResistance(catalogs);
        double rPoor = poor.thermalResistance(catalogs);
        double uGood = insulated.uValue(catalogs);
        double uPoor = poor.uValue(catalogs);
        check("(b) insulation choice changes R/U materially",
                rGood > rPoor + 10.0 && uGood < uPoor,
                String.format("board-core R=%.2f U=%.2f vs concrete-core R=%.2f U=%.2f (delta R %.2f)",
                        rGood, uGood, rPoor, uPoor, rGood - rPoor));
    }

    /** (c) HOW it was made matters: master batch 90 vs apprentice 20 diverges every workmanship stat. */
    private void checkBatchQualityDiverges(ATLCCatalogs catalogs) {
        ATLCWallSegment master = ATLCWallSegment.builder()
                .addLayer("atlc:oak_planks", 1.0, 90.0, "structure")
                .addLayer("atlc:insulation_board", 1.0, 90.0, "insulation")
                .addLayer("atlc:spruce_planks", 0.5, 90.0, "exterior_finish")
                .build();
        ATLCWallSegment apprentice = ATLCWallSegment.builder()
                .addLayer("atlc:oak_planks", 1.0, 20.0, "structure")
                .addLayer("atlc:insulation_board", 1.0, 20.0, "insulation")
                .addLayer("atlc:spruce_planks", 0.5, 20.0, "exterior_finish")
                .build();
        Double mb = master.avgBatchQuality();
        Double ab = apprentice.avgBatchQuality();
        double qMaster = ATLCQualityMath.roomQualityWithBatch(50.0, mb);
        double qApprentice = ATLCQualityMath.roomQualityWithBatch(50.0, ab);
        boolean ok = mb != null && ab != null
                && mb > ab
                && master.resilience(catalogs) > apprentice.resilience(catalogs)
                && master.wearPerDay(catalogs) < apprentice.wearPerDay(catalogs)
                && qMaster > qApprentice;
        check("(c) master vs apprentice batch diverges (wear + room quality)", ok,
                String.format("batch %.0f vs %.0f | resilience %.1f vs %.1f | wear %.3f vs %.3f/day | roomQ(50) %.1f vs %.1f",
                        mb, ab, master.resilience(catalogs), apprentice.resilience(catalogs),
                        master.wearPerDay(catalogs), apprentice.wearPerDay(catalogs), qMaster, qApprentice));
    }

    /** (d) All 4 DEC-054 roles ride on layers (represented as data; scoring is a later axis). */
    private void checkAllFourRoles(ATLCCatalogs catalogs) {
        ATLCWallSegment segment = ATLCWallSegment.builder()
                .addLayer("atlc:granite", 1.0, "structure")
                .addLayer("atlc:insulation_board", 1.0, "insulation")
                .addLayer("atlc:dark_oak_planks", 0.5, "exterior_finish")
                .addLayer("atlc:polished_andesite", 0.5, "interior_finish")
                .build();
        boolean ok = segment.hasRole("structure") && segment.hasRole("insulation")
                && segment.hasRole("exterior_finish") && segment.hasRole("interior_finish")
                && segment.roles().size() == 4;
        check("(d) all 4 DEC-054 roles represented per layer", ok,
                "roles: " + String.join(" -> ", segment.roles()));
    }

    /** Data-only extension: a new material via addMaterial (zero code) feeds a segment. */
    private void checkDataOnlyExtension() {
        ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
        String newMaterialJson = """
                { "id": "atlc:lab_segment_panel", "display": "Lab Segment Panel",
                  "conductivity_k": 0.08, "physical_block": "minecraft:oak_planks",
                  "category": "wall", "era_min": 0 }
                """;
        catalogs.addMaterial(ATLCMaterial.fromJson(JsonParser.parseString(newMaterialJson).getAsJsonObject()));
        ATLCWallSegment segment = ATLCWallSegment.builder()
                .addLayer("atlc:cobblestone", 1.0, "structure")
                .addLayer("atlc:lab_segment_panel", 1.0, "insulation")
                .build();
        check("data-only extension: new material feeds a segment",
                segment.thermalResistance(catalogs) > 0,
                String.format("R=%.2f with runtime-added '%s'", segment.thermalResistance(catalogs), "atlc:lab_segment_panel"));
    }

    /** Backward compat: 2-arg/3-arg WallLayer ctors still work; role null; segment computes. */
    private void checkBackwardCompat() {
        ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
        ATLCRoomInstance.WallLayer legacy2 = new ATLCRoomInstance.WallLayer("atlc:oak_planks", 1);
        ATLCRoomInstance.WallLayer legacy3 = new ATLCRoomInstance.WallLayer("atlc:oak_planks", 1, 75.0);
        ATLCWallSegment segment = ATLCWallSegment.builder()
                .addLayer(legacy2)
                .addLayer(legacy3)
                .build();
        boolean ok = legacy2.role() == null && legacy3.role() == null
                && Double.valueOf(75.0).equals(legacy3.batchQuality())
                && segment.thermalResistance(catalogs) > 0
                && segment.avgBatchQuality() == 75.0;
        check("backward compat: 2/3-arg WallLayer ctors unchanged, segment computes", ok,
                String.format("2-arg role=%s, 3-arg batch=%.0f, segment R=%.2f avgBatch=%.0f",
                        legacy2.role(), legacy3.batchQuality(), segment.thermalResistance(catalogs), segment.avgBatchQuality()));
    }

    /** Unknown material fails readably, naming the id — never AIR, never a crash. */
    private void checkUnknownMaterialReadable() {
        ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
        String errorMessage = "";
        try {
            ATLCWallSegment.builder()
                    .addLayer("atlc:definitely_not_a_material", 1, "structure")
                    .build()
                    .thermalResistance(catalogs);
        } catch (IllegalArgumentException e) {
            errorMessage = e.getMessage();
        }
        check("unknown material fails readably (no AIR, no crash)",
                errorMessage.contains("definitely_not_a_material"),
                errorMessage.isEmpty() ? "NO ERROR THROWN (bad)" : errorMessage);
    }

    /** describe() is legible (educational pillar) — names layers, R/U, batch tier, wear, roles. */
    private void checkDescribeLegible(ATLCCatalogs catalogs) {
        ATLCWallSegment segment = ATLCWallSegment.builder()
                .addLayer("atlc:cobblestone", 1.0, 85.0, "structure")
                .addLayer("atlc:insulation_board", 1.0, null, "insulation")
                .addLayer("atlc:birch_planks", 0.5, null, "exterior_finish")
                .build();
        String description = segment.describe(catalogs);
        check("describe() legible", description.contains("R=") && description.contains("batch")
                && description.contains("wear") && description.contains("structure"),
                description);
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
        LOGGER.info(TAG + "WALL SEGMENT: " + (failed == 0 ? "PASS" : "FAIL")
                + " (" + passed + "/" + (passed + failed) + " checks passed)");
        LOGGER.info(TAG + "=== DEC-055 wall-segment verification complete ===");
    }

    private ATLCWallSegmentLab() {
    }
}
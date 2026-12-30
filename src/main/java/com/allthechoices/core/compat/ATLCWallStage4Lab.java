package com.allthechoices.core.compat;

import java.util.ArrayList;
import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.allthechoices.core.ATLCWallInspectorCommand;
import com.allthechoices.core.building.ATLCCompositeBlocks;
import com.allthechoices.core.building.ATLCCompositeWallBE;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCMaterial;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/**
 * Phase 3D Stage 4 — Inspector + Insulation Gap Closure Lab.
 * 
 * <p>Proves:
 * 1. Inspector output is legible on both demo walls (modern insulated + medieval)
 * 2. Insulation recipe crafts at era 2 and is rejected at era 1 (DEC-043 pattern)
 * 
 * <p>This lab runs on server start, never halts, and is config-gated on {@code wallStage4Lab}.
 */
public final class ATLCWallStage4Lab {

    private static final Logger LOGGER = LogManager.getLogger(ATLCWallStage4Lab.class);
    private static final String TAG = "[ATLC WallStage4Lab] ";

    private final List<String> results = new ArrayList<>();
    private int passed;
    private int failed;

    public static void run(ServerLevel level) {
        new ATLCWallStage4Lab().execute(level);
    }

    private void execute(ServerLevel level) {
        LOGGER.info(TAG + "Starting Phase 3D Stage 4 lab...");
        
        try {
            ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            
            // Check 1: Build and inspect a modern insulated wall
            checkInspectorLegibilityModern(catalogs, level);
            
            // Check 2: Build and inspect a medieval wall
            checkInspectorLegibilityMedieval(catalogs, level);
            
            // Check 3: Insulation recipe era-gate (era 2 accepted, era 1 rejected)
            checkInsulationEraGate(catalogs);
            
        } catch (Exception e) {
            LOGGER.error(TAG + "Lab execution failed", e);
            results.add("ERROR: " + e.getMessage());
            failed++;
        }
        
        logResults();
    }

    // ---- Check 1: Inspector Legibility — Modern Insulated Wall ----

    private void checkInspectorLegibilityModern(ATLCCatalogs catalogs, ServerLevel level) {
        LOGGER.info(TAG + "Check 1: Inspector legibility — modern insulated wall");
        
        BlockPos pos = new BlockPos(100, 65, 100);
        
        // Place composite wall block
        level.setBlock(pos, ATLCCompositeBlocks.COMPOSITE_WALL.get().defaultBlockState(), 3);
        
        // Stamp BE with layers (modern insulated: gray_concrete + insulation_board x2 + gypsum_board)
        if (level.getBlockEntity(pos) instanceof ATLCCompositeWallBE be) {
            List<ATLCCompositeWallBE.Layer> layers = new ArrayList<>();
            layers.add(new ATLCCompositeWallBE.Layer("atlc:gray_concrete", 1, 1.0f, 75.0f));
            layers.add(new ATLCCompositeWallBE.Layer("atlc:insulation_board", 2, 1.0f, 75.0f));
            layers.add(new ATLCCompositeWallBE.Layer("atlc:gypsum_board", 1, 1.0f, 75.0f));
            be.setLayers(layers);
        }
        
        // Generate inspection report
        String report = ATLCWallInspectorCommand.describeWall(level, pos);
        
        // Check for required strings in the report
        boolean hasLayers = report.contains("LAYER DETAILS") && report.contains("Layer 1:") && report.contains("Layer 2:");
        boolean hasRValue = report.contains("Total R-Value:");
        boolean hasUValue = report.contains("Total U-Value:");
        boolean hasBatchQuality = report.contains("Batch Quality:") && report.contains("Fine"); // 75.0 -> Fine tier
        boolean hasConditionTier = report.contains("Condition Tier:") && report.contains("Pristine"); // integrity 1.0 -> Pristine
        
        check("KILL 4a: Inspector legible on modern insulated wall",
                hasLayers && hasRValue && hasUValue && hasBatchQuality && hasConditionTier,
                "Report contains layers/R/U/batch/condition");
        
        LOGGER.info(TAG + "Modern wall report preview:\n" + report.substring(0, Math.min(500, report.length())));
    }

    // ---- Check 2: Inspector Legibility — Medieval Wall ----

    private void checkInspectorLegibilityMedieval(ATLCCatalogs catalogs, ServerLevel level) {
        LOGGER.info(TAG + "Check 2: Inspector legibility — medieval wall");
        
        BlockPos pos = new BlockPos(105, 65, 100);
        
        // Place composite wall block
        level.setBlock(pos, ATLCCompositeBlocks.COMPOSITE_WALL.get().defaultBlockState(), 3);
        
        // Stamp BE with layers (medieval: mud_bricks x2)
        if (level.getBlockEntity(pos) instanceof ATLCCompositeWallBE be) {
            List<ATLCCompositeWallBE.Layer> layers = new ArrayList<>();
            layers.add(new ATLCCompositeWallBE.Layer("atlc:mud_bricks", 2, 0.85f, 45.0f));
            be.setLayers(layers);
        }
        
        // Generate inspection report
        String report = ATLCWallInspectorCommand.describeWall(level, pos);
        
        // Check for required strings in the report
        boolean hasLayers = report.contains("LAYER DETAILS") && report.contains("Layer 1:");
        boolean hasRValue = report.contains("Total R-Value:");
        boolean hasUValue = report.contains("Total U-Value:");
        boolean hasBatchQuality = report.contains("Batch Quality:") && report.contains("Standard"); // 45.0 -> Standard tier
        boolean hasConditionTier = report.contains("Condition Tier:") && report.contains("Pristine"); // integrity 0.85 = 85% -> Pristine (>=80)
        
        check("KILL 4b: Inspector legible on medieval wall",
                hasLayers && hasRValue && hasUValue && hasBatchQuality && hasConditionTier,
                "Report contains layers/R/U/batch/condition");
        
        LOGGER.info(TAG + "Medieval wall report preview:\n" + report.substring(0, Math.min(500, report.length())));
    }

    // ---- Check 3: Insulation Recipe Era-Gate ----

    private void checkInsulationEraGate(ATLCCatalogs catalogs) {
        LOGGER.info(TAG + "Check 3: Insulation recipe era-gate (era 2 accepted, era 1 rejected)");
        
        // The insulation_board material has era_min=2 in materials.json
        // At era 1, it should be rejected; at era 2, it should be accepted
        
        boolean rejectedAtEra1 = false;
        String eraError = "";
        try {
            ATLCMaterial mat = catalogs.material("atlc:insulation_board", 1);
            // If we get here, it wasn't rejected — fail the check
        } catch (IllegalArgumentException e) {
            rejectedAtEra1 = true;
            eraError = e.getMessage();
        }
        
        ATLCMaterial acceptedAtEra2 = null;
        try {
            acceptedAtEra2 = catalogs.material("atlc:insulation_board", 2);
        } catch (IllegalArgumentException e) {
            // Era 2 should accept it; if not, the check below fails readably
        }
        
        check("KILL 4c: Insulation recipe era-gate — insulation_board (era_min 2) rejected at era 1, accepted at era 2",
                rejectedAtEra1 && acceptedAtEra2 != null && acceptedAtEra2.eraMin() == 2,
                "era1 rejected=" + rejectedAtEra1
                        + (eraError.isEmpty() ? "" : " (\"" + eraError + "\")")
                        + ", era2 accepted=" + (acceptedAtEra2 != null));
    }

    // ---- Helper Methods ----

    private void check(String description, boolean condition, String details) {
        if (condition) {
            passed++;
            results.add("✓ " + description);
            LOGGER.info(TAG + "PASS: " + description + " — " + details);
        } else {
            failed++;
            results.add("✗ " + description + " — " + details);
            LOGGER.error(TAG + "FAIL: " + description + " — " + details);
        }
    }

    private void logResults() {
        int total = passed + failed;
        String status = (failed == 0) ? "PASS" : "FAIL";
        LOGGER.info(TAG + "=== RESULTS: " + status + " (" + passed + "/" + total + " checks passed) ===");
        for (String result : results) {
            LOGGER.info(TAG + result);
        }
    }

    private ATLCWallStage4Lab() {
    }
}
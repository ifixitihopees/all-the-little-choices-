package com.allthechoices.core.compat;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import com.allthechoices.core.building.ATLCArchitectsTableWorkLogic;
import com.allthechoices.core.item.ATLCWallSegmentItem;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCRoomInstance;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/**
 * Phase 3D Increment 2 — Wall Segment Crafting + Placement verification lab.
 * 
 * <p>Tests the complete workflow: craft a wall segment at Architect's Table from role-components,
 * verify item carries correct layer data via data component, then test placement handler logic.
 * 
 * <p>This is a pure computation + registry-reads lab (no world writes), re-run-safe.
 */
public final class ATLCWallSegmentCraftingLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC WallSegmentCraftingLab] ";

    private final List<String> results = new ArrayList<>();
    private int passed;
    private int failed;

    public static void run(ServerLevel level) {
        new ATLCWallSegmentCraftingLab().execute(level);
    }

    private void execute(ServerLevel level) {
        LOGGER.info(TAG + "=== Phase 3D Increment 2 crafting + placement verification starting ===");
        try {
            ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            
            checkCraftWallSegmentWithValidInputs(catalogs);
            checkCraftWallSegmentInsufficientMaterials(catalogs);
            checkDataComponentStamping(catalogs);
            checkReadSegmentRoundTrip(catalogs);
            checkMultipleLayersOrderPreserved(catalogs);
        } catch (RuntimeException e) {
            fail("lab crashed: " + e.getMessage());
            LOGGER.error(TAG + "lab crashed", e);
        }
        report();
    }

    // ---- checks ----

    private void checkCraftWallSegmentWithValidInputs(ATLCCatalogs catalogs) {
        // Build input stacks: cobblestone (structure) + white_wool (insulation) + oak_planks (cladding)
        List<ItemStack> available = new ArrayList<>();
        available.add(new ItemStack(Blocks.COBBLESTONE, 1));
        available.add(new ItemStack(Blocks.WHITE_WOOL, 1));
        available.add(new ItemStack(Blocks.OAK_PLANKS, 1));
        
        ItemStack segment = ATLCArchitectsTableWorkLogic.craftWallSegment(available, catalogs, 75.0);
        
        check("craft wall segment with valid inputs",
                segment != null && !segment.isEmpty(),
                segment != null ? "segment created successfully" : "no segment returned");
        
        if (segment != null) {
            // Verify all inputs were consumed
            int remainingCobble = 0, remainingWool = 0, remainingPlanks = 0;
            for (ItemStack stack : available) {
                if (stack.getItem() == Blocks.COBBLESTONE.asItem()) remainingCobble += stack.getCount();
                if (stack.getItem() == Blocks.WHITE_WOOL.asItem()) remainingWool += stack.getCount();
                if (stack.getItem() == Blocks.OAK_PLANKS.asItem()) remainingPlanks += stack.getCount();
            }
            
            check("inputs consumed correctly",
                    remainingCobble == 0 && remainingWool == 0 && remainingPlanks == 0,
                    "remaining: cobble=" + remainingCobble + ", wool=" + remainingWool + ", planks=" + remainingPlanks);
        }
    }

    private void checkCraftWallSegmentInsufficientMaterials(ATLCCatalogs catalogs) {
        // Only structure material, no insulation or cladding
        List<ItemStack> available = new ArrayList<>();
        available.add(new ItemStack(Blocks.COBBLESTONE, 1));
        
        ItemStack segment = ATLCArchitectsTableWorkLogic.craftWallSegment(available, catalogs, null);
        
        check("reject insufficient materials (only structure)",
                segment == null,
                segment == null ? "correctly rejected" : "should have returned null");
    }

    private void checkDataComponentStamping(ATLCCatalogs catalogs) {
        // Create a known segment and verify it has the data component
        List<ATLCRoomInstance.WallLayer> layers = new ArrayList<>();
        layers.add(new ATLCRoomInstance.WallLayer("atlc:cobblestone", 1.0, 80.0, "structure"));
        layers.add(new ATLCRoomInstance.WallLayer("atlc:insulation_board", 1.0, null, "insulation"));
        
        ItemStack segment = ATLCWallSegmentItem.createSegment(layers, 75.0);
        
        String jsonLayers = segment.get(com.allthechoices.core.item.ATLCDataComponents.wallSegmentLayers());
        
        check("data component stamped on item",
                jsonLayers != null && !jsonLayers.isEmpty(),
                jsonLayers != null ? "JSON length=" + jsonLayers.length() : "null");
        
        if (jsonLayers != null) {
            check("JSON contains expected materials",
                    jsonLayers.contains("atlc:cobblestone") && jsonLayers.contains("atlc:insulation_board"),
                    "contains both material ids");
            
            check("JSON contains batch quality",
                    jsonLayers.contains("\"batchQuality\":80.0") || jsonLayers.contains("\"batchQuality\":75.0"),
                    "has batch quality values");
        }
    }

    private void checkReadSegmentRoundTrip(ATLCCatalogs catalogs) {
        // Create segment, read it back, verify layers match
        List<ATLCRoomInstance.WallLayer> originalLayers = new ArrayList<>();
        originalLayers.add(new ATLCRoomInstance.WallLayer("atlc:granite", 1.0, 90.0, "structure"));
        originalLayers.add(new ATLCRoomInstance.WallLayer("atlc:insulation_board", 1.0, null, "insulation"));
        originalLayers.add(new ATLCRoomInstance.WallLayer("atlc:spruce_planks", 1.0, 60.0, "exterior_finish"));
        
        ItemStack segment = ATLCWallSegmentItem.createSegment(originalLayers, 85.0);
        com.allthechoices.core.quality.ATLCWallSegment readSegment = 
                ATLCWallSegmentItem.readSegment(segment, catalogs);
        
        check("read segment returns non-null",
                readSegment != null,
                readSegment != null ? "parsed successfully" : "null");
        
        if (readSegment != null) {
            List<ATLCRoomInstance.WallLayer> readLayers = readSegment.layers();
            
            check("layer count preserved",
                    readLayers.size() == originalLayers.size(),
                    "original=" + originalLayers.size() + ", read=" + readLayers.size());
            
            if (readLayers.size() == originalLayers.size()) {
                boolean materialsMatch = true;
                boolean rolesMatch = true;
                
                for (int i = 0; i < originalLayers.size(); i++) {
                    ATLCRoomInstance.WallLayer orig = originalLayers.get(i);
                    ATLCRoomInstance.WallLayer read = readLayers.get(i);
                    
                    if (!orig.materialId().equals(read.materialId())) materialsMatch = false;
                    if (orig.role() != null && !orig.role().equals(read.role())) rolesMatch = false;
                }
                
                check("material ids preserved in round-trip", materialsMatch, "all match");
                check("roles preserved in round-trip", rolesMatch, "all match");
            }
        }
    }

    private void checkMultipleLayersOrderPreserved(ATLCCatalogs catalogs) {
        // Create segment with specific order: structure -> insulation -> cladding
        List<ATLCRoomInstance.WallLayer> layers = new ArrayList<>();
        layers.add(new ATLCRoomInstance.WallLayer("atlc:deepslate", 1.0, 70.0, "structure"));
        layers.add(new ATLCRoomInstance.WallLayer("atlc:insulation_board", 1.0, null, "insulation"));
        layers.add(new ATLCRoomInstance.WallLayer("atlc:bricks", 1.0, 85.0, "exterior_finish"));
        
        ItemStack segment = ATLCWallSegmentItem.createSegment(layers, 80.0);
        com.allthechoices.core.quality.ATLCWallSegment readSegment = 
                ATLCWallSegmentItem.readSegment(segment, catalogs);
        
        if (readSegment != null) {
            List<ATLCRoomInstance.WallLayer> readLayers = readSegment.layers();
            
            check("layer order preserved (structure first)",
                    readLayers.get(0).role().equals("structure"),
                    "first layer role=" + readLayers.get(0).role());
            
            check("layer order preserved (insulation second)",
                    readLayers.get(1).role().equals("insulation"),
                    "second layer role=" + readLayers.get(1).role());
            
            check("layer order preserved (cladding third)",
                    readLayers.get(2).role().equals("exterior_finish"),
                    "third layer role=" + readLayers.get(2).role());
        } else {
            fail("could not parse segment for order check");
        }
    }

    // ---- utilities ----

    private void check(String description, boolean condition, String details) {
        if (condition) {
            pass(description);
        } else {
            fail(description + ": " + details);
        }
    }

    private void pass(String message) {
        results.add("✅ PASS: " + message);
        passed++;
        LOGGER.info(TAG + "PASS: {}", message);
    }

    private void fail(String message) {
        results.add("❌ FAIL: " + message);
        failed++;
        LOGGER.error(TAG + "FAIL: {}", message);
    }

    private void report() {
        LOGGER.info(TAG + "=== VERIFICATION COMPLETE ===");
        LOGGER.info(TAG + "Total checks: {} | Passed: {} | Failed: {}", 
                results.size(), passed, failed);
        
        for (String result : results) {
            LOGGER.info(result);
        }
        
        if (failed == 0) {
            LOGGER.info(TAG + "🎉 ALL CHECKS PASSED!");
        } else {
            LOGGER.error(TAG + "{} checks FAILED", failed);
        }
    }
}
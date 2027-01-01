package com.allthechoices.core.compat;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import com.allthechoices.core.building.ATLCArchitectsTableWorkLogic;
import com.allthechoices.core.building.ATLCCompositeBlocks;
import com.allthechoices.core.building.ATLCCompositeWall;
import com.allthechoices.core.building.ATLCCompositeWallBE;
import com.allthechoices.core.item.ATLCWallSegmentItem;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCRoomInstance;
import com.allthechoices.core.quality.ATLCWallSegment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Phase 3D Increment 2 — Wall Segment Crafting + Placement verification lab.
 *
 * <p>Tests the complete workflow: craft a wall segment at Architect's Table from role-components,
 * verify item carries correct layer data via data component, then PLACE it in the world and
 * check what the world actually holds.
 *
 * <p>The placement check is new (2026-12-31). This lab's header claimed to test "placement
 * handler logic" but only tested crafting and data — and the placement handler it did not
 * test lived in {@code Item.use()}, which vanilla never calls for a click on a block, so it
 * could not have placed anything. The check below drives the same method the click handler
 * calls ({@link ATLCWallSegmentItem#placeSegment}) and reads the block, the BlockEntity and
 * the blockstate back out of the world, so "placed" means placed.
 *
 * <p>Re-run-safe: the one world write is cleaned up at the end of the check.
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
            checkCraftedSegmentIsOutsideInside(catalogs);
            checkDataComponentStamping(catalogs);
            checkReadSegmentRoundTrip(catalogs);
            checkMultipleLayersOrderPreserved(catalogs);
            checkPlacementStampsWall(level, catalogs);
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

    /**
     * The regression this lab exists for: {@code craftWallSegment} used to emit layers in BUILD
     * order (structure -> insulation -> cladding), but DEC-055 defines {@code ATLCWallSegment} as
     * an immutable OUTSIDE->INSIDE stack and the BE/render path reads layer[0] as the exterior.
     * That put the cladding innermost, so {@code getExteriorMaterial()} never matched a real
     * material and every cutter-made wall rendered the blank default face — "the walls are still
     * a solid block". The cladding must come out first.
     */
    private void checkCraftedSegmentIsOutsideInside(ATLCCatalogs catalogs) {
        List<ItemStack> available = new ArrayList<>();
        available.add(new ItemStack(Blocks.COBBLESTONE, 1));   // structure
        available.add(new ItemStack(Blocks.WHITE_WOOL, 1));    // insulation
        available.add(new ItemStack(Blocks.OAK_PLANKS, 1));    // exterior_finish

        ItemStack segment = ATLCArchitectsTableWorkLogic.craftWallSegment(available, catalogs, 75.0);
        if (segment == null) {
            fail("outside/inside order check: no segment returned");
            return;
        }

        com.allthechoices.core.quality.ATLCWallSegment parsed =
                ATLCWallSegmentItem.readSegment(segment, catalogs);
        if (parsed == null) {
            fail("outside/inside order check: segment did not round-trip");
            return;
        }

        List<ATLCRoomInstance.WallLayer> layers = parsed.layers();
        String outermost = layers.isEmpty() ? "<none>" : layers.get(0).materialId();
        String innermost = layers.isEmpty() ? "<none>" : layers.get(layers.size() - 1).materialId();

        check("crafted segment is outside->inside (cladding outermost)",
                "atlc:oak_planks".equals(outermost),
                "outermost=" + outermost + ", innermost=" + innermost);

        // The exterior material drives the render variant; it must resolve to a real one, not
        // fall through to the blank DEFAULT face.
        com.allthechoices.core.building.ATLCCompositeWall.ExteriorMaterial exterior =
                com.allthechoices.core.building.ATLCCompositeWall.forMaterialId(outermost);
        check("outermost layer resolves to a real render variant",
                exterior != com.allthechoices.core.building.ATLCCompositeWall.ExteriorMaterial.DEFAULT,
                "outermost=" + outermost + " -> " + exterior.getSerializedName());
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

    // ---- placement (world round-trip) ----

    /**
     * Craft a segment from real blocks, place it through the click handler's own method, and
     * assert what the world now holds: the composite wall block, the layer stack in the BE
     * (outside -> inside, with the segment's batch quality), and the render state derived
     * from that stack (exterior material + facing).
     */
    private void checkPlacementStampsWall(ServerLevel level, ATLCCatalogs catalogs) {
        List<ItemStack> available = new ArrayList<>();
        available.add(new ItemStack(Blocks.COBBLESTONE, 1));   // structure
        available.add(new ItemStack(Blocks.WHITE_WOOL, 1));    // insulation
        available.add(new ItemStack(Blocks.OAK_PLANKS, 1));    // exterior_finish

        ItemStack crafted = ATLCArchitectsTableWorkLogic.craftWallSegment(available, catalogs, 75.0);
        ATLCWallSegment segment = crafted == null ? null : ATLCWallSegmentItem.readSegment(crafted, catalogs);
        if (segment == null || segment.layers().isEmpty()) {
            fail("placement: no crafted segment to place");
            return;
        }

        final BlockPos pos = new BlockPos(130, 80, 130);
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()); // clean slate for re-runs

        final Direction facing = Direction.WEST;
        final boolean placed = ATLCWallSegmentItem.placeSegment(level, pos, segment, facing);

        final BlockState state = level.getBlockState(pos);
        check("placement handler puts a composite wall cell in the world",
                placed && state.is(ATLCCompositeBlocks.COMPOSITE_WALL.get()),
                "placed=" + placed + ", block=" + state.getBlock());

        if (state.is(ATLCCompositeBlocks.COMPOSITE_WALL.get())) {
            final String wantExterior = segment.layers().get(0).materialId();
            final ATLCCompositeWall.ExteriorMaterial exterior =
                    state.getValue(ATLCCompositeWall.EXTERIOR_MATERIAL);
            check("placed cell renders the segment's outermost material",
                    exterior == ATLCCompositeWall.forMaterialId(wantExterior),
                    "state exterior=" + exterior.getSerializedName()
                            + ", outermost material=" + wantExterior);

            check("placed cell carries the facing it was placed with",
                    state.getValue(ATLCCompositeWall.FACING) == facing,
                    "state facing=" + state.getValue(ATLCCompositeWall.FACING));

            if (level.getBlockEntity(pos) instanceof ATLCCompositeWallBE be) {
                final List<ATLCCompositeWallBE.Layer> beLayers = be.getLayers();
                check("placed cell's BlockEntity carries the full layer stack",
                        beLayers.size() == segment.layers().size(),
                        "segment layers=" + segment.layers().size() + ", BE layers=" + beLayers.size());

                boolean orderMatches = beLayers.size() == segment.layers().size();
                for (int i = 0; orderMatches && i < beLayers.size(); i++) {
                    orderMatches = beLayers.get(i).material()
                            .equals(segment.layers().get(i).materialId());
                }
                check("placed layers keep the segment's outside->inside order", orderMatches,
                        "BE materials=" + beLayers.stream()
                                .map(ATLCCompositeWallBE.Layer::material).toList());
            } else {
                fail("placement: no composite wall BlockEntity at " + pos);
            }
        }

        // Leave nothing behind — the lab re-runs on every server start.
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        check("placement check cleaned up after itself",
                level.getBlockState(pos).isAir(),
                "state after cleanup=" + level.getBlockState(pos).getBlock());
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
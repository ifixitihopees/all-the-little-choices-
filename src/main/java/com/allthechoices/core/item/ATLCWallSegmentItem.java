package com.allthechoices.core.item;

import java.util.ArrayList;
import java.util.List;

import com.allthechoices.core.building.ATLCCompositeBlocks;
import com.allthechoices.core.building.ATLCCompositeWall;
import com.allthechoices.core.building.ATLCCompositeWallBE;
import com.allthechoices.core.building.ATLCCompositeWallVisuals;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCRoomInstance;
import com.allthechoices.core.quality.ATLCWallSegment;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * DEC-055 increment 2: a craftable wall segment item that carries the full layer stack
 * (structure → insulation → cladding) as data. Produced at the Architect's Table from
 * role-components; consumed at placement to stamp the composite block's BE with what went in.
 *
 * <p>The item is pure data carrier — it doesn't render as a special block, just carries
 * the {@link ATLCWallSegment} in NBT so the player can see what they're placing before
 * they place it. Per-layer batch quality rides on the segment (DEC-043 machinery).
 */
public class ATLCWallSegmentItem extends Item {

    public ATLCWallSegmentItem(Properties properties) {
        super(properties);
    }

    /**
     * Phase 3D Increment 2: Placement handler — right-click with wall segment item.
     * Reads the layer stack from data component, stamps composite block BE at target position.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResultHolder.pass(held);
        }
        
        // Use proper server-side raycast to find target position
        net.minecraft.world.phys.HitResult hitResult = player.pick(5.0, 1.0f, false);
        if (hitResult.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
            return InteractionResultHolder.fail(held);
        }
        
        BlockHitResult blockHit = (BlockHitResult) hitResult;
        BlockPos placePos = blockHit.getBlockPos().relative(blockHit.getDirection());
        
        // Read segment data from the item
        ATLCWallSegment segment = readSegment(held, ATLCCatalogs.loadFromJar());
        if (segment == null) {
            return InteractionResultHolder.fail(held);
        }
        
        // Place composite wall block
        final BlockState placed = ATLCCompositeBlocks.COMPOSITE_WALL.get().defaultBlockState();
        if (!serverLevel.setBlockAndUpdate(placePos, placed)) {
            return InteractionResultHolder.fail(held);
        }

        // Stamp the BE with the layer stack, then drive the render state from it.
        if (serverLevel.getBlockEntity(placePos) instanceof ATLCCompositeWallBE be) {
            List<ATLCCompositeWallBE.Layer> layers = new ArrayList<>();
            for (ATLCRoomInstance.WallLayer wallLayer : segment.layers()) {
                layers.add(new ATLCCompositeWallBE.Layer(
                    wallLayer.materialId(),
                    1, // thickness as int (each layer is 1 block thick)
                    1.0f, // initial integrity
                    wallLayer.batchQuality() != null ? wallLayer.batchQuality().floatValue() : 50.0f
                ));
            }
            be.setLayers(layers);
            ATLCCompositeWallVisuals.apply(serverLevel, placePos, placed, be,
                    exteriorFacingToward(player, placePos));
        }
        
        // Consume one segment item
        held.shrink(1);
        
        return InteractionResultHolder.success(held);
    }

    /**
     * Which way the cladding should face: horizontally toward whoever is placing it.
     * With no building interior to reference yet, "the side the builder stands on" is the
     * only sane default for the exterior face; the opposite side gets the interior finish.
     */
    private static ATLCCompositeWall.WallFacing exteriorFacingToward(final Player player,
                                                                     final BlockPos placePos) {
        final double dx = player.getX() - (placePos.getX() + 0.5);
        final double dz = player.getZ() - (placePos.getZ() + 0.5);
        if (Math.abs(dx) > Math.abs(dz)) {
            return dx > 0
                    ? ATLCCompositeWall.WallFacing.EAST
                    : ATLCCompositeWall.WallFacing.WEST;
        }
        return dz > 0
                ? ATLCCompositeWall.WallFacing.SOUTH
                : ATLCCompositeWall.WallFacing.NORTH;
    }

    /** Create a segment item carrying the given layer stack. */
    public static ItemStack createSegment(List<ATLCRoomInstance.WallLayer> layers, double batchQuality) {
        ItemStack stack = new ItemStack(ATLCItems.WALL_SEGMENT.get());
        
        // Build JSON representation of the layers
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < layers.size(); i++) {
            ATLCRoomInstance.WallLayer layer = layers.get(i);
            if (i > 0) json.append(",");
            json.append("{");
            json.append("\"material\":\"").append(layer.materialId()).append("\",");
            json.append("\"thickness\":").append(layer.thickness()).append(",");
            json.append("\"role\":").append(layer.role() != null ? "\"" + layer.role() + "\"" : "null").append(",");
            json.append("\"batchQuality\":").append(layer.batchQuality() != null ? layer.batchQuality() : batchQuality);
            json.append("}");
        }
        json.append("]");
        
        // Stamp the layers as a data component
        stack.set(ATLCDataComponents.wallSegmentLayers(), json.toString());
        
        return stack;
    }

    /** Read the segment from an item stack (null if not a valid segment). */
    public static ATLCWallSegment readSegment(ItemStack stack, ATLCCatalogs catalogs) {
        if (!stack.is(ATLCItems.WALL_SEGMENT.get())) {
            return null;
        }
        
        String jsonLayers = stack.get(ATLCDataComponents.wallSegmentLayers());
        if (jsonLayers == null || jsonLayers.isEmpty()) {
            return null;
        }
        
        // Parse the simple JSON format: [{"material":"...","thickness":...,"role":"...","batchQuality":...},...]
        ATLCWallSegment.Builder builder = new ATLCWallSegment.Builder();
        
        // Simple parsing — split by },{ and parse each layer
        String[] layerStrings = jsonLayers.substring(1, jsonLayers.length() - 1).split("},\\{");
        for (String layerStr : layerStrings) {
            if (!layerStr.startsWith("{")) layerStr = "{" + layerStr;
            if (!layerStr.endsWith("}")) layerStr = layerStr + "}";
            
            // Extract fields (simple string parsing)
            String material = extractString(layerStr, "material");
            double thickness = extractDouble(layerStr, "thickness");
            String role = extractString(layerStr, "role");
            Double batchQuality = extractDoubleOrNull(layerStr, "batchQuality");
            
            if (material != null && !material.isEmpty()) {
                builder.addLayer(material, thickness, batchQuality, role != null && !role.isEmpty() ? role : null);
            }
        }
        
        return builder.build();
    }
    
    private static String extractString(String json, String key) {
        String search = "\"" + key + "\":\"";
        int start = json.indexOf(search);
        if (start < 0) return null;
        start += search.length();
        int end = json.indexOf("\"", start);
        if (end < 0) return null;
        return json.substring(start, end);
    }
    
    private static double extractDouble(String json, String key) {
        String search = "\"" + key + "\":";
        int start = json.indexOf(search);
        if (start < 0) return 1.0;
        start += search.length();
        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '.')) {
            end++;
        }
        try {
            return Double.parseDouble(json.substring(start, end));
        } catch (NumberFormatException e) {
            return 1.0;
        }
    }
    
    private static Double extractDoubleOrNull(String json, String key) {
        String search = "\"" + key + "\":";
        int start = json.indexOf(search);
        if (start < 0) return null;
        start += search.length();
        // Skip to the value
        while (start < json.length() && json.charAt(start) == ' ') start++;
        if (start >= json.length() || json.charAt(start) == 'n') return null; // null
        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '.')) {
            end++;
        }
        try {
            return Double.parseDouble(json.substring(start, end));
        } catch (NumberFormatException e) {
            return null;
        }
    }


}
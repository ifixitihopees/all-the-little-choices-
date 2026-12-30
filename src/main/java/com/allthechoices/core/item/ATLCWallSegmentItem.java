package com.allthechoices.core.item;

import java.util.List;

import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCRoomInstance;
import com.allthechoices.core.quality.ATLCWallSegment;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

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
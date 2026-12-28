package com.allthechoices.core.quality;

import java.util.List;
import java.util.Locale;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * A room type in the ATLC quality catalog (rooms.json).
 *
 * <p>Room types are the vocabulary buildings are composed from (doc 16 §5: rooms are
 * segments with their own stats; a building is an aggregation, not an object).
 * Adding a room type = one JSON entry, zero code (Phase 1 kill criterion 4).
 *
 * <p>Pure data: no Minecraft imports.
 */
public record ATLCRoomType(
        String id,
        String display,
        String category,
        int comfortBase,
        int idealVolume,
        List<String> furnitureSlots,
        double heatDemandW,
        List<String> satisfies,
        int eraMin) {

    public ATLCRoomType {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("room type id must not be blank");
        }
        if (comfortBase < 0 || comfortBase > 100) {
            throw new IllegalArgumentException("room type " + id + " comfortBase must be 0-100");
        }
        if (idealVolume <= 0) {
            throw new IllegalArgumentException("room type " + id + " needs idealVolume > 0");
        }
        id = id.toLowerCase(Locale.ROOT);
        category = category == null || category.isBlank() ? "misc" : category.toLowerCase(Locale.ROOT);
        furnitureSlots = furnitureSlots == null ? List.of() : List.copyOf(furnitureSlots);
        satisfies = satisfies == null ? List.of() : List.copyOf(satisfies);
    }

    /** Parse one room type entry from catalog JSON. */
    public static ATLCRoomType fromJson(JsonObject obj) {
        String id = obj.has("id") && !obj.get("id").isJsonNull() ? obj.get("id").getAsString() : "<unknown>";
        try {
            return new ATLCRoomType(
                    id,
                    obj.has("display") ? obj.get("display").getAsString() : id,
                    obj.has("category") ? obj.get("category").getAsString() : "misc",
                    obj.get("comfort_base").getAsInt(),
                    obj.get("ideal_volume").getAsInt(),
                    stringList(obj, "furniture_slots"),
                    obj.has("heat_demand_w") ? obj.get("heat_demand_w").getAsDouble() : 0.0,
                    stringList(obj, "satisfies"),
                    obj.has("era_min") ? obj.get("era_min").getAsInt() : 0);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("bad room type entry '" + id + "': " + e.getMessage(), e);
        }
    }

    private static List<String> stringList(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return List.of();
        }
        JsonArray arr = obj.getAsJsonArray(key);
        return arr.asList().stream().map(e -> e.getAsString()).toList();
    }
}
package com.allthechoices.core.quality;

import java.util.Locale;

import com.google.gson.JsonObject;

/**
 * A material in the ATLC quality catalog (materials.json).
 *
 * <p>Phase 1 (docs/07_PHASE_SPECS/phase1_quality_slice.md): this record is where the
 * old "design token maps to AIR" problem dies. Every material carries its
 * {@code physicalBlock} — a real, registered block id ({@code minecraft:oak_planks})
 * — defined once, in data. Design identity and physical identity are the same row.
 *
 * <p>Pure data: no Minecraft imports, so the model is testable and reusable by the
 * Python design tools and future addons (doc 16 extensibility rules).
 *
 * <p>k-values are game-tuned thermal conductivities (higher = conducts heat more
 * easily), not strict real-world SI. They preserve real-world ORDER (wool insulates
 * far better than stone) so the educational pillar holds without drowning players
 * in W/m·K. Tuning happens here and only here.
 */
public record ATLCMaterial(
        String id,
        String display,
        double conductivityK,
        String physicalBlock,
        String category,
        int eraMin,
        int durability) {

    /** Phase 3A (DEC-041): durability when a catalog entry omits the field (additive-only rule). */
    public static final int DURABILITY_DEFAULT = 50;

    /** Pre-Phase-3A constructor: durability defaults to {@link #DURABILITY_DEFAULT} (backward compatible). */
    public ATLCMaterial(
            String id,
            String display,
            double conductivityK,
            String physicalBlock,
            String category,
            int eraMin) {
        this(id, display, conductivityK, physicalBlock, category, eraMin, DURABILITY_DEFAULT);
    }

    public ATLCMaterial {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("material id must not be blank");
        }
        if (conductivityK <= 0) {
            throw new IllegalArgumentException("material " + id + " needs conductivityK > 0");
        }
        if (physicalBlock == null || physicalBlock.isBlank()) {
            throw new IllegalArgumentException("material " + id + " needs a physicalBlock (the AIR-killer)");
        }
        durability = Math.max(0, Math.min(100, durability));
        id = id.toLowerCase(Locale.ROOT);
    }

    /** Parse one material entry from catalog JSON. Throws with the offending id on bad data. */
    public static ATLCMaterial fromJson(JsonObject obj) {
        String id = obj.has("id") && !obj.get("id").isJsonNull() ? obj.get("id").getAsString() : "<unknown>";
        try {
            return new ATLCMaterial(
                    id,
                    obj.has("display") ? obj.get("display").getAsString() : id,
                    obj.get("conductivity_k").getAsDouble(),
                    require(obj, "physical_block"),
                    obj.has("category") ? obj.get("category").getAsString() : "wall",
                    obj.has("era_min") ? obj.get("era_min").getAsInt() : 0,
                    obj.has("durability") && !obj.get("durability").isJsonNull()
                            ? obj.get("durability").getAsInt() : DURABILITY_DEFAULT);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("bad material entry '" + id + "': " + e.getMessage(), e);
        }
    }

    static String require(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            throw new IllegalArgumentException("missing required field '" + key + "'");
        }
        return obj.get(key).getAsString();
    }
}
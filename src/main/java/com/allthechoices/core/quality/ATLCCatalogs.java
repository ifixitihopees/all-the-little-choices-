package com.allthechoices.core.quality;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Loads + validates the two quality catalogs (materials.json, rooms.json) and holds
 * them for the runtime. This is the extensibility contract (doc 16 §5, Phase 1 kill
 * criterion 4): new room types and materials are JSON entries, never code.
 *
 * <p>Catalogs ship in the mod jar under {@code data/atlc_core/quality/} and can be
 * extended at runtime ({@link #addMaterial}/{@link #addRoomType}) — the lab proves
 * data-only extension works by adding entries after load. Datapack override of the
 * jar catalogs is a Phase 2+ concern; the load path is already resource-based.
 *
 * <p>Additive-only rule: {@code schema_version} on every catalog; unknown fields are
 * ignored; bad entries fail with a readable message naming the entry, never a crash.
 */
public final class ATLCCatalogs {

    public static final String MATERIALS_PATH = "data/atlc_core/quality/materials.json";
    public static final String ROOMS_PATH = "data/atlc_core/quality/rooms.json";

    private final Map<String, ATLCMaterial> materials = new LinkedHashMap<>();
    private final Map<String, ATLCRoomType> roomTypes = new LinkedHashMap<>();
    private int materialsSchemaVersion = -1;
    private int roomsSchemaVersion = -1;

    private ATLCCatalogs() {
    }

    /** Load both catalogs from the mod jar. Throws IllegalStateException with a readable message on bad data. */
    public static ATLCCatalogs loadFromJar() {
        ATLCCatalogs catalogs = new ATLCCatalogs();
        catalogs.loadResource(MATERIALS_PATH, true);
        catalogs.loadResource(ROOMS_PATH, false);
        return catalogs;
    }

    private void loadResource(String path, boolean isMaterials) {
        try (InputStream in = ATLCCatalogs.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("catalog missing from jar: " + path);
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            int version = root.has("schema_version") ? root.get("schema_version").getAsInt() : 1;
            JsonArray entries = root.getAsJsonArray(isMaterials ? "materials" : "room_types");
            if (entries == null) {
                throw new IllegalStateException("catalog " + path + " has no '"
                        + (isMaterials ? "materials" : "room_types") + "' array");
            }
            for (JsonElement e : entries) {
                JsonObject obj = e.getAsJsonObject();
                if (isMaterials) {
                    ATLCMaterial m = ATLCMaterial.fromJson(obj);
                    materials.put(m.id(), m);
                } else {
                    ATLCRoomType r = ATLCRoomType.fromJson(obj);
                    roomTypes.put(r.id(), r);
                }
            }
            if (isMaterials) {
                materialsSchemaVersion = version;
            } else {
                roomsSchemaVersion = version;
            }
        } catch (IOException ex) {
            throw new IllegalStateException("failed reading catalog " + path, ex);
        }
    }

    /** Data-only extension point (kill criterion 4): add/override a material at runtime. */
    public ATLCCatalogs addMaterial(ATLCMaterial material) {
        materials.put(material.id(), material);
        return this;
    }

    /** Data-only extension point (kill criterion 4): add/override a room type at runtime. */
    public ATLCCatalogs addRoomType(ATLCRoomType roomType) {
        roomTypes.put(roomType.id(), roomType);
        return this;
    }

    /** Resolve a material by id. Readable error naming the id — never AIR, never a crash. */
    public ATLCMaterial material(String id) {
        ATLCMaterial m = materials.get(id);
        if (m == null) {
            throw new IllegalArgumentException("unknown material '" + id + "' (known: "
                    + String.join(", ", materials.keySet()) + ")");
        }
        return m;
    }

    /**
     * Resolve a material by id, enforcing its {@code era_min} against the given era (Phase 2B,
     * research-gated materials, DEC-037). A material below its era is rejected with a readable
     * message naming the material and the era gap — data-only gating, zero code per material.
     * The real research tree (universities/focus points) is Phase 4; here era is a single number.
     */
    public ATLCMaterial material(String id, int era) {
        ATLCMaterial m = material(id);
        if (m.eraMin() > era) {
            throw new IllegalArgumentException("material '" + id + "' requires era " + m.eraMin()
                    + " but the nation is only era " + era + " — research it first");
        }
        return m;
    }

    /** Resolve a room type by id. Readable error naming the id. */
    public ATLCRoomType roomType(String id) {
        ATLCRoomType r = roomTypes.get(id);
        if (r == null) {
            throw new IllegalArgumentException("unknown room type '" + id + "' (known: "
                    + String.join(", ", roomTypes.keySet()) + ")");
        }
        return r;
    }

    public Map<String, ATLCMaterial> materials() {
        return Collections.unmodifiableMap(materials);
    }

    public Map<String, ATLCRoomType> roomTypes() {
        return Collections.unmodifiableMap(roomTypes);
    }

    public int materialsSchemaVersion() {
        return materialsSchemaVersion;
    }

    public int roomsSchemaVersion() {
        return roomsSchemaVersion;
    }
}
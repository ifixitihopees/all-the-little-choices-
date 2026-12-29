package com.allthechoices.core.wall;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCMaterial;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

/**
 * Data-driven reverse index (Phase 3D Stage 1): physical block -> catalog material id,
 * built from {@code materials.json}'s {@code physical_block} column. This is what lets
 * the voxel-scan reader recognise loose vanilla blocks as wall materials WITHOUT
 * hardcoding a single block: a new catalog material is indexed automatically, zero
 * code (doc 16 extensibility rules, kill criterion 4).
 *
 * <p>First-wins on duplicate physical blocks ({@code putIfAbsent}): the catalog's own
 * iteration order decides, so two materials sharing one physical block resolve
 * deterministically instead of flipping with map order.
 *
 * <p>Block keys go through {@code BuiltInRegistries.BLOCK.getKey(block).toString()}
 * — the same "namespace:path" string shape the catalog's {@code physical_block}
 * strings use (proven in {@code ATLCDOBlockSanityLab}). An unregistered block
 * (null key) simply maps to nothing.
 */
public final class ATLCBlockMaterialIndex {

    private final Map<String, String> physicalBlockToMaterialId;

    private ATLCBlockMaterialIndex(final Map<String, String> physicalBlockToMaterialId) {
        this.physicalBlockToMaterialId = physicalBlockToMaterialId;
    }

    /** Build the index from a catalog's materials. Rebuild freely — catalogs mutate at runtime. */
    public static ATLCBlockMaterialIndex fromCatalog(final ATLCCatalogs catalogs) {
        final Map<String, String> map = new LinkedHashMap<>();
        for (final ATLCMaterial material : catalogs.materials().values()) {
            map.putIfAbsent(material.physicalBlock(), material.id());
        }
        return new ATLCBlockMaterialIndex(Map.copyOf(map));
    }

    /** The material id this physical block represents, empty when unmapped (decor, stone, ...). */
    public Optional<String> materialFor(final Block block) {
        final ResourceLocation key = BuiltInRegistries.BLOCK.getKey(block);
        if (key == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(physicalBlockToMaterialId.get(key.toString()));
    }

    /** Number of distinct physical blocks mapped (report/log sanity). */
    public int size() {
        return physicalBlockToMaterialId.size();
    }
}

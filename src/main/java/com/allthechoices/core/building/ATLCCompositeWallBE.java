package com.allthechoices.core.building;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The composite wall's layer stack (Phase 3D Stage 0b, DEC-053 D1 a'). One BE per wall
 * cell; each {@link Layer} is one material stratum carrying its own thickness, integrity
 * and batch quality, so the wall degrades per-layer instead of as one smeared block.
 *
 * <p>This is the payload the Stage 0b spike exists to prove persistent: the layer stack
 * is written to chunk NBT by {@code saveAdditional} and read back by {@code loadAdditional}
 * (both take a {@code HolderLookup.Provider} in 1.21.1 — a 1-arg override would not
 * compile-match). The blueprint carries only block placement; the BE + its stack are
 * minted/stamped world-side and survive a full server stop (save) + restart (load) via
 * the chunk's BlockEntity serialization.
 *
 * <p>The constructor references {@code ATLCCompositeBlocks.COMPOSITE_WALL_TYPE} as a
 * qualified cross-class self-reference: the factory lambda / {@code newBlockEntity} runs
 * at world load, long after registration, so the DeferredHolder is populated by then
 * (an unqualified self-reference inside the same class's lambda would be illegal — see
 * {@code ATLCBlockEntities} javadoc).
 */
public class ATLCCompositeWallBE extends BlockEntity {

    /**
     * One material stratum of the wall. A plain record: the spike compares layers
     * field-by-field (floats via {@code Float.floatToIntBits}) rather than relying on
     * record equals, but the value shape is exactly what persists to NBT.
     */
    public record Layer(String material, int thickness, float integrity, float batchQuality) {

        public CompoundTag save() {
            final CompoundTag tag = new CompoundTag();
            tag.putString("material", material);
            tag.putInt("thickness", thickness);
            tag.putFloat("integrity", integrity);
            tag.putFloat("batchQuality", batchQuality);
            return tag;
        }

        public static Layer load(final CompoundTag tag) {
            return new Layer(
                    tag.getString("material"),
                    tag.getInt("thickness"),
                    tag.getFloat("integrity"),
                    tag.getFloat("batchQuality"));
        }

        @Override
        public String toString() {
            return material + " x" + thickness + " @i" + integrity + " @q" + batchQuality;
        }
    }

    private List<Layer> layers = new ArrayList<>();

    public ATLCCompositeWallBE(final BlockPos pos, final BlockState state) {
        super(ATLCCompositeBlocks.COMPOSITE_WALL_TYPE.get(), pos, state);
    }

    public List<Layer> getLayers() {
        return layers;
    }

    /** Replace the whole stack and flag the BE dirty so it is written on chunk save. */
    public void setLayers(final List<Layer> layers) {
        this.layers = new ArrayList<>(layers);
        setChanged();
    }

    /**
     * Get the exterior material for rendering (Phase 3D Stage 4).
     * Returns the enum value matching the outermost layer's material id.
     * Maps catalog material ids to blockstate enum values.
     */
    public ATLCCompositeWall.ExteriorMaterial getExteriorMaterial() {
        if (layers.isEmpty()) {
            return ATLCCompositeWall.ExteriorMaterial.DEFAULT;
        }
        // Layer 0 is the outermost layer (outside->inside order per DEC-054 convention)
        String materialId = layers.get(0).material();
        
        // Map catalog material ids to enum values
        if (materialId.equals("atlc:gray_concrete")) {
            return ATLCCompositeWall.ExteriorMaterial.GRAY_CONCRETE;
        } else if (materialId.equals("atlc:bricks")) {
            return ATLCCompositeWall.ExteriorMaterial.BRICKS;
        } else if (materialId.equals("atlc:mud_bricks")) {
            return ATLCCompositeWall.ExteriorMaterial.MUD_BRICKS;
        }
        
        return ATLCCompositeWall.ExteriorMaterial.DEFAULT;
    }

    @Override
    protected void saveAdditional(final CompoundTag tag, final HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        final ListTag list = new ListTag();
        for (final Layer layer : layers) {
            list.add(layer.save());
        }
        tag.put("layers", list);
    }

    @Override
    protected void loadAdditional(final CompoundTag tag, final HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        final List<Layer> loaded = new ArrayList<>();
        final ListTag list = tag.getList("layers", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            loaded.add(Layer.load(list.getCompound(i)));
        }
        this.layers = loaded;
    }
}
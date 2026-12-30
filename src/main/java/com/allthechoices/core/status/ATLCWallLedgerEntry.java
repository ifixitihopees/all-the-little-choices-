package com.allthechoices.core.status;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * One entry in the wall ledger (Phase 3D Stage 3, D2-i): records the per-layer batch quality
 * and integrity for a placed composite wall block. This is the persistent record that allows
 * room quality to reflect how well the wall was built (master vs apprentice), even after
 * save/load.
 *
 * <p>Pure data + NBT serialization; no Minecraft world logic here. The {@code SavedData}
 * wrapper lives in the colony package.
 */
public final class ATLCWallLedgerEntry {

    /** One layer's recorded state at assembly time. */
    public record LayerRecord(String materialId, double thickness, Double batchQuality, float integrity) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("materialId", materialId);
            tag.putDouble("thickness", thickness);
            if (batchQuality != null) {
                tag.putDouble("batchQuality", batchQuality);
            }
            tag.putFloat("integrity", integrity);
            return tag;
        }

        public static LayerRecord load(CompoundTag tag) {
            String mat = tag.getString("materialId");
            double thick = tag.getDouble("thickness");
            Double batch = tag.contains("batchQuality", Tag.TAG_DOUBLE) ? tag.getDouble("batchQuality") : null;
            float integ = tag.getFloat("integrity");
            return new LayerRecord(mat, thick, batch, integ);
        }
    }

    private final BlockPos pos;
    private final List<LayerRecord> layers;

    public ATLCWallLedgerEntry(BlockPos pos, List<LayerRecord> layers) {
        this.pos = pos.immutable();
        this.layers = List.copyOf(layers);
    }

    public BlockPos pos() {
        return pos;
    }

    public List<LayerRecord> layers() {
        return layers;
    }

    // ---- Persistence ----

    public void writeToNBT(CompoundTag tag) {
        tag.putInt("x", pos.getX());
        tag.putInt("y", pos.getY());
        tag.putInt("z", pos.getZ());
        
        ListTag list = new ListTag();
        for (LayerRecord layer : layers) {
            list.add(layer.save());
        }
        tag.put("layers", list);
    }

    public static ATLCWallLedgerEntry readFromNBT(CompoundTag tag) {
        BlockPos pos = new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z"));
        List<LayerRecord> layers = new ArrayList<>();
        ListTag list = tag.getList("layers", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            layers.add(LayerRecord.load(list.getCompound(i)));
        }
        return new ATLCWallLedgerEntry(pos, layers);
    }

    @Override
    public String toString() {
        return "WallLedger[" + pos + ", layers=" + layers.size() + "]";
    }
}
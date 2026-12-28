package com.allthechoices.core.quality;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * One persisted room's wear state (Phase 3A, DEC-041): condition + the build snapshot
 * that determines its decay rate. Lives in the status ledger's {@code rooms} section
 * (additive schema v2) so condition survives server restarts.
 *
 * <p>The snapshot (avg batch quality + durability) is stored WITH the condition so a
 * wear rate can be recomputed later without re-deriving the room's build — and so an
 * old save's decay is reproducible even if catalogs change.
 *
 * <p>Room ids are strings by convention (lab fixtures: readable ids like
 * {@code ATLC-Wear-Apprentice-1}; the Wear Yard: {@code wearyard:oak_apprentice}).
 * Binding to real MineColonies building blocks is a later milestone (spec §"out of scope").
 */
public record ATLCRoomWear(
        String roomId,
        double condition,
        Double avgBatchQuality,
        double durabilitySnapshot) {

    public static final String NBT_ROOM_ID = "roomId";
    public static final String NBT_CONDITION = "condition";
    public static final String NBT_AVG_BATCH = "avgBatchQuality";
    public static final String NBT_DURABILITY = "durability";

    public ATLCRoomWear {
        if (roomId == null || roomId.isBlank()) {
            throw new IllegalArgumentException("room wear needs a roomId");
        }
        condition = ATLCQualityMath.clamp100(condition);
        durabilitySnapshot = ATLCQualityMath.clamp100(durabilitySnapshot);
        if (avgBatchQuality != null) {
            avgBatchQuality = ATLCQualityMath.clamp100(avgBatchQuality);
        }
    }

    /** Condition points lost per day for this snapshot (same formula as the room model). */
    public double wearPerDay() {
        final double batch = avgBatchQuality == null
                ? ATLCWearEngine.BATCH_QUALITY_WHEN_UNKNOWN : avgBatchQuality;
        return ATLCQualityMath.wearPerDay(batch, durabilitySnapshot);
    }

    public void writeToNBT(final CompoundTag tag) {
        tag.putString(NBT_ROOM_ID, roomId);
        tag.putDouble(NBT_CONDITION, condition);
        if (avgBatchQuality != null) {
            tag.putDouble(NBT_AVG_BATCH, avgBatchQuality);
        }
        tag.putDouble(NBT_DURABILITY, durabilitySnapshot);
    }

    public static ATLCRoomWear readFromNBT(final CompoundTag tag) {
        final Double batch = tag.contains(NBT_AVG_BATCH, Tag.TAG_DOUBLE)
                ? tag.getDouble(NBT_AVG_BATCH) : null;
        return new ATLCRoomWear(
                tag.getString(NBT_ROOM_ID),
                tag.getDouble(NBT_CONDITION),
                batch,
                tag.getDouble(NBT_DURABILITY));
    }

    /** Legibility string — one room's wear in one line. */
    public String describe() {
        return String.format("%s: condition %.1f/100 (~%.2f/day, batch %s, durability %.0f)",
                roomId, condition, wearPerDay(),
                avgBatchQuality == null ? "unmeasured" : String.format("%.0f", avgBatchQuality),
                durabilitySnapshot);
    }
}
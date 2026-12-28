package com.allthechoices.core.colony;

import com.allthechoices.core.status.ATLCStatusStore;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The world-save bridge for the ATLC status ledger (Phase 2A). This is the ONLY
 * MC-touching persistence piece: it extends vanilla {@link SavedData} and delegates
 * serialization to the pure {@link ATLCStatusStore}, keeping that class Minecraft-free.
 *
 * <p>API runtime-verified against the 1.21.1 mapped jar (DEC-042 recon):
 * {@code ServerLevel.getDataStorage()} -> {@code DimensionDataStorage.computeIfAbsent(
 * SavedData.Factory, name)} loads-or-creates; {@code Factory(Supplier, BiFunction)}
 * supplies the constructor + deserializer; {@code setDirty()} marks for the next world
 * save. The overworld's {@code data} folder is the storage location.
 *
 * <p>Lifecycle: {@link #get(ServerLevel)} is called once at server start (guarded); the
 * collector mutates {@link #store()} in memory and calls {@link #persist()} (setDirty)
 * once per flush — batched, never per tick (perf budget §7).
 */
public final class ATLCStatusSavedData extends SavedData {

    public static final String NAME = "atlc_status_store";

    /** Engine factory: constructor + deserializer (verified signatures, 1.21.1). */
    public static final SavedData.Factory<ATLCStatusSavedData> FACTORY =
            new SavedData.Factory<>(ATLCStatusSavedData::new, ATLCStatusSavedData::load);

    private final ATLCStatusStore store;

    /** Empty store — used when the world has no saved ledger yet. */
    public ATLCStatusSavedData() {
        this.store = new ATLCStatusStore();
    }

    private ATLCStatusSavedData(final ATLCStatusStore store) {
        this.store = store;
    }

    /** Load-or-create the ledger for this level's data storage. */
    public static ATLCStatusSavedData get(final ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public ATLCStatusStore store() {
        return store;
    }

    /** Mark the ledger dirty so the next world save persists it (batched — call per flush). */
    public void persist() {
        setDirty();
    }

    @Override
    public CompoundTag save(final CompoundTag tag, final HolderLookup.Provider provider) {
        store.writeToNBT(tag);
        return tag;
    }

    /** Deserializer the engine calls when loading the ledger back from disk. */
    public static ATLCStatusSavedData load(final CompoundTag tag, final HolderLookup.Provider provider) {
        return new ATLCStatusSavedData(ATLCStatusStore.readFromNBT(tag));
    }
}
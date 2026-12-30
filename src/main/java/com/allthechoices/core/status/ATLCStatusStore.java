package com.allthechoices.core.status;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;

import com.allthechoices.core.quality.ATLCCitizenStats;
import com.allthechoices.core.quality.ATLCRoomWear;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * The persistent ledger (Phase 2A): colony statuses by colony id, the nation status, and
 * every citizen's {@link ATLCCitizenStats} keyed by (colony, citizen). THIS is the source
 * of truth the bridge re-attaches from on load (DEC-039 carry-over) — the engine drops
 * our happiness modifier on its own save/load (its {@code VALID_HAPPINESS_MODIFIERS} set
 * isn't extensible), so the ledger must outlive the world save.
 *
 * <p>Pure: only {@code net.minecraft.nbt.*}. The {@code SavedData} wrapper that ties this
 * to the world's save system lives in the {@code colony} package (MC-touching), keeping
 * this class testable without a running server.
 *
 * <p><b>Batched dirty-flag writes (perf budget §7).</b> Mutations call {@link #markChanged()};
 * the persistence layer flushes once per recompute/flush cycle — never per tick, never per
 * citizen. {@link #consumeChanged()} lets the wrapper see "did anything actually change".
 */
public final class ATLCStatusStore {

    /** Key for a citizen's stats: (colony id, citizen id). Both are engine ints. */
    public record CitizenKey(int colonyId, int citizenId) {
    }

    // ---- NBT keys ----
    public static final String NBT_COLONIES = "colonies";
    public static final String NBT_COLONY_ID = "colonyId";
    public static final String NBT_COLONY_STATUS = "status";
    public static final String NBT_NATION = "nation";
    public static final String NBT_CITIZENS = "citizens";
    public static final String NBT_CITIZEN_ID = "citizenId";
    public static final String NBT_STATS = "stats";
    /** Phase 3A (DEC-041): per-room wear states (additive section; absent in v1 saves). */
    public static final String NBT_ROOMS = "rooms";
    /** Phase 3D Stage 3 (D2-i): wall ledger keyed by BlockPos string. Additive; absent in v2 saves. */
    public static final String NBT_WALL_LEDGER = "wallLedger";
    /** v3 adds the wall ledger section; v2 saves load with an empty ledger map. */
    public static final int SCHEMA_VERSION = 3;
    public static final String NBT_SCHEMA = "schemaVersion";

    private final Map<Integer, ATLCColonyStatus> colonyStatuses = new LinkedHashMap<>();
    private final Map<CitizenKey, ATLCCitizenStats> citizenStats = new LinkedHashMap<>();
    private final Map<String, ATLCRoomWear> roomWear = new LinkedHashMap<>();
    /** Phase 3D Stage 3: wall batch-quality ledger keyed by BlockPos.toString(). */
    private final Map<String, ATLCWallLedgerEntry> wallLedger = new LinkedHashMap<>();
    private ATLCNationStatus nationStatus = new ATLCNationStatus();
    private boolean changed;

    public ATLCStatusStore() {
    }

    // ---- dirty flag (batched writes) ----

    public void markChanged() {
        changed = true;
    }

    public boolean hasChanged() {
        return changed;
    }

    /** Returns whether anything changed AND clears the flag (wrapper flush hook). */
    public boolean consumeChanged() {
        final boolean was = changed;
        changed = false;
        return was;
    }

    // ---- colony status ----

    public ATLCColonyStatus getColonyStatus(final int colonyId) {
        return colonyStatuses.get(colonyId);
    }

    public void setColonyStatus(final int colonyId, final ATLCColonyStatus status) {
        colonyStatuses.put(colonyId, status);
        markChanged();
    }

    public Collection<ATLCColonyStatus> colonyStatuses() {
        return colonyStatuses.values();
    }

    public int colonyCount() {
        return colonyStatuses.size();
    }

    // ---- nation status ----

    public ATLCNationStatus nationStatus() {
        return nationStatus;
    }

    public void setNationStatus(final ATLCNationStatus nation) {
        this.nationStatus = nation;
        markChanged();
    }

    // ---- citizen stats ----

    public ATLCCitizenStats getCitizenStats(final int colonyId, final int citizenId) {
        return citizenStats.get(new CitizenKey(colonyId, citizenId));
    }

    public void putCitizenStats(final int colonyId, final int citizenId, final ATLCCitizenStats stats) {
        citizenStats.put(new CitizenKey(colonyId, citizenId), stats);
        markChanged();
    }

    public void removeCitizenStats(final int colonyId, final int citizenId) {
        citizenStats.remove(new CitizenKey(colonyId, citizenId));
        markChanged();
    }

    public int citizenCount() {
        return citizenStats.size();
    }

    public Set<CitizenKey> citizenKeys() {
        return new LinkedHashSet<>(citizenStats.keySet());
    }

    /** Cleanup pass: drop stats for citizens no longer alive (dead / left the colony). */
    public void retainCitizenKeys(final Set<CitizenKey> alive) {
        citizenStats.keySet().retainAll(alive);
        markChanged();
    }

    // ---- room wear (Phase 3A) ----

    public ATLCRoomWear getRoomWear(final String roomId) {
        return roomWear.get(roomId);
    }

    public void putRoomWear(final ATLCRoomWear wear) {
        roomWear.put(wear.roomId(), wear);
        markChanged();
    }

    public int roomWearCount() {
        return roomWear.size();
    }

    public Collection<ATLCRoomWear> roomWearEntries() {
        return roomWear.values();
    }

    // ---- wall ledger (Phase 3D Stage 3) ----

    public ATLCWallLedgerEntry getWallLedgerEntry(final BlockPos pos) {
        return wallLedger.get(pos.toString());
    }

    public void putWallLedgerEntry(final ATLCWallLedgerEntry entry) {
        wallLedger.put(entry.pos().toString(), entry);
        markChanged();
    }

    public int wallLedgerCount() {
        return wallLedger.size();
    }

    // ---- persistence (explicit NBT, additive-only; schema_version bumps additively) ----

    public void writeToNBT(final CompoundTag tag) {
        tag.putInt(NBT_SCHEMA, SCHEMA_VERSION);

        final ListTag colonies = new ListTag();
        for (final Map.Entry<Integer, ATLCColonyStatus> e : colonyStatuses.entrySet()) {
            final CompoundTag entry = new CompoundTag();
            entry.putInt(NBT_COLONY_ID, e.getKey());
            final CompoundTag statusTag = new CompoundTag();
            e.getValue().writeToNBT(statusTag);
            entry.put(NBT_COLONY_STATUS, statusTag);
            colonies.add(entry);
        }
        tag.put(NBT_COLONIES, colonies);

        final CompoundTag nationTag = new CompoundTag();
        nationStatus.writeToNBT(nationTag);
        tag.put(NBT_NATION, nationTag);

        final ListTag citizens = new ListTag();
        for (final Map.Entry<CitizenKey, ATLCCitizenStats> e : citizenStats.entrySet()) {
            final CompoundTag entry = new CompoundTag();
            entry.putInt(NBT_COLONY_ID, e.getKey().colonyId());
            entry.putInt(NBT_CITIZEN_ID, e.getKey().citizenId());
            final CompoundTag statsTag = new CompoundTag();
            e.getValue().writeToNBT(statsTag);
            entry.put(NBT_STATS, statsTag);
            citizens.add(entry);
        }
        tag.put(NBT_CITIZENS, citizens);

        // Phase 3A rooms section — written only when non-empty (absent section = v1 shape,
        // which older readers and new readers both treat as "no wear tracked yet").
        if (!roomWear.isEmpty()) {
            final ListTag rooms = new ListTag();
            for (final ATLCRoomWear wear : roomWear.values()) {
                final CompoundTag entry = new CompoundTag();
                wear.writeToNBT(entry);
                rooms.add(entry);
            }
            tag.put(NBT_ROOMS, rooms);
        }

        // Phase 3D Stage 3 wall ledger — written only when non-empty (absent = v2 shape).
        if (!wallLedger.isEmpty()) {
            final ListTag walls = new ListTag();
            for (final ATLCWallLedgerEntry entry : wallLedger.values()) {
                final CompoundTag wallTag = new CompoundTag();
                entry.writeToNBT(wallTag);
                walls.add(wallTag);
            }
            tag.put(NBT_WALL_LEDGER, walls);
        }
    }

    public static ATLCStatusStore readFromNBT(final CompoundTag tag) {
        final ATLCStatusStore store = new ATLCStatusStore();
        // schema_version is additive-only: unknown/newer fields are simply ignored.

        final ListTag colonies = tag.getList(NBT_COLONIES, Tag.TAG_COMPOUND);
        for (int i = 0; i < colonies.size(); i++) {
            final CompoundTag entry = colonies.getCompound(i);
            final int colonyId = entry.getInt(NBT_COLONY_ID);
            store.colonyStatuses.put(colonyId, ATLCColonyStatus.readFromNBT(entry.getCompound(NBT_COLONY_STATUS)));
        }

        if (tag.contains(NBT_NATION, Tag.TAG_COMPOUND)) {
            store.nationStatus = ATLCNationStatus.readFromNBT(tag.getCompound(NBT_NATION));
        }

        final ListTag citizens = tag.getList(NBT_CITIZENS, Tag.TAG_COMPOUND);
        for (int i = 0; i < citizens.size(); i++) {
            final CompoundTag entry = citizens.getCompound(i);
            final CitizenKey key = new CitizenKey(entry.getInt(NBT_COLONY_ID), entry.getInt(NBT_CITIZEN_ID));
            store.citizenStats.put(key, ATLCCitizenStats.readFromNBT(entry.getCompound(NBT_STATS)));
        }

        // Phase 3A rooms section is additive: a v1 save has no "rooms" tag -> empty map,
        // and every room simply starts at condition 100 (new-build default).
        if (tag.contains(NBT_ROOMS, Tag.TAG_LIST)) {
            final ListTag rooms = tag.getList(NBT_ROOMS, Tag.TAG_COMPOUND);
            for (int i = 0; i < rooms.size(); i++) {
                final ATLCRoomWear wear = ATLCRoomWear.readFromNBT(rooms.getCompound(i));
                store.roomWear.put(wear.roomId(), wear);
            }
        }

        // Phase 3D Stage 3 wall ledger is additive: a v2 save has no "wallLedger" tag -> empty map.
        if (tag.contains(NBT_WALL_LEDGER, Tag.TAG_LIST)) {
            final ListTag walls = tag.getList(NBT_WALL_LEDGER, Tag.TAG_COMPOUND);
            for (int i = 0; i < walls.size(); i++) {
                final ATLCWallLedgerEntry entry = ATLCWallLedgerEntry.readFromNBT(walls.getCompound(i));
                store.wallLedger.put(entry.pos().toString(), entry);
            }
        }
        return store;
    }

    /** Legibility string — ledger size in one line. */
    public String describe() {
        return String.format("colonies=%d citizens=%d rooms=%d walls=%d nation=[%s]",
                colonyCount(), citizenCount(), roomWearCount(), wallLedgerCount(), nationStatus.describe());
    }
}
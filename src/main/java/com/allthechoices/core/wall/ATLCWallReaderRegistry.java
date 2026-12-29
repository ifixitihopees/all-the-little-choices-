package com.allthechoices.core.wall;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.allthechoices.core.quality.ATLCCatalogs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/**
 * Ordered dispatch over the {@link ATLCWallShapeReader} strategies (Phase 3D
 * Stage 1): try each reader's {@code supports} in registration order, first hit
 * wins, empty Optional when nothing claims the anchor. This is the ONE entry
 * point downstream systems use — "read the wall at this block" — and the place
 * new shapes plug into without touching existing code.
 *
 * <p>Default order: {@link CompositeWallShapeReader} FIRST (ATLC's own block is
 * the primary, most precise source), {@link VoxelScanWallShapeReader} second
 * (the general fallback for deco/legacy geometry). The block-material index is
 * built from the catalog and shared with the voxel reader; rebuild it with
 * {@link #withCatalog(ATLCCatalogs)}-style re-creation after runtime catalog
 * extension ({@code ATLCCatalogs.addMaterial}) — the lab proves that path.
 *
 * <p>Extension seam: {@link #withReader(ATLCWallShapeReader)} returns a NEW
 * registry with the reader appended; register more specific shapes BEFORE the
 * voxel fallback to claim precedence (order == precedence, first wins).
 */
public final class ATLCWallReaderRegistry {

    private final List<ATLCWallShapeReader> readers;
    private final ATLCBlockMaterialIndex index;

    private ATLCWallReaderRegistry(final List<ATLCWallShapeReader> readers, final ATLCBlockMaterialIndex index) {
        this.readers = List.copyOf(readers);
        this.index = index;
    }

    /**
     * The default Stage 1 registry: composite BE reader first, voxel-scan fallback
     * second, index built from the given catalogs.
     */
    public static ATLCWallReaderRegistry withDefaults(final ATLCCatalogs catalogs) {
        final ATLCBlockMaterialIndex index = ATLCBlockMaterialIndex.fromCatalog(catalogs);
        return new ATLCWallReaderRegistry(
                List.of(
                        new CompositeWallShapeReader(catalogs),
                        new VoxelScanWallShapeReader(catalogs, index)),
                index);
    }

    /** Additive extension: a NEW registry with {@code reader} appended (existing readers untouched). */
    public ATLCWallReaderRegistry withReader(final ATLCWallShapeReader reader) {
        final List<ATLCWallShapeReader> combined = new ArrayList<>(readers);
        combined.add(reader);
        return new ATLCWallReaderRegistry(combined, index);
    }

    /** Read the wall at {@code anchor}: first supporting reader wins, empty if none claim it. */
    public Optional<ATLCWallRead> read(final ServerLevel level, final BlockPos anchor, final Direction inward) {
        for (final ATLCWallShapeReader reader : readers) {
            if (reader.supports(level, anchor)) {
                return reader.read(level, anchor, inward);
            }
        }
        return Optional.empty();
    }

    /** Registered reader ids in dispatch order (reports, logs, lab checks). */
    public List<String> readerIds() {
        final List<String> ids = new ArrayList<>(readers.size());
        for (final ATLCWallShapeReader reader : readers) {
            ids.add(reader.id());
        }
        return List.copyOf(ids);
    }

    /** The shared block -> material index (voxel reader's recognition source). */
    public ATLCBlockMaterialIndex index() {
        return index;
    }
}

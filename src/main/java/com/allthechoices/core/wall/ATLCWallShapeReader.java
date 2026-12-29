package com.allthechoices.core.wall;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/**
 * One strategy for reading a wall out of the world (Phase 3D Stage 1): "given an
 * anchor block, can I recognise a wall here, and if so what is its layer stack?"
 *
 * <p>THIS IS THE EXPANDABILITY SEAM (user's explicit Stage 1 requirement). New wall
 * shapes — a future framed wall, a poured-concrete wall (the committed follow-on),
 * a decorator multi-block assembly — are new implementations registered into
 * {@link ATLCWallReaderRegistry}, never edits to existing readers. The registry
 * dispatches in order, first {@code supports} wins, so a more specific reader is
 * simply registered before a general one.
 *
 * <p>{@code inward} is the horizontal direction THROUGH the wall's thickness, from
 * the anchor toward the interior — the direction a voxel scan walks. Readers whose
 * data already carries the full stack per cell (the composite wall's BE) ignore it;
 * readers that scan geometry (voxel fallback) need it. Auto-detecting the direction
 * from the anchor is a deliberate future extension, not built now.
 *
 * <p>Implementations must be total: {@code supports} is a cheap predicate (no
 * exceptions), {@code read} returns an empty Optional rather than throwing when the
 * wall cannot be read (a readable failure line beats a server crash — Phase 1
 * kill criterion 3 house rule).
 */
public interface ATLCWallShapeReader {

    /** Stable id for dispatch order, reports and logs (e.g. "composite", "voxel_scan"). */
    String id();

    /** Cheap, exception-free: is there a wall of THIS shape at the anchor? */
    boolean supports(final ServerLevel level, final BlockPos anchor);

    /**
     * Read the wall at {@code anchor} walking {@code inward} through its thickness.
     * Empty Optional = not readable by this strategy (caller falls through to the
     * next reader). The returned {@link ATLCWallRead} layers are canonical
     * OUTSIDE -> INSIDE regardless of which physical end the anchor sat at.
     */
    Optional<ATLCWallRead> read(final ServerLevel level, final BlockPos anchor, final Direction inward);
}

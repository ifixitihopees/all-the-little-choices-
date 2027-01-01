package com.allthechoices.core.building;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Phase 3D Stage 4: keeps a composite wall's blockstate in sync with the layer stack held
 * in its {@link ATLCCompositeWallBE}.
 *
 * <p>Nothing auto-derives blockstate from BE contents — {@code EXTERIOR_MATERIAL} and
 * {@code FACING} have to be set explicitly after stamping, or the block renders the blank
 * default variant no matter what layers it carries. That drift is what made the showcase
 * yard read as "solid blocks": the data was right, the render state was not being driven
 * from it. Every stamp site now goes through here so the two cannot come apart.
 *
 * <p>The state passed in is the one the caller <em>just</em> set rather than a fresh
 * {@code level.getBlockState(pos)} read — reading back after {@code setBlock} can return
 * stale state within the same tick (see docs/COMMON_GOTCHAS.md).
 */
public final class ATLCCompositeWallVisuals {

    /** {@code setBlock} flags: update neighbours and notify clients. */
    private static final int UPDATE_NEIGHBORS_AND_CLIENTS = 3;

    private ATLCCompositeWallVisuals() {
    }

    /**
     * Pure derivation: take the state that was just placed, apply the exterior material
     * implied by the outermost layer, and pin the wall plane. Returns {@code state}
     * untouched (apart from facing) when the stack is empty, so an unstamped block keeps
     * rendering as the blank variant instead of inventing a material.
     */
    public static BlockState withVisuals(final BlockState state,
                                         final ATLCCompositeWallBE be,
                                         final Direction facing) {
        BlockState result = state;
        if (!be.getLayers().isEmpty()) {
            result = result.setValue(ATLCCompositeWall.EXTERIOR_MATERIAL, be.getExteriorMaterial());
        }
        return result.setValue(ATLCCompositeWall.FACING, facing);
    }

    /**
     * Stamp-and-render convenience: write the derived state back to the world.
     *
     * @param placedState the {@link BlockState} the caller set at {@code pos} immediately
     *                    before this call (must be that state, not a re-read)
     */
    public static void apply(final Level level,
                             final BlockPos pos,
                             final BlockState placedState,
                             final ATLCCompositeWallBE be,
                             final Direction facing) {
        level.setBlock(pos, withVisuals(placedState, be, facing), UPDATE_NEIGHBORS_AND_CLIENTS);
    }

    /**
     * Re-derive the render state of a wall cell that is already in the world, keeping the
     * facing it already has. Used after a layer stack changes (stamping, degradation) so the
     * blockstate can never keep showing a material the BE no longer carries.
     */
    public static void refresh(final ServerLevel level, final BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof ATLCCompositeWallBE be)) {
            return;
        }
        final BlockState current = level.getBlockState(pos);
        if (!current.is(ATLCCompositeBlocks.COMPOSITE_WALL.get())) {
            return;
        }
        final Direction facing = current.getValue(ATLCCompositeWall.FACING);
        level.setBlock(pos, withVisuals(current, be, facing), UPDATE_NEIGHBORS_AND_CLIENTS);
    }
}
package com.allthechoices.core.building;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The composite wall block (Phase 3D Stage 0b, DEC-053 D1 a'): ONE physical block per
 * wall cell whose layer stack — material / thickness / integrity / batch quality per
 * layer — lives in the {@link ATLCCompositeWallBE} BlockEntity, NOT in blockstate
 * properties. It renders a single clean face while the BE carries each stratum
 * separately, so per-layer degradation (the user's D1 hard requirement) is native to
 * the data rather than smeared across a multi-block stack.
 *
 * <p>1.21.1 BE wiring (verified against the compiled jar, 2026-12-28): a block declares
 * its BlockEntity by implementing {@link EntityBlock} and overriding
 * {@link #newBlockEntity}. {@code LevelChunk.setBlockState} auto-mints the BE on
 * placement for {@code hasBlockEntity()} blocks (bytecode: checkcast EntityBlock ->
 * {@code EntityBlock.newBlockEntity} -> {@code addAndRegisterBlockEntity} ->
 * {@code updateBlockEntityTicker}), and {@code Level.setBlockEntity} gates on the same
 * predicate + {@code BlockEntityType.isValid(state)}. Vanilla BE blocks do exactly this
 * via {@code BaseEntityBlock}; we implement the interface directly to stay minimal — no
 * blockstate properties, no {@code MapCodec} (which {@code BaseEntityBlock} demands).
 *
 * <p>Vanilla-only content: registered unconditionally from {@code ATLCCore}
 * (no MineColonies guard needed — DEC-013 safe). The MineColonies-gated hut blocks live
 * in {@link ATLCBlocks}.
 */
public class ATLCCompositeWall extends Block implements EntityBlock {

    public ATLCCompositeWall() {
        super(Properties.of()
                .strength(2.0f, 6.0f)
                .sound(SoundType.STONE)
                .noLootTable());
    }

    @Override
    public BlockEntity newBlockEntity(final BlockPos pos, final BlockState state) {
        return new ATLCCompositeWallBE(pos, state);
    }
}
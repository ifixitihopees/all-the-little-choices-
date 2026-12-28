package com.allthechoices.core.building;

import com.allthechoices.core.ATLCCore;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * BlockEntityType registrations for ATLC custom huts.
 *
 * <p>Why not reuse MinecoloniesTileEntities.BUILDING ("colonybuilding")? Its
 * valid-block set is hardcoded to the vanilla huts (ModBlocks.getHuts()), and
 * LevelChunk gates BlockEntity ticking + state-change attachment on
 * BlockEntityType.isValid(state) — a TE whose type does not list our block
 * would never tick and would be rejected when its state changes. Also, the
 * 2-arg TileEntityColonyBuilding constructor hardcodes that vanilla type, so
 * even a custom-registered type would mint TEs claiming to be "colonybuilding".
 *
 * <p>Fix (verified against 1.1.1457 / structurize 1.0.837 bytecode, 2026-12-26):
 * register one BlockEntityType per custom hut, built with a factory lambda that
 * uses the 3-arg constructor (explicit type). Structurize's
 * PlacementHandlers.handleTileEntityPlacement creates TEs via
 * BlockEntity.loadStatic — i.e. the blueprint TE NBT "id" decides the type —
 * so the generator writes this type's id into the blueprint TE as well.
 *
 * <p>ONLY class-load from ATLCMineColoniesIntegration (MineColonies-present guard).
 */
public final class ATLCBlockEntities {

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ATLCCore.MODID);

    /** "The Growing Croft" hut TE type — valid block: ATLCBlocks.GROWTH_HOUSE. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TileEntityColonyBuilding>> GROWTH_HOUSE_TYPE =
            BLOCK_ENTITIES.register("atlc_growth_house", () -> BlockEntityType.Builder
                    // Qualified self-reference: the factory lambda runs at world load, long
                    // after registration (unqualified would be an illegal self-reference).
                    .of((pos, state) -> new TileEntityColonyBuilding(ATLCBlockEntities.GROWTH_HOUSE_TYPE.get(),
                                    pos, state),
                            ATLCBlocks.GROWTH_HOUSE.get())
                    .build(null));

    /**
     * "The Architect's Table" hut TE type (Phase 3B Stage 2, docs/07_PHASE_SPECS/
     * phase3b_architects_table.md) — valid block: ATLCBlocks.ARCHITECTS_TABLE. The
     * blueprint generator writes this type's id into the table's TE NBT so the
     * placer mints the right BlockEntity (see class javadoc).
     */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TileEntityColonyBuilding>> ARCHITECTS_TABLE_TYPE =
            BLOCK_ENTITIES.register("atlc_architects_table", () -> BlockEntityType.Builder
                    .of((pos, state) -> new TileEntityColonyBuilding(ATLCBlockEntities.ARCHITECTS_TABLE_TYPE.get(),
                                    pos, state),
                            ATLCBlocks.ARCHITECTS_TABLE.get())
                    .build(null));

    private ATLCBlockEntities() {
    }
}

package com.allthechoices.core.building;

import com.allthechoices.core.ATLCCore;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Vanilla-only registrations for the Phase 3D Stage 0b composite wall (DEC-053 D1 a'):
 * the {@code composite_wall} block + item and its layer-stack BlockEntity type. Kept
 * SEPARATE from {@link ATLCBlocks} on purpose — that class's hut blocks extend
 * MineColonies' {@code AbstractBlockHut} and are only registered inside the
 * hasMineColonies() guard (DEC-013: the mod must boot without MineColonies). This
 * register is loaded unconditionally from {@code ATLCCore}. Mirrors {@link ATLCWearBlocks},
 * plus the {@code BlockEntityType} for the BE.
 */
public final class ATLCCompositeBlocks {

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(Registries.BLOCK, ATLCCore.MODID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, ATLCCore.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ATLCCore.MODID);

    public static final DeferredHolder<Block, ATLCCompositeWall> COMPOSITE_WALL =
            BLOCKS.register("composite_wall", ATLCCompositeWall::new);

    public static final DeferredHolder<Item, BlockItem> COMPOSITE_WALL_ITEM =
            ITEMS.register("composite_wall",
                    () -> new BlockItem(COMPOSITE_WALL.get(), new Item.Properties()));

    /**
     * Layer-stack BE type — valid block: {@link #COMPOSITE_WALL}. The factory lambda
     * uses a qualified cross-class reference to {@code COMPOSITE_WALL_TYPE} (resolved at
     * world load; an unqualified self-reference inside this lambda would be illegal).
     */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ATLCCompositeWallBE>> COMPOSITE_WALL_TYPE =
            BLOCK_ENTITIES.register("composite_wall", () -> BlockEntityType.Builder
                    .of((pos, state) -> new ATLCCompositeWallBE(pos, state),
                            COMPOSITE_WALL.get())
                    .build(null));

    /** Register on the mod event bus (call from the mod constructor — vanilla-safe). */
    public static void register(final IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
    }

    private ATLCCompositeBlocks() {
    }
}
package com.allthechoices.core.building;

import com.allthechoices.core.ATLCCore;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Vanilla-only registrations for Phase 3A wear content (DEC-041): the tiered
 * {@code wear_wall} block + item. Kept SEPARATE from {@link ATLCBlocks} on purpose —
 * that class's hut blocks extend MineColonies' {@code AbstractBlockHut} and are only
 * registered inside the hasMineColonies() guard (DEC-013: the mod must boot without
 * MineColonies). This register is loaded unconditionally from {@code ATLCCore}.
 */
public final class ATLCWearBlocks {

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(Registries.BLOCK, ATLCCore.MODID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, ATLCCore.MODID);

    public static final DeferredHolder<Block, ATLCWearWall> WEAR_WALL =
            BLOCKS.register("wear_wall", ATLCWearWall::new);

    public static final DeferredHolder<Item, BlockItem> WEAR_WALL_ITEM =
            ITEMS.register("wear_wall",
                    () -> new BlockItem(WEAR_WALL.get(), new Item.Properties()));

    /** Register on the mod event bus (call from the mod constructor — vanilla-safe). */
    public static void register(final IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
    }

    private ATLCWearBlocks() {
    }
}
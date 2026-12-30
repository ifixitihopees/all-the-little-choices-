package com.allthechoices.core.item;

import com.allthechoices.core.ATLCCore;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Non-block item registrations (DEC-055 increment 2: wall segment items).
 * Kept separate from block classes — these are pure data-carrier items, not placeable blocks.
 */
public final class ATLCItems {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, ATLCCore.MODID);

    /**
     * DEC-055: a craftable wall segment item carrying the full layer stack as data.
     * Produced at the Architect's Table; consumed at placement to stamp the composite block.
     */
    public static final DeferredHolder<Item, ATLCWallSegmentItem> WALL_SEGMENT =
            ITEMS.register("wall_segment", () -> new ATLCWallSegmentItem(new Item.Properties()));

    /** Register on the mod event bus (call from the mod constructor). */
    public static void register(final IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }

    private ATLCItems() {
    }
}
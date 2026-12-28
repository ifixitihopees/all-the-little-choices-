package com.allthechoices.core.building;

import com.allthechoices.core.ATLCCore;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Block + item registrations for ATLC custom MineColonies huts. */
public final class ATLCBlocks {

    // 1.21.1 key names are singular: Registries.BLOCK / Registries.ITEM
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(Registries.BLOCK, ATLCCore.MODID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, ATLCCore.MODID);

    public static final DeferredHolder<Block, ATLCPrototypeHut> PROTOTYPE_HUT =
            BLOCKS.register("atlc_prototype_hut", ATLCPrototypeHut::new);

    public static final DeferredHolder<Item, BlockItem> PROTOTYPE_HUT_ITEM =
            ITEMS.register("atlc_prototype_hut",
                    () -> new BlockItem(PROTOTYPE_HUT.get(), new Item.Properties()));

    /** "The Growing Croft" — single anchor block across all five growth tiers (DEC-033). */
    public static final DeferredHolder<Block, ATLCGrowthHouseHut> GROWTH_HOUSE =
            BLOCKS.register("atlc_growth_house_hut", ATLCGrowthHouseHut::new);

    public static final DeferredHolder<Item, BlockItem> GROWTH_HOUSE_ITEM =
            ITEMS.register("atlc_growth_house_hut",
                    () -> new BlockItem(GROWTH_HOUSE.get(), new Item.Properties()));

    /** "The Architect's Table" (Phase 3B, DEC-045) — shaped-block production hut anchor. */
    public static final DeferredHolder<Block, ATLCArchitectsTableHut> ARCHITECTS_TABLE =
            BLOCKS.register("atlc_architects_table", ATLCArchitectsTableHut::new);

    public static final DeferredHolder<Item, BlockItem> ARCHITECTS_TABLE_ITEM =
            ITEMS.register("atlc_architects_table",
                    () -> new BlockItem(ARCHITECTS_TABLE.get(), new Item.Properties()));

    private ATLCBlocks() {
    }
}

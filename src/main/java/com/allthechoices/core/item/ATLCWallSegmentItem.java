package com.allthechoices.core.item;

import java.util.List;

import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCRoomInstance;
import com.allthechoices.core.quality.ATLCWallSegment;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * DEC-055 increment 2: a craftable wall segment item that carries the full layer stack
 * (structure → insulation → cladding) as data. Produced at the Architect's Table from
 * role-components; consumed at placement to stamp the composite block's BE with what went in.
 *
 * <p>The item is pure data carrier — it doesn't render as a special block, just carries
 * the {@link ATLCWallSegment} in NBT so the player can see what they're placing before
 * they place it. Per-layer batch quality rides on the segment (DEC-043 machinery).
 */
public class ATLCWallSegmentItem extends Item {

    public ATLCWallSegmentItem(Properties properties) {
        super(properties);
    }

    /** Create a segment item carrying the given layer stack. */
    public static ItemStack createSegment(List<ATLCRoomInstance.WallLayer> layers, double batchQuality) {
        ItemStack stack = new ItemStack(ATLCItems.WALL_SEGMENT.get());
        
        // For now, just create a basic segment item — we'll add proper data component storage later
        // The layer data will be stamped when the item is placed via the composite block BE
        
        return stack;
    }

    /** Read the segment from an item stack (null if not a valid segment). */
    public static ATLCWallSegment readSegment(ItemStack stack, ATLCCatalogs catalogs) {
        // Placeholder for now — will be implemented when we add proper data component storage
        return null;
    }


}
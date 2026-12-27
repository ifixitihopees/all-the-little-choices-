package com.allthechoices.core.building;

import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;

import com.allthechoices.core.ATLCCore;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

/**
 * "The Growing Croft" — anchor block for the data-driven growth-family blueprint
 * (bible DEC-033 / docs 00 §NEXT-P0). One block id across all five tiers; the tier
 * geometry comes entirely from the blueprint (structures/atlc_growth_house1..5.blueprint).
 *
 * <p>Blockstate: plain block (no facing property) — the blueprint palette entry for
 * the anchor carries no properties either, so world state and blueprint state always
 * match and the placer's equality check is stable across tiers.
 */
public class ATLCGrowthHouseHut extends AbstractBlockHut<ATLCGrowthHouseHut> {

    public ATLCGrowthHouseHut() {
        super();
    }

    @Override
    public String getHutName() {
        return "atlc_growth_house_hut";
    }

    /** AbstractColonyBlock hardcodes the "minecolonies" namespace — override (same as prototype). */
    @Override
    public ResourceLocation getRegistryName() {
        return ResourceLocation.fromNamespaceAndPath(ATLCCore.MODID, "atlc_growth_house_hut");
    }

    @Override
    public BuildingEntry getBuildingEntry() {
        // Lazy DeferredHolder .get() — safe circular reference (verified: called only at runtime).
        return ATLCBuildings.GROWTH_HOUSE.get();
    }

    /**
     * Build the TE with OUR BlockEntityType (3-arg constructor). The inherited
     * AbstractColonyBlock.newBlockEntity goes through MinecoloniesTileEntities.BUILDING
     * whose valid-block set is vanilla huts only — see ATLCBlockEntities for the full
     * reasoning. The blueprint TE NBT id (atlc_core:atlc_growth_house) matches this
     * type, so placer-created TEs (BlockEntity.loadStatic) and world-placed TEs agree.
     */
    @Override
    public BlockEntity newBlockEntity(@NotNull final BlockPos pos, @NotNull final BlockState state) {
        final TileEntityColonyBuilding te =
                new TileEntityColonyBuilding(ATLCBlockEntities.GROWTH_HOUSE_TYPE.get(), pos, state);
        te.registryName = getBuildingEntry().getRegistryName();
        return te;
    }
}

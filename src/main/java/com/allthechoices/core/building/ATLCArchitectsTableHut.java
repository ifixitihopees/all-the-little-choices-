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
 * The Architect's Table hut block (docs/07_PHASE_SPECS/phase3b_architects_table.md
 * §Stage 1, DEC-045) — same proven {@code AbstractBlockHut} pattern as
 * {@link ATLCPrototypeHut} / {@link ATLCGrowthHouseHut} (DEC-033/DEC-045:
 * api-compliant, no mixins). Stage 1 proves registration; the in-world table
 * (blueprint + blockstate assets + visible-labor behavior) is Stage 2.
 */
public class ATLCArchitectsTableHut extends AbstractBlockHut<ATLCArchitectsTableHut> {

    public ATLCArchitectsTableHut() {
        super();
    }

    @Override
    public String getHutName() {
        return "atlc_architects_table";
    }

    /**
     * AbstractColonyBlock.getRegistryName() hardcodes the "minecolonies" namespace
     * (verified in bytecode, 2026-12-26) — override so any MC-internal consumer sees
     * the real, correct id (same fix as ATLCPrototypeHut).
     */
    @Override
    public ResourceLocation getRegistryName() {
        return ResourceLocation.fromNamespaceAndPath(ATLCCore.MODID, "atlc_architects_table");
    }

    @Override
    public BuildingEntry getBuildingEntry() {
        // Lazy DeferredHolder .get() — safe circular reference (same as ATLCPrototypeHut).
        return ATLCBuildings.ARCHITECTS_TABLE.get();
    }

    /**
     * Build the TE with OUR BlockEntityType (3-arg constructor). The inherited
     * AbstractColonyBlock.newBlockEntity goes through MinecoloniesTileEntities.BUILDING
     * whose valid-block set is vanilla huts only — see ATLCBlockEntities for the full
     * reasoning. The blueprint TE NBT id (atlc_core:atlc_architects_table) matches this
     * type, so placer-created TEs (BlockEntity.loadStatic) and world-placed TEs agree.
     */
    @Override
    public BlockEntity newBlockEntity(@NotNull final BlockPos pos, @NotNull final BlockState state) {
        final TileEntityColonyBuilding te =
                new TileEntityColonyBuilding(ATLCBlockEntities.ARCHITECTS_TABLE_TYPE.get(), pos, state);
        te.registryName = getBuildingEntry().getRegistryName();
        return te;
    }
}
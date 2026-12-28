package com.allthechoices.core.building;

import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;

import com.allthechoices.core.ATLCCore;

import net.minecraft.resources.ResourceLocation;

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
}
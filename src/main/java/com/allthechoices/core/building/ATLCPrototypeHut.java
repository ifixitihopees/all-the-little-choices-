package com.allthechoices.core.building;

import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;

import com.allthechoices.core.ATLCCore;

import net.minecraft.resources.ResourceLocation;

/**
 * Prototype custom hut — first real content piece on the proven MineColonies chain
 * (bible doc 13 §BuildingEntry recon). P0 milestone scope: registration + headless
 * runServer verification that the BuildingEntry lands in the live BUILDINGS registry.
 * Client assets (blockstate/model JSON) are a follow-up task; the headless server
 * never loads them.
 */
public class ATLCPrototypeHut extends AbstractBlockHut<ATLCPrototypeHut> {

    public ATLCPrototypeHut() {
        super();
    }

    @Override
    public String getHutName() {
        return "atlc_prototype_hut";
    }

    /**
     * AbstractColonyBlock.getRegistryName() hardcodes the "minecolonies" namespace
     * (verified in bytecode, 2026-12-26) — it is a helper for MC's own manual
     * registerBlock path, which we do NOT use (we register via DeferredRegister under
     * atlc_core). Override so any MC-internal consumer of getRegistryName() sees the
     * real, correct id.
     */
    @Override
    public ResourceLocation getRegistryName() {
        return ResourceLocation.fromNamespaceAndPath(ATLCCore.MODID, "atlc_prototype_hut");
    }

    @Override
    public BuildingEntry getBuildingEntry() {
        // Lazy DeferredHolder .get() — safe circular reference (verified: called only
        // at runtime, never during registration).
        return ATLCBuildings.PROTOTYPE_HUT.get();
    }
}

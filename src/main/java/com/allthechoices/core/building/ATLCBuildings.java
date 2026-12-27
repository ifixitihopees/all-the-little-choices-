package com.allthechoices.core.building;

import com.allthechoices.core.ATLCCore;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.apiimp.CommonMinecoloniesAPIImpl;
import com.minecolonies.core.colony.buildings.DefaultBuildingInstance;
import com.minecolonies.core.colony.buildings.views.EmptyView;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Custom BuildingEntry registrations on MineColonies' public BUILDINGS registry key
 * (CommonMinecoloniesAPIImpl.BUILDINGS) under our own namespace — the vanilla pattern
 * from ModBuildingsInitializer, bible doc 13 §BuildingEntry recon.
 * ONLY class-load this from ATLCMineColoniesIntegration (MineColonies-present guard).
 */
public final class ATLCBuildings {

    /** Schematic written by the blueprint lab into the atlc_gen game-dir pack. */
    public static final String PROTOTYPE_SCHEMATIC = "testhut";
    public static final int PROTOTYPE_MAX_LEVEL = 1;

    /**
     * "The Growing Croft" (DEC-033): one BuildingEntry, five tiers. The schematic
     * base name (no level digit) is what the engine appends tier numbers to when
     * deriving blueprint paths; the jar-bundled pack blueprints/atlc_core/
     * atlc_growth_house/ carries structures/atlc_growth_house1..5.blueprint.
     */
    public static final String GROWTH_SCHEMATIC = "atlc_growth_house";
    public static final int GROWTH_MAX_LEVEL = 5;

    public static final DeferredRegister<BuildingEntry> BUILDINGS =
            DeferredRegister.create(CommonMinecoloniesAPIImpl.BUILDINGS, ATLCCore.MODID);

    public static final DeferredHolder<BuildingEntry, BuildingEntry> PROTOTYPE_HUT =
            BUILDINGS.register("atlc_prototype_hut", () -> new BuildingEntry.Builder()
                    .setRegistryName(ResourceLocation.fromNamespaceAndPath(ATLCCore.MODID, "atlc_prototype_hut"))
                    .setBuildingBlock(ATLCBlocks.PROTOTYPE_HUT.get())
                    .setBuildingProducer((IColony colony, BlockPos pos) ->
                            new DefaultBuildingInstance(colony, pos, PROTOTYPE_SCHEMATIC, PROTOTYPE_MAX_LEVEL))
                    .setBuildingViewProducer(() -> (IColonyView view, BlockPos pos) ->
                            new EmptyView(view, pos))
                    .createBuildingEntry());

    public static final DeferredHolder<BuildingEntry, BuildingEntry> GROWTH_HOUSE =
            BUILDINGS.register("atlc_growth_house_hut", () -> new BuildingEntry.Builder()
                    .setRegistryName(ResourceLocation.fromNamespaceAndPath(ATLCCore.MODID, "atlc_growth_house_hut"))
                    .setBuildingBlock(ATLCBlocks.GROWTH_HOUSE.get())
                    .setBuildingProducer((IColony colony, BlockPos pos) ->
                            new DefaultBuildingInstance(colony, pos, GROWTH_SCHEMATIC, GROWTH_MAX_LEVEL))
                    .setBuildingViewProducer(() -> (IColonyView view, BlockPos pos) ->
                            new EmptyView(view, pos))
                    .createBuildingEntry());

    private ATLCBuildings() {
    }
}

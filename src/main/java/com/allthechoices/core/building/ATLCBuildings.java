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

    /**
     * "The Architect's Table" (Phase 3B, DEC-045): shaped-block production building.
     * The crafter rides on the entry as a minimal api module producer (D2 Option B);
     * the schematic blueprint itself is a Stage 2 asset (Stage 1 proves registration).
     */
    public static final String ARCHITECTS_TABLE_SCHEMATIC = "atlc_architects_table";
    public static final int ARCHITECTS_TABLE_MAX_LEVEL = 1;
    public static final String ARCHITECTS_TABLE_CRAFTER_MODULE_KEY = "atlc_architects_table_crafter";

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

    public static final DeferredHolder<BuildingEntry, BuildingEntry> ARCHITECTS_TABLE =
            BUILDINGS.register("atlc_architects_table", () -> new BuildingEntry.Builder()
                    .setRegistryName(ResourceLocation.fromNamespaceAndPath(ATLCCore.MODID, "atlc_architects_table"))
                    .setBuildingBlock(ATLCBlocks.ARCHITECTS_TABLE.get())
                    .setBuildingProducer((IColony colony, BlockPos pos) ->
                            new DefaultBuildingInstance(colony, pos, ARCHITECTS_TABLE_SCHEMATIC, ARCHITECTS_TABLE_MAX_LEVEL))
                    .setBuildingViewProducer(() -> (IColonyView view, BlockPos pos) ->
                            new EmptyView(view, pos))
                    // Server-only module producer (null view — bytecode-verified hasView() null-check).
                    .addBuildingModuleProducer(new BuildingEntry.ModuleProducer<ATLCArchitectsTableModule,
                            com.minecolonies.api.colony.buildings.modules.IBuildingModuleView>(
                            ARCHITECTS_TABLE_CRAFTER_MODULE_KEY, ATLCArchitectsTableModule::new, null))
                    .createBuildingEntry());

    private ATLCBuildings() {
    }
}

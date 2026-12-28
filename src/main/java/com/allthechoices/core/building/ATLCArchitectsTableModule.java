package com.allthechoices.core.building;

import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.modules.IBuildingModule;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;

/**
 * Phase 3B Stage 1 (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 1,
 * DEC-045 D2 Option B): the Architects Table's crafter module — a MINIMAL
 * {@link IBuildingModule} (public api), NOT the native crafting-module family
 * (whose base {@code AbstractCraftingBuildingModule} is core, and whose api
 * interface carries ~35 abstract methods we don't need — DEC-013).
 *
 * <p>Stage 1 scope: prove the module-producer wiring on a custom BuildingEntry
 * (registration + instantiation headlessly). It holds the building reference and
 * dirty flag only. Stage 2 grows it into the citizen-assignment + work-state
 * carrier (IAssignsJob, the table's in-progress batch, visible-labor state).
 *
 * <p>Server-only: registered with a null view producer ({@code hasView() == false}
 * — bytecode-verified), because a dedicated server never builds module views.
 *
 * <p>Only class-loaded inside the MineColonies class-presence guard (DEC-013).
 */
public class ATLCArchitectsTableModule implements IBuildingModule {

    private IBuilding building;
    @SuppressWarnings("rawtypes")
    private BuildingEntry.ModuleProducer producer;
    private boolean dirty;

    public ATLCArchitectsTableModule() {
    }

    // ---- IBuildingModule ----

    @Override
    public IBuilding getBuilding() {
        return building;
    }

    @Override
    public IBuildingModule setBuilding(final IBuilding building) {
        this.building = building;
        markDirty();
        return this;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public IBuildingModule setProducer(final BuildingEntry.ModuleProducer producer) {
        this.producer = producer;
        return this;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public BuildingEntry.ModuleProducer getProducer() {
        return producer;
    }

    // ---- IHasDirty ----

    @Override
    public void markDirty() {
        dirty = true;
    }

    @Override
    public boolean checkDirty() {
        return dirty;
    }

    @Override
    public void clearDirty() {
        dirty = false;
    }
}
package com.allthechoices.core.building;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.HiringMode;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.modules.IAssignsJob;
import com.minecolonies.api.colony.buildings.modules.IBuildingModule;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.crafting.IGenericRecipe;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/**
 * Phase 3B Stage 2 (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 2,
 * DEC-045 D2 Option B): the Architects Table's crafter module — now the table's
 * <b>work-state carrier</b> and citizen-assignment owner.
 *
 * <p>Stage 1 carried the building reference + dirty flag only. Stage 2 grows it
 * into the visible-labor state: the material stacks on the table, the recipe
 * being shaped, the tick-counted progression (kill criterion 4), a legible
 * {@link #describe()} (kill criterion 5), and the {@link IAssignsJob} citizen
 * wiring so the engine can hire/assign natively later.
 *
 * <p>Server-only: registered with a null view producer ({@code hasView() == false}
 * — bytecode-verified), because a dedicated server never builds module views.
 * Only class-loaded inside the MineColonies class-presence guard (DEC-013).
 */
public class ATLCArchitectsTableModule implements IAssignsJob {

    private IBuilding building;
    @SuppressWarnings("rawtypes")
    private BuildingEntry.ModuleProducer producer;
    private boolean dirty;

    // ---- visible-labor work state (Stage 2) ----

    /** The server level for recipe lookups / work cycles (set by the lab; production wires it later). */
    private ServerLevel level;
    /** Material stacks currently on the table ("the worker shows up with materials"). */
    private final List<ItemStack> inputs = new ArrayList<>();
    /** The recipe being shaped this batch (null when idle / no material). */
    private IGenericRecipe currentRecipe;
    /** Ticks shaped so far this batch — the assertable progression (kill 4). */
    private int workProgress;
    /** Ticks a full batch takes. */
    private int workRequired = 100;
    /** Completed batches (legibility + tests). */
    private int batchesDone;
    /** Legible description of the last produced output (kill 5). */
    private String lastOutputDesc = "";

    // ---- assigned citizens (IAssignsCitizen) ----

    private final List<ICitizenData> assignedCitizens = new ArrayList<>();
    private HiringMode hiringMode = HiringMode.DEFAULT;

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

    // ---- IAssignsJob / IAssignsCitizen ----

    @Override
    public boolean removeCitizen(final ICitizenData citizen) {
        return assignedCitizens.remove(citizen);
    }

    @Override
    public boolean assignCitizen(final ICitizenData citizen) {
        if (citizen == null || isFull() || hasAssignedCitizen(citizen)) {
            return false;
        }
        assignedCitizens.add(citizen);
        markDirty();
        return true;
    }

    @Override
    public List<ICitizenData> getAssignedCitizen() {
        return assignedCitizens;
    }

    @Override
    public boolean isFull() {
        return assignedCitizens.size() >= getModuleMax();
    }

    @Override
    public int getModuleMax() {
        return 1; // one crafter per table
    }

    @Override
    public boolean hasAssignedCitizen(final ICitizenData citizen) {
        return assignedCitizens.contains(citizen);
    }

    @Override
    public List<Optional<AbstractEntityCitizen>> getAssignedEntities() {
        final List<Optional<AbstractEntityCitizen>> out = new ArrayList<>();
        for (final ICitizenData citizen : assignedCitizens) {
            out.add(citizen.getEntity()
                    .filter(e -> e instanceof AbstractEntityCitizen)
                    .map(e -> (AbstractEntityCitizen) e));
        }
        return out;
    }

    @Override
    public boolean hasAssignedCitizen() {
        return !assignedCitizens.isEmpty();
    }

    @Override
    public void setHiringMode(final HiringMode mode) {
        this.hiringMode = mode;
    }

    @Override
    public HiringMode getHiringMode() {
        return hiringMode;
    }

    @Override
    public JobEntry getJobEntry() {
        return ATLCJobs.ARCHITECTS_TABLE.get();
    }

    // ---- visible-labor work state API ----

    public ServerLevel getLevel() {
        return level;
    }

    public void setLevel(final ServerLevel level) {
        this.level = level;
    }

    public List<ItemStack> getInputs() {
        return inputs;
    }

    public void setInputs(final List<ItemStack> newInputs) {
        inputs.clear();
        if (newInputs != null) {
            inputs.addAll(newInputs);
        }
    }

    public boolean hasInputs() {
        return !inputs.isEmpty();
    }

    public int getWorkRequired() {
        return workRequired;
    }

    public void setWorkRequired(final int ticks) {
        this.workRequired = Math.max(1, ticks);
    }

    public int getWorkProgress() {
        return workProgress;
    }

    public int getProgressPercent() {
        return workRequired <= 0 ? 100 : Math.min(100, (int) (100L * workProgress / workRequired));
    }

    public int getBatchesDone() {
        return batchesDone;
    }

    public IGenericRecipe getCurrentRecipe() {
        return currentRecipe;
    }

    /** Begin a batch: pick a recipe the inputs satisfy, reset the progression. */
    public void beginWork() {
        workProgress = 0;
        currentRecipe = level == null
                ? null
                : ATLCArchitectsTableWorkLogic.findRecipeFor(new ArrayList<>(inputs), level);
    }

    /** Advance the progression by one shaping tick (called by the AI while SHAPING). */
    public void advanceWork() {
        workProgress++;
    }

    public boolean isWorkComplete() {
        return workProgress >= workRequired;
    }

    /**
     * Finish a batch: consume the inputs (mutates {@link #inputs}) and produce the
     * recipe's outputs; returns them (empty when no recipe/level). Counts the batch.
     */
    public List<ItemStack> completeWork() {
        batchesDone++;
        final List<ItemStack> outputs = new ArrayList<>();
        if (currentRecipe != null && level != null) {
            outputs.addAll(ATLCArchitectsTableWorkLogic.runCycle(currentRecipe, inputs));
            if (!outputs.isEmpty()) {
                lastOutputDesc = describeStacks(outputs);
            }
        }
        currentRecipe = null;
        markDirty();
        return outputs;
    }

    /** Legible line: what the table is shaping + progress, or its idle state (kill 5). */
    public String describe() {
        if (currentRecipe != null) {
            return "Shaping " + currentRecipe.getPrimaryOutput().getItem()
                    + " — " + getProgressPercent() + "%";
        }
        if (!inputs.isEmpty()) {
            return "Ready to shape — " + inputs.size() + " material stack(s) on the table";
        }
        if (batchesDone > 0) {
            return "Idle — last batch: " + lastOutputDesc;
        }
        return "Idle — no materials on the table";
    }

    private static String describeStacks(final List<ItemStack> stacks) {
        final StringBuilder sb = new StringBuilder();
        for (final ItemStack s : stacks) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(s.getItem()).append('x').append(s.getCount());
        }
        return sb.toString();
    }
}
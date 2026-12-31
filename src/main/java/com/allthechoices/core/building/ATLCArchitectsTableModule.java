package com.allthechoices.core.building;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.allthechoices.core.colony.ATLCStatusSavedData;
import com.allthechoices.core.item.ATLCDataComponents;
import com.allthechoices.core.quality.ATLCBatchQuality;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCCitizenStats;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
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
 * <p>Stage 3 (DEC-043/DEC-051) adds batch quality: each completed batch is scored
 * (skill 40% from the assigned worker's woodwork level + honest neutral tools/
 * facility/era) and the resulting 0-100 quality rides on the produced stacks as a
 * data component (kill criterion 3), while the worker earns woodwork xp — labor
 * grows skill. Untracked labor (no worker) still carries an honest default batch.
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
    /**
     * Phase 3D Stage 4: when true, the batch shapes an ATLC wall segment instead of running a
     * DO cutter recipe. Needed because MineColonies' architects-cutter crafting type only exposes
     * DO recipes whose input block is an {@code IMateriallyTexturedBlock} — a plain-block cutter
     * recipe (white_wool insulation, planks cladding) is loaded by DO but invisible to the table,
     * so builders could never reach it. The role-stack fallback is the route that does reach them.
     */
    private boolean wallSegmentMode;
    /** Ticks shaped so far this batch — the assertable progression (kill 4). */
    private int workProgress;
    /** Ticks a full batch takes. */
    private int workRequired = 100;
    /** Completed batches (legibility + tests). */
    private int batchesDone;
    /** Legible description of the last produced output (kill 5). */
    private String lastOutputDesc = "";

    // ---- batch quality (Stage 3, DEC-043/DEC-051) ----

    /**
     * Honest neutral defaults for the tool / facility / era inputs until those production
     * systems exist (DEC-051). 50 = "average", so an un-wired input neither flatters nor
     * punishes the batch; skill (the worker's craft) is the only live input today.
     */
    private static final double NEUTRAL_TOOL_QUALITY = 50.0;
    private static final double NEUTRAL_FACILITY_QUALITY = 50.0;
    private static final double NEUTRAL_ERA_TECH = 50.0;
    /** Woodwork xp granted per completed batch — the labor-grows-skill loop (DEC-051). */
    private static final double SKILL_XP_PER_BATCH = 10.0;

    /** This batch's quality, computed when its recipe matched (beginWork); stamped on outputs at completeWork. */
    private ATLCBatchQuality currentBatch;
    /** Quality of the most recently completed batch (null until the first batch completes). */
    private Double lastBatchQuality;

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

    /**
     * Begin a batch: pick what the table is shaping, reset the progression, and compute this
     * batch's quality (skill from the assigned worker; neutral tools/facility/era).
     *
     * <p><b>Priority:</b> a complete wall role stack (load-bearing structure + at least one skin)
     * wins over a DO cutter recipe. Without that priority the stacks also satisfy DO's
     * {@code oak_planks -> fancy_door} recipe and the table would keep cutting doors while the
     * builder is trying to raise a wall. A partial stack (single material, no structure) still
     * falls through to the DO cutter recipe, so the Stage 3 door/shingle demo is unaffected.
     */
    public void beginWork() {
        workProgress = 0;
        wallSegmentMode = level != null
                && ATLCArchitectsTableWorkLogic.isWallSegmentCraftable(inputs, ATLCCatalogs.loadFromJar());
        currentRecipe = wallSegmentMode || level == null
                ? null
                : ATLCArchitectsTableWorkLogic.findRecipeFor(new ArrayList<>(inputs), level);
        currentBatch = (currentRecipe != null || wallSegmentMode) ? computeBatch() : null;
    }

    /** True when this batch is shaping an ATLC wall segment rather than a DO cutter recipe. */
    public boolean isWallSegmentMode() {
        return wallSegmentMode;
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
        final ATLCBatchQuality batch = currentBatch != null ? currentBatch : computeBatch();
        if (wallSegmentMode && level != null) {
            // Layered-wall route: consume the role stack and stamp one wall_segment item with the
            // outside->inside layer list (DEC-055). Batch quality rides every layer.
            final ItemStack segment = ATLCArchitectsTableWorkLogic.craftWallSegment(
                    inputs, ATLCCatalogs.loadFromJar(), batch.quality());
            if (segment != null) {
                outputs.add(segment);
            }
        } else if (currentRecipe != null && level != null) {
            outputs.addAll(ATLCArchitectsTableWorkLogic.runCycle(currentRecipe, inputs));
        }
        if (!outputs.isEmpty()) {
            // Stage 3 (kill 3): stamp the batch quality onto every produced stack so the
            // workmanship rides the material downstream (DEC-037 rule 1).
            final double quality = batch.quality();
            for (final ItemStack out : outputs) {
                out.set(ATLCDataComponents.batchQuality(), (float) quality);
            }
            lastBatchQuality = quality;
            lastOutputDesc = describeStacks(outputs) + " — "
                    + ATLCBatchQuality.tierName(quality) + " batch (quality "
                    + String.format("%.0f", quality) + "/100)";
            grantWoodworkXp();
        }
        currentRecipe = null;
        wallSegmentMode = false;
        currentBatch = null;
        markDirty();
        return outputs;
    }

    // ---- batch quality (Stage 3, DEC-043/DEC-051) ----

    /**
     * The colony of the first assigned worker: {@code worker.getColony()} (works for
     * data-only lab citizens — CitizenData.colony is final/non-null), falling back to the
     * building's colony. Null when no worker is assigned (untracked labor).
     */
    private IColony workerColony() {
        if (assignedCitizens.isEmpty()) {
            return null;
        }
        final IColony viaWorker = assignedCitizens.get(0).getColony();
        if (viaWorker != null) {
            return viaWorker;
        }
        return building != null ? building.getColony() : null;
    }

    /**
     * This batch's quality (DEC-043): skill 40% from the assigned worker's woodwork level
     * (read from the colony ledger via {@link ATLCStatusSavedData}), tools/facility/era at
     * honest neutral 50 until those production systems exist (DEC-051). No worker -> skill 0.
     */
    private ATLCBatchQuality computeBatch() {
        int skill = 0;
        if (level != null) {
            final IColony colony = workerColony();
            if (colony != null) {
                final ATLCCitizenStats stats = ATLCStatusSavedData.get(level).store()
                        .getCitizenStats(colony.getID(), assignedCitizens.get(0).getId());
                if (stats != null) {
                    skill = ATLCCitizenStats.skillLevel(stats.skillXp(ATLCCitizenStats.SKILL_WOODWORK));
                }
            }
        }
        return new ATLCBatchQuality(skill, NEUTRAL_TOOL_QUALITY, NEUTRAL_FACILITY_QUALITY, NEUTRAL_ERA_TECH);
    }

    /**
     * Labor grows skill (DEC-051): grant the assigned worker {@link #SKILL_XP_PER_BATCH}
     * woodwork xp in the colony ledger, auto-creating their stats on the first shift. Skipped
     * silently when there's no worker/colony/level (headless untracked labor) — the lab
     * covers the tracked path.
     */
    private void grantWoodworkXp() {
        if (level == null || assignedCitizens.isEmpty()) {
            return;
        }
        final IColony colony = workerColony();
        if (colony == null) {
            return;
        }
        final int citizenId = assignedCitizens.get(0).getId();
        final ATLCStatusSavedData saved = ATLCStatusSavedData.get(level);
        ATLCCitizenStats stats = saved.store().getCitizenStats(colony.getID(), citizenId);
        if (stats == null) {
            stats = new ATLCCitizenStats();
        }
        stats.addSkillXp(ATLCCitizenStats.SKILL_WOODWORK, SKILL_XP_PER_BATCH);
        saved.store().putCitizenStats(colony.getID(), citizenId, stats);
        saved.persist();
    }

    /** This batch's quality inputs (null when idle / no recipe matched). */
    public ATLCBatchQuality getCurrentBatch() {
        return currentBatch;
    }

    /** Quality of the last completed batch, or null if none yet. */
    public Double getLastBatchQuality() {
        return lastBatchQuality;
    }

    /** Legible description of the last produced output (kill 5), including its batch tier. */
    public String getLastOutputDesc() {
        return lastOutputDesc;
    }

    /** Legible line: what the table is shaping + progress, or its idle state (kill 5). */
    public String describe() {
        if (wallSegmentMode) {
            final String q = currentBatch != null
                    ? " — " + ATLCBatchQuality.tierName(currentBatch.quality()) + " batch (quality "
                            + String.format("%.0f", currentBatch.quality()) + "/100)"
                    : "";
            return "Layering a composite wall (" + inputs.size() + " material stack(s))" + q
                    + " — " + getProgressPercent() + "%";
        }
        if (currentRecipe != null) {
            if (currentBatch != null) {
                final double q = currentBatch.quality();
                return "Shaping " + currentRecipe.getPrimaryOutput().getItem()
                        + " — " + ATLCBatchQuality.tierName(q) + " batch (quality "
                        + String.format("%.0f", q) + "/100) — " + getProgressPercent() + "%";
            }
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
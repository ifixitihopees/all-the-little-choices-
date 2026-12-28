package com.allthechoices.core.building;

import java.util.HashSet;
import java.util.Set;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.modules.IAssignsJob;
import com.minecolonies.api.colony.jobs.IJob;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;

/**
 * Phase 3B Stage 1 (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 1,
 * DEC-045 D2 Option B): the api-clean crafter's job — a direct implementation of
 * the public {@link IJob} interface (NOT a subclass of MineColonies' core
 * {@code AbstractJob}, whose generics force a core AI base class — DEC-013).
 *
 * <p>Most methods are trivial state holders mirroring {@code AbstractJob}'s
 * semantics (bytecode-compared 2026-12-27): the citizen reference, the registry
 * entry, the work building/module, the action counter, the name tag, the food
 * check, and the async-request set. The two methods that carry the feature are
 * {@link #generateAI()} (our {@link ATLCArchitectsTableAI} — the visible-labor
 * brain, Stage 2) and {@link #assignTo(IAssignsJob)} (the building module that
 * owns this citizen's work).
 *
 * <p>Only class-loaded inside the MineColonies class-presence guard (DEC-013).
 */
public class ATLCArchitectsTableJob implements IJob<ATLCArchitectsTableAI> {

    private static final String TAG_ACTIONS_DONE = "ActionsDone";
    private static final String TAG_NAME_TAG = "NameTag";
    private static final String TAG_WORK_POS = "WorkBuildingPos";
    private static final String TAG_SEARCHED_FOOD = "SearchedForFoodToday";

    private final ICitizenData citizen;
    private JobEntry entry;
    private ATLCArchitectsTableAI workerAI;
    private int actionsDone;
    private String nameTag = "";
    private boolean searchedForFoodToday;
    private final Set<IToken<?>> asyncRequests = new HashSet<>();
    private BlockPos workBuildingPos = BlockPos.ZERO;
    private IBuilding workBuilding;
    private IAssignsJob workModule;

    public ATLCArchitectsTableJob(final ICitizenData citizen) {
        this.citizen = citizen;
    }

    // ---- identity & registry ----

    @Override
    public JobEntry getJobRegistryEntry() {
        return entry;
    }

    @Override
    public void setRegistryEntry(final JobEntry entry) {
        this.entry = entry;
    }

    @Override
    public ResourceLocation getModel() {
        // Mirrors AbstractJob's citizen model semantics; falls back to the job's
        // own id before registration resolves. (Client rendering is Stage 2.)
        return entry == null
                ? ResourceLocation.withDefaultNamespace("citizen")
                : entry.getKey();
    }

    @Override
    public IColony getColony() {
        return citizen.getColony();
    }

    @Override
    public ICitizenData getCitizen() {
        return citizen;
    }

    // ---- the AI (the feature) ----

    @Override
    public ATLCArchitectsTableAI generateAI() {
        return new ATLCArchitectsTableAI(this);
    }

    @Override
    public void createAI() {
        workerAI = generateAI();
    }

    @Override
    public ATLCArchitectsTableAI getWorkerAI() {
        return workerAI;
    }

    @Override
    public void resetAI() {
        if (workerAI != null) {
            workerAI.resetAI();
        }
    }

    @Override
    public void onRemoval() {
        if (workerAI != null) {
            workerAI.onRemoval();
        }
    }

    @Override
    public boolean isIdling() {
        return workerAI == null
                || com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.IDLE.equals(workerAI.getState());
    }

    // ---- work building / module ----

    @Override
    public BlockPos getBuildingPos() {
        return workBuildingPos;
    }

    @Override
    public IBuilding getWorkBuilding() {
        return workBuilding;
    }

    @Override
    public IAssignsJob getWorkModule() {
        return workModule;
    }

    @Override
    public boolean assignTo(final IAssignsJob module) {
        this.workModule = module;
        final IBuilding building = module.getBuilding();
        if (building != null) {
            this.workBuilding = building;
            this.workBuildingPos = building.getPosition();
        }
        return true;
    }

    // ---- counters & misc citizen mechanics (AbstractJob-equivalent semantics) ----

    @Override
    public int getActionsDone() {
        return actionsDone;
    }

    @Override
    public void incrementActionsDone() {
        actionsDone++;
    }

    @Override
    public void incrementActionsDone(final int amount) {
        actionsDone += amount;
    }

    @Override
    public void clearActionsDone() {
        actionsDone = 0;
    }

    @Override
    public boolean hasCheckedForFoodToday() {
        return searchedForFoodToday;
    }

    @Override
    public void setCheckedForFood() {
        searchedForFoodToday = true;
    }

    @Override
    public String getNameTagDescription() {
        return nameTag;
    }

    @Override
    public void setNameTag(final String tag) {
        this.nameTag = tag == null ? "" : tag;
    }

    @Override
    public void triggerDeathAchievement(final DamageSource source, final AbstractEntityCitizen citizenEntity) {
        // No achievement wiring in Stage 1 — the death path is engine-handled.
    }

    @Override
    public boolean onStackPickUp(final ItemStack stack) {
        return false; // no special pick-up behavior yet
    }

    @Override
    public boolean pickupSuccess(final ItemStack stack) {
        return true;
    }

    @Override
    public void onWakeUp() {
        searchedForFoodToday = false;
    }

    @Override
    public boolean canAIBeInterrupted() {
        return true;
    }

    @Override
    public boolean allowsAvoidance() {
        return true;
    }

    @Override
    public double getDiseaseModifier() {
        return 1.0;
    }

    @Override
    public boolean ignoresDamage(final DamageSource source) {
        return false;
    }

    @Override
    public Set<IToken<?>> getAsyncRequests() {
        return asyncRequests;
    }

    @Override
    public void markRequestSync(final IToken<?> token) {
        asyncRequests.remove(token);
    }

    @Override
    public void processOfflineTime(final long time) {
        // No offline catch-up in Stage 1.
    }

    @Override
    public void serializeToView(final RegistryFriendlyByteBuf buf) {
        buf.writeUtf(entry == null ? "" : entry.getKey().toString());
    }

    // ---- persistence (INBTSerializable) ----

    @Override
    public CompoundTag serializeNBT(final HolderLookup.Provider provider) {
        final CompoundTag tag = new CompoundTag();
        tag.putInt(TAG_ACTIONS_DONE, actionsDone);
        tag.putString(TAG_NAME_TAG, nameTag);
        tag.putInt(TAG_WORK_POS + "X", workBuildingPos.getX());
        tag.putInt(TAG_WORK_POS + "Y", workBuildingPos.getY());
        tag.putInt(TAG_WORK_POS + "Z", workBuildingPos.getZ());
        tag.putBoolean(TAG_SEARCHED_FOOD, searchedForFoodToday);
        return tag;
    }

    @Override
    public void deserializeNBT(final HolderLookup.Provider provider, final CompoundTag tag) {
        actionsDone = tag.getInt(TAG_ACTIONS_DONE);
        nameTag = tag.getString(TAG_NAME_TAG);
        workBuildingPos = new BlockPos(
                tag.getInt(TAG_WORK_POS + "X"),
                tag.getInt(TAG_WORK_POS + "Y"),
                tag.getInt(TAG_WORK_POS + "Z"));
        searchedForFoodToday = tag.getBoolean(TAG_SEARCHED_FOOD);
    }
}
package com.allthechoices.core.building;

import org.slf4j.Logger;

import com.minecolonies.api.entity.ai.ITickingStateAI;
import com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState;
import com.minecolonies.api.entity.ai.statemachine.states.IAIState;
import com.minecolonies.api.entity.ai.statemachine.states.IState;
import com.minecolonies.api.entity.ai.statemachine.tickratestatemachine.ITickRateStateMachine;
import com.minecolonies.api.entity.ai.statemachine.tickratestatemachine.TickRateStateMachine;
import com.mojang.logging.LogUtils;

/**
 * Phase 3B Stage 1 (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 1,
 * DEC-045 D2 Option B): the api-clean crafter's worker AI — a custom
 * {@link ITickingStateAI} (public api) driven by {@link ATLCArchitectsTableJob}.
 *
 * <p>Stage 1 scope: a live-but-minimal state machine. The engine ticks it every
 * tick via {@code job.getWorkerAI().tick()} (bytecode-verified: the engine calls
 * the INTERFACE method, and its core-class casts are instanceof-guarded — a
 * purely api AI is ticked safely, DEC-013). It counts ticks and holds an
 * {@link AIWorkerState} machine so Stage 2 can hang the visible-labor transitions
 * (walk-to-table, shape-blocks-over-time, progress) on it without re-plumbing.
 *
 * <p>Deliberately entity-free in Stage 1: no citizen navigation, no world writes —
 * the dev lab can tick it headlessly. The real walking/animation work is Stage 2.
 */
public class ATLCArchitectsTableAI implements ITickingStateAI {

    private static final Logger LOGGER = LogUtils.getLogger();

    private final ATLCArchitectsTableJob job;
    private final TickRateStateMachine<IAIState> stateAI;

    /** Lab-visible proof of life: how many ticks this AI has been ticked. */
    private int ticksLived;

    public ATLCArchitectsTableAI(final ATLCArchitectsTableJob job) {
        this.job = job;
        this.stateAI = new TickRateStateMachine<>(
                AIWorkerState.INIT,
                t -> LOGGER.error("[ATLC] architects-table AI state error", t),
                20);
    }

    @Override
    public void tick() {
        ticksLived++;
        stateAI.tick();
        // Stage 2: transition out of INIT into the visible-labor states
        // (walk to table -> shape blocks over time -> complete) here.
    }

    @Override
    public ITickRateStateMachine<IAIState> getStateAI() {
        return stateAI;
    }

    @Override
    public IState getState() {
        return stateAI.getState();
    }

    @Override
    public void onRemoval() {
        ticksLived = 0;
    }

    @Override
    public void resetAI() {
        // Stage 1: nothing to reset — the machine starts at INIT and holds.
        // Stage 2 will reset the visible-labor progression here.
    }

    public int getTicksLived() {
        return ticksLived;
    }

    public ATLCArchitectsTableJob getJob() {
        return job;
    }
}
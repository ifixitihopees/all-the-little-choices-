package com.allthechoices.core.building;

import com.minecolonies.api.entity.ai.statemachine.states.IAIState;

/**
 * Phase 3B Stage 2 (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 2,
 * DEC-045 D2 Option B): the Architect's Table's visible-labor states — the
 * "see it" progression the citizen's job AI walks through over time, so the
 * table's work is a process (walk -> shape over ticks -> complete), not an
 * instant transform. A dedicated {@link IAIState} enum (not reused
 * {@code AIWorkerState} values) keeps the labor loop legible; the engine's
 * core-class reads of a worker's state are instanceof-guarded (Stage 1 recon),
 * so a custom IAIState is ticked safely.
 *
 * <p>Only class-loaded inside the MineColonies class-presence guard (DEC-013).
 */
public enum ATLCTableWorkState implements IAIState {

    /** Fresh assignment: decide whether there is material to shape. */
    INIT(false),
    /** The citizen is walking to the table (headless: treated as arrived). */
    WALKING_TO_TABLE(false),
    /** Shaping blocks over ticks — progression advances here (kill criterion 4). */
    SHAPING_BLOCKS(false),
    /** A batch finished: consume inputs, produce outputs, then loop or idle. */
    BATCH_COMPLETE(false),
    /** Nothing to do (no material): wait for more to arrive. */
    IDLE(false);

    private final boolean okayToEat;

    ATLCTableWorkState(final boolean okayToEat) {
        this.okayToEat = okayToEat;
    }

    @Override
    public boolean isOkayToEat() {
        return okayToEat;
    }
}
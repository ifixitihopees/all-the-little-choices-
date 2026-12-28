package com.allthechoices.core.building;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.core.colony.jobs.AbstractJob;

/**
 * Phase 3B Stage 2 (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 2):
 * the Architect's Table crafter's job — a subclass of MineColonies' core
 * {@link AbstractJob}.
 *
 * <p>Stage 1 implemented the public {@link com.minecolonies.api.colony.jobs.IJob}
 * interface directly (api-clean). Stage 2 bytecode findings (2026-12-28)
 * superseded that approach: the engine's citizen state machine only reaches the
 * WORK state — and only then ticks a job's AI — when the AI is an instance of
 * the CORE {@code AbstractEntityAIBasic}
 * ({@code CitizenAI.calculateNextState()} instanceof gate). An api-clean
 * {@code ITickingStateAI} never passes that gate, so the citizen idles forever
 * and our work loop is never ticked. Extending the core classes is therefore the
 * engine-native wiring; the DEC-013 class-presence guard still applies (this
 * class is only loaded when MineColonies is present).
 *
 * <p>Everything else — assignment, persistence, counters, module wiring — is
 * inherited from {@link AbstractJob}, whose semantics the Stage 1 class mirrored
 * (bytecode-compared 2026-12-27). The one method this class carries is
 * {@link #generateAI()}, which returns the visible-labor AI
 * ({@link ATLCArchitectsTableAI}, Stage 2).
 */
public class ATLCArchitectsTableJob extends AbstractJob<ATLCArchitectsTableAI, ATLCArchitectsTableJob> {

    public ATLCArchitectsTableJob(final ICitizenData citizen) {
        super(citizen);
    }

    @Override
    public ATLCArchitectsTableAI generateAI() {
        return new ATLCArchitectsTableAI(this);
    }
}
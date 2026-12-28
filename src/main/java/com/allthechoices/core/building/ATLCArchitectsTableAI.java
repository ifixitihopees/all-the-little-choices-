package com.allthechoices.core.building;

import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;

import com.minecolonies.api.entity.ai.ITickingStateAI;
import com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState;
import com.minecolonies.api.entity.ai.statemachine.states.IAIState;
import com.minecolonies.api.entity.ai.statemachine.states.IState;
import com.minecolonies.api.entity.ai.statemachine.tickratestatemachine.ITickRateStateMachine;
import com.minecolonies.api.entity.ai.statemachine.tickratestatemachine.TickRateStateMachine;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Phase 3B Stage 2 (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 2,
 * DEC-045 D2 Option B): the api-clean crafter's worker AI — the <b>visible
 * labor</b>. It walks the citizen through {@link ATLCTableWorkState} over time:
 * walk to the table, shape blocks tick-by-tick (progression advances here —
 * kill criterion 4), then complete the batch (consume inputs, produce outputs)
 * and loop or idle. The engine ticks it every tick via
 * {@code job.getWorkerAI().tick()} (bytecode-verified; the engine's core-class
 * reads are instanceof-guarded, so a custom api AI + custom IAIState are safe).
 *
 * <p>The work STATE lives on {@link ATLCArchitectsTableModule} (the table's
 * work-state carrier); this AI only drives it. Headless (no citizen entity) the
 * walk is treated as "arrived" so the dev lab can prove the progression without
 * a world entity; with a real entity it navigates via vanilla pathfinding.
 *
 * <p>Only class-loaded inside the MineColonies class-presence guard (DEC-013).
 */
public class ATLCArchitectsTableAI implements ITickingStateAI {

    private static final Logger LOGGER = LogUtils.getLogger();

    private final ATLCArchitectsTableJob job;
    private final TickRateStateMachine<IAIState> stateAI;

    /** The logical visible-labor state the citizen is in. */
    private ATLCTableWorkState workState = ATLCTableWorkState.INIT;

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

        final ATLCArchitectsTableModule module = module();
        if (module == null) {
            workState = ATLCTableWorkState.IDLE;
            return;
        }

        switch (workState) {
            case INIT:
                if (!module.hasInputs()) {
                    workState = ATLCTableWorkState.IDLE;
                    break;
                }
                module.beginWork();
                workState = ATLCTableWorkState.WALKING_TO_TABLE;
                break;
            case WALKING_TO_TABLE:
                if (arrivedOrHeadless()) {
                    workState = ATLCTableWorkState.SHAPING_BLOCKS;
                }
                break;
            case SHAPING_BLOCKS:
                module.advanceWork();
                emitWorkParticles(module);
                if (module.isWorkComplete()) {
                    workState = ATLCTableWorkState.BATCH_COMPLETE;
                }
                break;
            case BATCH_COMPLETE: {
                final List<ItemStack> outputs = module.completeWork();
                if (!outputs.isEmpty()) {
                    LOGGER.info("[ATLC] architects table produced {} after a shaping batch",
                            describeStacks(outputs));
                }
                workState = module.hasInputs()
                        ? ATLCTableWorkState.WALKING_TO_TABLE
                        : ATLCTableWorkState.IDLE;
                break;
            }
            case IDLE:
            default:
                if (module.hasInputs()) {
                    workState = ATLCTableWorkState.INIT;
                }
                break;
        }
    }

    /** The crafter module this worker is assigned to, or null. */
    private ATLCArchitectsTableModule module() {
        return job.getWorkModule() instanceof ATLCArchitectsTableModule m ? m : null;
    }

    /**
     * True when the citizen is at the table (or there is no entity — headless, so
     * the walk is treated as done). Otherwise issue a vanilla path move and stay.
     */
    private boolean arrivedOrHeadless() {
        final Optional<? extends net.minecraft.world.entity.Entity> entityOpt =
                job.getCitizen().getEntity().map(e -> (net.minecraft.world.entity.Entity) e);
        if (entityOpt.isEmpty()) {
            return true; // headless / not spawned yet: treat as arrived
        }
        final BlockPos target = job.getBuildingPos();
        if (target == null || target.equals(BlockPos.ZERO)) {
            return true; // no building wired yet: treat as arrived
        }
        final net.minecraft.world.entity.Mob entity = (net.minecraft.world.entity.Mob) entityOpt.get();
        if (entity.position().distanceTo(Vec3.atCenterOf(target)) < 2.5) {
            return true; // close enough to work
        }
        entity.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
        return false;
    }

    /** Cosmetic client-visible proof of labor: a few particles over the table, throttled. */
    private void emitWorkParticles(final ATLCArchitectsTableModule module) {
        final ServerLevel level = module.getLevel();
        if (level == null || (ticksLived % 10) != 0) {
            return;
        }
        final BlockPos table = job.getBuildingPos();
        if (table == null || table.equals(BlockPos.ZERO)) {
            return;
        }
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                table.getX() + 0.5, table.getY() + 1.2, table.getZ() + 0.5,
                2, 0.3, 0.3, 0.3, 0.0);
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

    @Override
    public ITickRateStateMachine<IAIState> getStateAI() {
        return stateAI;
    }

    @Override
    public IState getState() {
        return workState;
    }

    @Override
    public void onRemoval() {
        ticksLived = 0;
        workState = ATLCTableWorkState.INIT;
    }

    @Override
    public void resetAI() {
        ticksLived = 0;
        workState = ATLCTableWorkState.INIT;
    }

    public int getTicksLived() {
        return ticksLived;
    }

    public ATLCTableWorkState getWorkState() {
        return workState;
    }

    public ATLCArchitectsTableJob getJob() {
        return job;
    }
}
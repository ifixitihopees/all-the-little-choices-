package com.allthechoices.core.building;

import java.util.List;

import org.slf4j.Logger;

import com.minecolonies.core.colony.buildings.DefaultBuildingInstance;
import com.minecolonies.core.entity.ai.workers.AbstractEntityAIBasic;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/**
 * Phase 3B Stage 2 (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 2):
 * the crafter's worker AI — the <b>visible labor</b>. It walks the citizen to
 * the table and shapes blocks over time through {@link ATLCTableWorkState}
 * (kill criterion 4: progression advances here), then completes the batch
 * (consume inputs, produce outputs) and loops or idles.
 *
 * <p>Stage 2 wiring (bytecode-verified 2026-12-28): the engine only drives a
 * job's AI once the AI is an instance of the core {@link AbstractEntityAIBasic}
 * (the WORK-state instanceof gate in {@code CitizenAI.calculateNextState()});
 * an api-clean {@code ITickingStateAI} is never ticked for real entities. This
 * AI therefore extends the core base class. The base class registers the
 * engine's standard worker transitions on its private state machine, but this
 * class <b>overrides {@link #tick()}</b> with its own module-driven loop, so
 * that machinery stays inert; {@code canGoIdle()} stays false (the base
 * default), which keeps the engine's citizen in the WORK state.
 *
 * <p>The work STATE lives on {@link ATLCArchitectsTableModule} (the table's
 * work-state carrier); this AI only drives it. Citizens are
 * {@code PathfinderMob}s (bytecode-verified 2026-12-28), so the walk uses the
 * vanilla pathfinder on the worker entity.
 *
 * <p>Only class-loaded inside the MineColonies class-presence guard (DEC-013).
 */
public class ATLCArchitectsTableAI
        extends AbstractEntityAIBasic<ATLCArchitectsTableJob, DefaultBuildingInstance> {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** The logical visible-labor state the citizen is in. */
    private ATLCTableWorkState workState = ATLCTableWorkState.INIT;

    /** Lab-visible proof of life: how many ticks this AI has been ticked. */
    private int ticksLived;

    public ATLCArchitectsTableAI(final ATLCArchitectsTableJob job) {
        super(job);
    }

    @Override
    public Class<DefaultBuildingInstance> getExpectedBuildingClass() {
        return DefaultBuildingInstance.class;
    }

    @Override
    public void tick() {
        ticksLived++;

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
                if (arrived()) {
                    workState = ATLCTableWorkState.SHAPING_BLOCKS;
                    LOGGER.info("[ATLC] architects table worker arrived at the table — shaping blocks");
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
     * True when the citizen is at the table. Otherwise issue a vanilla path move
     * and stay. The worker entity is a {@code PathfinderMob} (citizen hierarchy),
     * so {@code worker.getNavigation()} is safe.
     */
    private boolean arrived() {
        final BlockPos target = job.getBuildingPos();
        if (target == null || target.equals(BlockPos.ZERO)) {
            return true; // no building wired yet: treat as arrived
        }
        // Horizontal reach only: the table's anchor block sits a few blocks above the
        // ground the worker stands on (raised platform + pergola), so a 3D distance to
        // the anchor would never drop below the threshold. XZ proximity = "at the table".
        // Measured 2026-12-28: the pathfinder parks the citizen at the nearest reachable
        // point ~4.0 XZ from the anchor, so the threshold needs margin beyond that.
        final double dx = worker.position().x - (target.getX() + 0.5);
        final double dz = worker.position().z - (target.getZ() + 0.5);
        if (Math.sqrt(dx * dx + dz * dz) < 6.0) {
            return true; // close enough to work
        }
        worker.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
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
    public void onRemoval() {
        super.onRemoval();
        ticksLived = 0;
        workState = ATLCTableWorkState.INIT;
    }

    @Override
    public void resetAI() {
        super.resetAI();
        ticksLived = 0;
        workState = ATLCTableWorkState.INIT;
    }

    /** Lab-visible proof of life: how many ticks this AI has been ticked. */
    public int getTicksLived() {
        return ticksLived;
    }

    /** The logical visible-labor state (the engine's getState() is final and inert here). */
    public ATLCTableWorkState getWorkState() {
        return workState;
    }
}
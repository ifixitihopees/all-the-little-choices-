package com.allthechoices.core.building;

import java.util.List;

import org.slf4j.Logger;

import com.minecolonies.core.colony.buildings.DefaultBuildingInstance;
import com.minecolonies.core.entity.ai.workers.AbstractEntityAIBasic;
import com.mojang.logging.LogUtils;

import com.minecolonies.api.crafting.IGenericRecipe;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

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

    // ---- visible-labor visuals (Stage 2, kill criterion 6) ----
    // The work-in-progress block we own on/above the table (oak planks -> oak
    // stairs -> the recipe's output block as progress advances). Tracked so we
    // only ever remove what WE placed — a player building there is never clobbered.
    private BlockPos visualBlockPos;
    private Block lastVisualBlock;
    private ServerLevel visualBlockLevel;
    /** Ticks left to display the finished piece on the table after a batch completes. */
    private int visualHoldTicks;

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
                // Hold the finished piece on the table for a moment (the "you made
                // this" beat) before clearing it and starting the next batch.
                if (visualHoldTicks > 0) {
                    visualHoldTicks--;
                    if (visualHoldTicks == 0) {
                        removeVisualWorkBlock();
                    }
                    break;
                }
                if (arrived()) {
                    workState = ATLCTableWorkState.SHAPING_BLOCKS;
                    LOGGER.info("[ATLC] architects table worker arrived at the table — shaping blocks");
                }
                break;
            case SHAPING_BLOCKS:
                module.advanceWork();
                emitWorkParticles(module);
                emitWorkAnimations(module);
                updateVisualWorkBlock(module);
                swingWorkerArm();
                if (module.isWorkComplete()) {
                    workState = ATLCTableWorkState.BATCH_COMPLETE;
                }
                break;
            case BATCH_COMPLETE: {
                final List<ItemStack> outputs = module.completeWork();
                if (!outputs.isEmpty()) {
                    // Stage 3: the module's description now carries the batch quality tier.
                    LOGGER.info("[ATLC] architects table produced {} after a shaping batch",
                            module.getLastOutputDesc());
                    // Visual feedback for batch completion
                    emitBatchCompleteParticles(module);
                    // Keep the finished piece displayed for ~2s before the next batch.
                    visualHoldTicks = 40;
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

    /** Cosmetic client-visible proof of labor: particles over the table, throttled by progress. */
    private void emitWorkParticles(final ATLCArchitectsTableModule module) {
        final ServerLevel level = module.getLevel();
        if (level == null || (ticksLived % 5) != 0) {
            return;
        }
        final BlockPos table = job.getBuildingPos();
        if (table == null || table.equals(BlockPos.ZERO)) {
            return;
        }
        
        // Vary particle effect based on work progress for visual feedback
        final int progress = module.getProgressPercent();
        
        if (progress < 25) {
            // Early shaping: dust particles
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    table.getX() + 0.5, table.getY() + 1.2, table.getZ() + 0.5,
                    3, 0.4, 0.2, 0.4, 0.01);
        } else if (progress < 50) {
            // Mid shaping: happy villager particles (work progressing)
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    table.getX() + 0.5, table.getY() + 1.2, table.getZ() + 0.5,
                    4, 0.5, 0.3, 0.5, 0.0);
        } else if (progress < 75) {
            // Late shaping: crit particles (intense work)
            level.sendParticles(ParticleTypes.CRIT,
                    table.getX() + 0.5, table.getY() + 1.2, table.getZ() + 0.5,
                    5, 0.6, 0.4, 0.6, 0.1);
        } else {
            // Nearly complete: enchanting table particles (almost done)
            level.sendParticles(ParticleTypes.ENCHANT,
                    table.getX() + 0.5, table.getY() + 1.2, table.getZ() + 0.5,
                    6, 0.7, 0.5, 0.7, 0.2);
        }
        
        // Add subtle sound effect for work in progress
        if (ticksLived % 20 == 0) {
            level.playSound(null, table, net.minecraft.sounds.SoundEvents.BREWING_STAND_BREW,
                    net.minecraft.sounds.SoundSource.BLOCKS, 0.3f, 1.2f);
        }
    }

    /** Cosmetic client-visible proof of labor: animations over the table, throttled by progress. */
    private void emitWorkAnimations(final ATLCArchitectsTableModule module) {
        final ServerLevel level = module.getLevel();
        if (level == null || (ticksLived % 10) != 0) {
            return;
        }
        final BlockPos table = job.getBuildingPos();
        if (table == null || table.equals(BlockPos.ZERO)) {
            return;
        }
        
        // Vary animation effect based on work progress for visual feedback
        final int progress = module.getProgressPercent();
        
        if (progress < 25) {
            // Early shaping: block-breaking debris. NOTE (1.21.1 API): ParticleTypes.BLOCK
            // is a ParticleType<BlockParticleOption>, which does NOT extend ParticleOptions,
            // so it needs the BlockParticleOption wrapper for sendParticles.
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,
                            Blocks.OAK_PLANKS.defaultBlockState()),
                    table.getX() + 0.5, table.getY() + 1.0, table.getZ() + 0.5,
                    8, 0.3, 0.2, 0.3, 0.04);
        } else if (progress < 50) {
            // Mid shaping: crit particles (work progressing)
            level.sendParticles(ParticleTypes.CRIT,
                    table.getX() + 0.5, table.getY() + 1.0, table.getZ() + 0.5,
                    12, 0.4, 0.3, 0.4, 0.08);
        } else if (progress < 75) {
            // Late shaping: enchanting table particles (intense work)
            level.sendParticles(ParticleTypes.ENCHANT,
                    table.getX() + 0.5, table.getY() + 1.0, table.getZ() + 0.5,
                    15, 0.5, 0.4, 0.5, 0.12);
        } else {
            // Nearly complete: end rod particles (almost done)
            level.sendParticles(ParticleTypes.END_ROD,
                    table.getX() + 0.5, table.getY() + 1.0, table.getZ() + 0.5,
                    20, 0.6, 0.5, 0.6, 0.15);
        }
    }

    /** Visual feedback when a batch completes successfully. */
    private void emitBatchCompleteParticles(final ATLCArchitectsTableModule module) {
        final ServerLevel level = module.getLevel();
        if (level == null) {
            return;
        }
        final BlockPos table = job.getBuildingPos();
        if (table == null || table.equals(BlockPos.ZERO)) {
            return;
        }
        
        // Celebration particles when batch completes
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING,
                table.getX() + 0.5, table.getY() + 1.5, table.getZ() + 0.5,
                30, 0.8, 0.6, 0.8, 0.3);
        
        // Additional happy particles
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                table.getX() + 0.5, table.getY() + 1.2, table.getZ() + 0.5,
                15, 0.6, 0.4, 0.6, 0.1);
        
        // Sound effect for batch completion (verified name in 1.21.1 mappings:
        // UI_CARTOGRAPHY_TABLE_USE does not exist; take_result is the real event)
        level.playSound(null, table, net.minecraft.sounds.SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT,
                net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.0f);
    }

    // ---- Option 1+2: temp work-in-progress block + worker arm swing ----

    /**
     * The piece taking shape, physically on the table: raw material early, a
     * half-shaped piece mid-batch, and the recipe's actual output block at the
     * end — so the user watches the finished door/shingle appear under the
     * worker's hands. Only the spot directly above the table anchor is touched,
     * and only when it is air or a block WE placed (a player build is never
     * clobbered).
     */
    private void updateVisualWorkBlock(final ATLCArchitectsTableModule module) {
        final ServerLevel level = module.getLevel();
        if (level == null) {
            return;
        }
        final BlockPos table = job.getBuildingPos();
        if (table == null || table.equals(BlockPos.ZERO)) {
            return;
        }
        final BlockPos spot = table.above();
        final BlockState current = level.getBlockState(spot);
        final boolean ours = lastVisualBlock != null && current.is(lastVisualBlock);
        if (!current.isAir() && !ours) {
            return; // someone else built here — back off, particles still show
        }
        final Block wanted = visualBlockFor(module);
        if (wanted == null || current.is(wanted)) {
            return;
        }
        level.setBlock(spot, wanted.defaultBlockState(), Block.UPDATE_ALL);
        visualBlockPos = spot;
        lastVisualBlock = wanted;
        visualBlockLevel = level;
    }

    /** Remove the work-in-progress block — but only if it is still the one we placed. */
    private void removeVisualWorkBlock() {
        if (visualBlockPos == null || lastVisualBlock == null || visualBlockLevel == null) {
            return;
        }
        if (visualBlockLevel.getBlockState(visualBlockPos).is(lastVisualBlock)) {
            visualBlockLevel.setBlock(visualBlockPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        visualBlockPos = null;
        lastVisualBlock = null;
        visualBlockLevel = null;
    }

    /** Progress -> which block sits on the table this tick. */
    private Block visualBlockFor(final ATLCArchitectsTableModule module) {
        final int progress = module.getProgressPercent();
        if (progress < 34) {
            return Blocks.OAK_PLANKS;          // raw material
        }
        if (progress < 67) {
            return Blocks.OAK_STAIRS;          // half-shaped
        }
        // Wall-segment batches show the thing they actually make.
        if (module.isWallSegmentMode()) {
            return ATLCCompositeBlocks.COMPOSITE_WALL.get();
        }
        // Nearly done: show the recipe's real output when it is a placeable block
        // (the DO fancy_door demo recipe qualifies), else a clean finished look.
        final IGenericRecipe recipe = module.getCurrentRecipe();
        if (recipe != null && recipe.getPrimaryOutput().getItem() instanceof final BlockItem blockItem) {
            return blockItem.getBlock();
        }
        return Blocks.QUARTZ_BLOCK;
    }

    /**
     * Option 2: the worker's arm-swing animation — vanilla's
     * {@code LivingEntity.swing(InteractionHand)} broadcasts the swing packet to
     * every client in range, so the citizen visibly works at the table between
     * particle bursts. Throttled to one swing per 8 ticks.
     */
    private void swingWorkerArm() {
        if ((ticksLived % 8) == 0) {
            worker.swing(InteractionHand.MAIN_HAND);
        }
    }

    @Override
    public void onRemoval() {
        super.onRemoval();
        ticksLived = 0;
        workState = ATLCTableWorkState.INIT;
        removeVisualWorkBlock();
    }

    @Override
    public void resetAI() {
        super.resetAI();
        ticksLived = 0;
        workState = ATLCTableWorkState.INIT;
        removeVisualWorkBlock();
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
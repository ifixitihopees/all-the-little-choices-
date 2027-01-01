package com.allthechoices.core;

import java.util.List;

import org.slf4j.Logger;

import com.allthechoices.core.building.ATLCCompositeWallBE;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCMaterial;
import com.allthechoices.core.quality.ATLCBatchQuality;
import com.allthechoices.core.quality.ATLCQualityMath;
import com.allthechoices.core.wall.ATLCWallRead;
import com.allthechoices.core.wall.ATLCWallReaderRegistry;
import com.mojang.logging.LogUtils;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * /atlc_inspect_wall <x> <y> <z> — Phase 3D Stage 4 dev command: shows detailed information
 * about a composite wall's layers, thickness, R/U values, batch quality tiers, and degradation state.
 * 
 * <p>This command fulfills the educational pillar ("look what I built" made readable) by providing
 * legible output about the wall's construction quality and current condition.
 * 
 * <p>Vanilla-only, config-gated on {@code wallInspector} (DEC-013 safe: no MineColonies).
 */
public final class ATLCWallInspectorCommand {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC WallInspector] ";

    private ATLCWallInspectorCommand() {
    }

    /** Register on the game event bus (called from ATLCCore's constructor). */
    public static void register(final RegisterCommandsEvent event) {
        if (!Config.WALL_INSPECTOR.get()) {
            return;
        }
        event.getDispatcher().register(
                Commands.literal("atlc_inspect_wall")
                        // With no arguments: inspect whatever block the player is looking at.
                        // The old form required typed coordinates, which is how the command
                        // "did not work" in play — the user had no idea what to type.
                        .executes(ctx -> inspectLookingAt(ctx.getSource()))
                        .then(Commands.argument("x", com.mojang.brigadier.arguments.IntegerArgumentType.integer())
                                .then(Commands.argument("y", com.mojang.brigadier.arguments.IntegerArgumentType.integer())
                                        .then(Commands.argument("z", com.mojang.brigadier.arguments.IntegerArgumentType.integer())
                                                .executes(ctx -> inspect(
                                                        ctx.getSource(),
                                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "x"),
                                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "y"),
                                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "z")))))));
        LOGGER.info(TAG + "registered /atlc_inspect_wall [<x> <y> <z>] (wallInspector config enabled)");
    }

    /** Bare form: resolve the target from the player's look ray, then inspect it. */
    private static int inspectLookingAt(final CommandSourceStack source) {
        if (!(source.getEntity() instanceof net.minecraft.world.entity.player.Player player)) {
            source.sendFailure(Component.literal(
                    "/atlc_inspect_wall needs a player to look at the wall, or x y z arguments."));
            return 0;
        }
        final net.minecraft.world.phys.HitResult hit = player.pick(8.0, 1.0f, false);
        if (!(hit instanceof net.minecraft.world.phys.BlockHitResult blockHit)) {
            source.sendFailure(Component.literal(
                    "No block in view — look at a wall (within 8 blocks) or pass x y z."));
            return 0;
        }
        final BlockPos pos = blockHit.getBlockPos();
        return inspect(source, pos.getX(), pos.getY(), pos.getZ());
    }

    private static int inspect(final CommandSourceStack source, final int x, final int y, final int z) {
        final ServerLevel level = source.getLevel();
        final BlockPos pos = new BlockPos(x, y, z);
        
        // Check if there's a composite wall BE at this position
        if (!(level.getBlockEntity(pos) instanceof ATLCCompositeWallBE be)) {
            source.sendFailure(Component.literal("No composite wall found at " + x + ", " + y + ", " + z));
            return 0;
        }
        
        List<ATLCCompositeWallBE.Layer> layers = be.getLayers();
        if (layers.isEmpty()) {
            source.sendFailure(Component.literal("Composite wall at " + x + ", " + y + ", " + z + " has no layers"));
            return 0;
        }
        
        // Build the inspection report using the pure describe helper
        String report = describeWall(level, pos);
        
        // Send the report
        source.sendSuccess(() -> Component.literal(report), false);
        return 1;
    }

    /**
     * Pure describe helper: builds a legible inspection report for the wall at {@code pos}.
     * This method can be called by labs without needing a CommandSourceStack.
     *
     * <p>R/U values are delegated to ATLCWallReaderRegistry for bit-exact reader equality.
     *
     * @param level Server level
     * @param pos Block position of the composite wall
     * @return Legible inspection report string
     */
    public static String describeWall(final ServerLevel level, final BlockPos pos) {
        ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
        
        // Use the reader registry to get R/U values (bit-exact with data model)
        ATLCWallReaderRegistry registry = ATLCWallReaderRegistry.withDefaults(catalogs);
        var wallReadOpt = registry.read(level, pos, Direction.NORTH);
        
        if (wallReadOpt.isEmpty()) {
            return "No wall found at " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
        }
        
        ATLCWallRead wallRead = wallReadOpt.get();
        List<ATLCCompositeWallBE.Layer> layers = getLayersFromBE(level, pos);
        
        if (layers == null || layers.isEmpty()) {
            return "No composite wall BE found at " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
        }
        
        // Build the inspection report
        StringBuilder report = new StringBuilder();
        report.append("=== WALL INSPECTION REPORT ===\n");
        report.append("Position: ").append(pos.getX()).append(", ").append(pos.getY()).append(", ").append(pos.getZ()).append("\n");
        report.append("Shape Reader: ").append(wallRead.shape()).append("\n");
        report.append("Total Layers: ").append(layers.size()).append("\n\n");
        
        // Layer details from BE
        report.append("LAYER DETAILS (outside → inside):\n");
        for (int i = 0; i < layers.size(); i++) {
            ATLCCompositeWallBE.Layer layer = layers.get(i);
            report.append(String.format("Layer %d: %s\n", i + 1, layer.material()));
            report.append(String.format("  Thickness: %d block(s)\n", layer.thickness()));
            report.append(String.format("  Integrity: %.1f%%\n", layer.integrity() * 100.0));
            report.append(String.format("  Batch Quality: %.1f (%s)\n", 
                layer.batchQuality(), 
                ATLCBatchQuality.tierName((double)layer.batchQuality())));
            
            // Get material properties if available
            ATLCMaterial material = catalogs.materials().get(layer.material());
            if (material != null) {
                report.append(String.format("  Material: k=%.3f, durability=%d\n", 
                    material.conductivityK(), material.durability()));
            } else {
                report.append("  Material: unknown (not in catalog)\n");
            }
            
            report.append("\n");
        }
        
        // Summary statistics — R/U from reader registry (bit-exact)
        report.append("=== SUMMARY ===\n");
        report.append(String.format("Total Thickness: %.1f block(s)\n", wallRead.totalThickness()));
        report.append(String.format("Total R-Value: %.2f\n", wallRead.resistance()));
        if (wallRead.uValue() > 0) {
            report.append(String.format("Total U-Value: %.3f\n", wallRead.uValue()));
        } else {
            report.append("Total U-Value: N/A\n");
        }
        
        // Overall condition assessment
        double avgIntegrity = layers.stream().mapToDouble(ATLCCompositeWallBE.Layer::integrity).average().orElse(0.0);
        double avgBatchQuality = layers.stream().mapToDouble(ATLCCompositeWallBE.Layer::batchQuality).average().orElse(0.0);
        
        report.append(String.format("Average Integrity: %.1f%%\n", avgIntegrity * 100.0));
        report.append(String.format("Average Batch Quality: %.1f (%s)\n", 
            avgBatchQuality, 
            ATLCBatchQuality.tierName(avgBatchQuality)));
        
        // Condition tier based on average integrity
        int conditionTier = ATLCQualityMath.conditionTier(avgIntegrity * 100.0);
        report.append(String.format("Condition Tier: %d (%s)\n", 
            conditionTier, 
            getConditionTierName(conditionTier)));
        
        return report.toString();
    }

    /**
     * Get the layer stack from the composite wall BE at {@code pos}, or null if not found.
     */
    private static List<ATLCCompositeWallBE.Layer> getLayersFromBE(final ServerLevel level, final BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof ATLCCompositeWallBE be)) {
            return null;
        }
        return be.getLayers();
    }
    
    private static String getConditionTierName(int tier) {
        return switch (tier) {
            case 0 -> "Pristine";
            case 1 -> "Good";
            case 2 -> "Weathered";
            case 3 -> "Worn";
            case 4 -> "Crumbling";
            default -> "Unknown";
        };
    }
}
package com.allthechoices.core;

import java.util.Set;

import org.slf4j.Logger;

import com.allthechoices.core.building.ATLCWallShowcaseYard;
import com.mojang.logging.LogUtils;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * /atlc_wall_yard — Phase 3D Stage 4 dev command: put the player in front of the Wall
 * Showcase Yard and say what to look at.
 *
 * <p>Why a command and not just the log line: the coords in the server log are not something
 * anyone should have to type, and the 2026-12-30 round ended with "I was unable to see it in
 * world" — the yard existed, the user was somewhere else. This rebuilds the yard first (so it
 * is there even if it was edited or removed), then teleports to the walkway in front of the
 * 1-tall cutaway run, where the cross-section strata are visible from standing height.
 *
 * <p>Vanilla-only, config-gated on {@code wallShowcaseYard} (DEC-013 safe: no MineColonies).
 */
public final class ATLCWallYardCommand {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC WallYardCmd] ";

    /** Yaw 180 = facing north, toward the runs; slight downward pitch to see the cutaway top. */
    private static final float VIEW_YAW = 180.0f;
    private static final float VIEW_PITCH = 28.0f;

    private ATLCWallYardCommand() {
    }

    /** Register on the game event bus (called from ATLCCore's constructor). */
    public static void register(final RegisterCommandsEvent event) {
        if (!Config.WALL_SHOWCASE_YARD.get()) {
            return;
        }
        event.getDispatcher().register(Commands.literal("atlc_wall_yard")
                .executes(ctx -> go(ctx.getSource())));
        LOGGER.info(TAG + "registered /atlc_wall_yard (wallShowcaseYard config enabled)");
    }

    private static int go(final CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("/atlc_wall_yard must be run by a player."));
            return 0;
        }
        final ServerLevel level = source.getServer().overworld();
        ATLCWallShowcaseYard.ensureBuilt(level);

        final BlockPos view = ATLCWallShowcaseYard.viewpoint(level);
        // The floor course is at view.y - 1, so stand on the floor: y = view.y.
        player.teleportTo(level, view.getX() + 0.5, view.getY(), view.getZ() + 0.5,
                Set.of(), VIEW_YAW, VIEW_PITCH);

        source.sendSuccess(() -> Component.literal(
                "Showcase Yard at " + view.getX() + ", " + view.getY() + ", " + view.getZ()
                        + " — you are standing in front of the CUTAWAY run: look down at its top face "
                        + "for cladding / framing / insulation / framing / interior. "
                        + "Runs 1 and 3 show their cladding to the south, run 2 shows its plaster "
                        + "(its brick is on the far side), and the L corner at the east end shows the "
                        + "cross-section on the end faces."), false);
        return 1;
    }
}

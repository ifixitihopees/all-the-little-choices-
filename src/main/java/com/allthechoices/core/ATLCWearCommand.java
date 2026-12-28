package com.allthechoices.core;

import org.slf4j.Logger;

import com.allthechoices.core.building.ATLCWearYard;
import com.allthechoices.core.quality.ATLCQualityMath;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.logging.LogUtils;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * /atlc_wear_age &lt;days&gt; — Phase 3A dev command (spec §6): ages the Wear Yard's demo
 * walls by N in-game days and rebuilds them, so the player can WATCH the slow crumble
 * ({@code /atlc_wear_age 10} = a small step; {@code /atlc_wear_age 100} = the full
 * fall-apart for comparison).
 *
 * <p>Vanilla-only, config-gated on {@code wearYard} (DEC-013 safe: no MineColonies).
 * The command runs no gameplay logic itself — it delegates to the same yard builder the
 * server-start hook and the daily aging hook use, so what the command shows is exactly
 * what the simulation produces.
 */
public final class ATLCWearCommand {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC WearCmd] ";

    private ATLCWearCommand() {
    }

    /** Register on the game event bus (called from ATLCCore's constructor). */
    public static void register(final RegisterCommandsEvent event) {
        if (!Config.WEAR_YARD.get()) {
            return;
        }
        event.getDispatcher().register(
                Commands.literal("atlc_wear_age")
                        .then(Commands.argument("days", IntegerArgumentType.integer(1, 3650))
                                .executes(ctx -> age(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "days")))));
        LOGGER.info(TAG + "registered /atlc_wear_age <days> (wearYard config enabled)");
    }

    private static int age(final CommandSourceStack source, final int days) {
        final ServerLevel overworld = source.getServer().overworld();
        if (!ATLCWearYard.isBuilt()) {
            source.sendFailure(Component.literal("The Wear Yard is not built (wearYard config disabled?)."));
            return 0;
        }
        ATLCWearYard.ageAndRebuild(overworld, days);
        final double oak = ATLCWearYard.oakBaseCondition();
        final double stone = ATLCWearYard.stoneBaseCondition();
        final String msg = String.format(
                "Wear Yard aged %d day(s) — now %d d total: apprentice oak condition %.1f (tier %d), "
                        + "master stone condition %.1f (tier %d). Watch the oak creep; the stone endures.",
                days, ATLCWearYard.currentAge(),
                oak, ATLCQualityMath.conditionTier(oak),
                stone, ATLCQualityMath.conditionTier(stone));
        source.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }
}
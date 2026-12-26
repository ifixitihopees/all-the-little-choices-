package com.allthechoices.core;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Common config for ATLC Core. Later systems (metallurgy tolerances, colony rules,
 * background-sim tick budgets) will add their own sections here or in their own mods.
 */
public class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue LOG_BOOT_MESSAGE = BUILDER
            .comment("Log the ATLC Core boot message")
            .define("logBootMessage", true);

    public static final ModConfigSpec.BooleanValue BLUEPRINT_LAB = BUILDER
            .comment("[DEV] Run the Spike A blueprint round-trip lab at server start (bible doc 13). Set false for production.")
            .define("blueprintLab", true);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {}
}

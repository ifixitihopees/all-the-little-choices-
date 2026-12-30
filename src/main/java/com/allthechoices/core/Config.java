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

    public static final ModConfigSpec.BooleanValue GROWTH_LAB = BUILDER
            .comment("[DEV] Run the Growing Croft in-world T1->T5 growth lab at server start (docs 00/05/13, DEC-033). Set false for production.")
            .define("growthLab", true);

    public static final ModConfigSpec.BooleanValue QUALITY_LAB = BUILDER
            .comment("[DEV] Run the Phase 1 quality-slice verification lab at server start (docs/07_PHASE_SPECS/phase1_quality_slice.md, DEC-035). Set false for production.")
            .define("qualityLab", true);

    public static final ModConfigSpec.BooleanValue BRIDGE_LAB = BUILDER
            .comment("[DEV] Run the Phase 1b live-citizen happiness bridge lab at server start (docs/07_PHASE_SPECS/phase1b_live_citizen_bridge.md). Set false for production.")
            .define("bridgeLab", true);

    public static final ModConfigSpec.BooleanValue STATUS_LAB = BUILDER
            .comment("[DEV] Run the Phase 2A status-cascade verification lab at server start (docs/07_PHASE_SPECS/phase2_status_and_skills.md). Set false for production.")
            .define("statusLab", true);

    public static final ModConfigSpec.BooleanValue BATCH_LAB = BUILDER
            .comment("[DEV] Run the Phase 2B batch-quality verification lab at server start (docs/07_PHASE_SPECS/phase2_status_and_skills.md). Set false for production.")
            .define("batchLab", true);

    public static final ModConfigSpec.BooleanValue WEAR_LAB = BUILDER
            .comment("[DEV] Run the Phase 3A wear verification lab at server start (docs/07_PHASE_SPECS/phase3a_degradation.md, DEC-041). Set false for production.")
            .define("wearLab", true);

    public static final ModConfigSpec.BooleanValue WEAR_YARD = BUILDER
            .comment("[DEV] Build the Wear Yard demo walls near spawn + /atlc_wear_age command + daily aging (Phase 3A visual wear). Set false for production.")
            .define("wearYard", true);

    public static final ModConfigSpec.ConfigValue<Integer> WEAR_YARD_AGE_DAYS = BUILDER
            .comment("[DEV] In-game days the Wear Yard starts pre-aged (default 60 = slow crumble: apprentice oak visibly weathered, master stone pristine).")
            .defineInRange("wearYardAgeDays", 60, 0, 3650, Integer.class);

    public static final ModConfigSpec.BooleanValue DO_RECON_LAB = BUILDER
            .comment("[DEV] Run the Phase 3B Domum Ornamentum cutter runtime recon at server start (docs/17, DEC-038). Set false for production.")
            .define("doReconLab", true);

    public static final ModConfigSpec.BooleanValue DO_BLOCK_SANITY_LAB = BUILDER
            .comment("[DEV] Run the Phase 3B Stage 0 DO block sanity lab at server start (docs/07_PHASE_SPECS/phase3b_architects_table.md, DEC-045 D4). Set false for production.")
            .define("doBlockSanityLab", true);

    public static final ModConfigSpec.BooleanValue ARCHITECTS_TABLE_LAB = BUILDER
            .comment("[DEV] Run the Phase 3B Stage 1 Architect's Table lab at server start (docs/07_PHASE_SPECS/phase3b_architects_table.md, DEC-045 D2). Set false for production.")
            .define("architectsTableLab", true);

    public static final ModConfigSpec.BooleanValue THICK_WALL_SPIKE_LAB = BUILDER
            .comment("[DEV] Phase 3D Stage 0 thick-wall fallback spike: run 1 (fresh world) places a 3-thick insulated + 1-thick medieval wall via the blueprint pipeline, verifies, then HALTS the dedicated server so the save can be proven; run 2 (same world) verifies the walls survived save/load. Set false for production.")
            .define("thickWallSpikeLab", true);

    public static final ModConfigSpec.BooleanValue COMPOSITE_WALL_SPIKE_LAB = BUILDER
            .comment("[DEV] Phase 3D Stage 0b composite-wall spike (DEC-053 D1 a'): run 1 places a 4x4x1 composite-wall blueprint, stamps each cell's BE layer stack, verifies, then HALTS the dedicated server; run 2 verifies blocks AND BE layer NBT survived save/load. Set false for production.")
            .define("compositeWallSpikeLab", true);

    public static final ModConfigSpec.BooleanValue WALL_READER_LAB = BUILDER
            .comment("[DEV] Phase 3D Stage 1 wall-reader lab (DEC-053): run 1 places 3 composite walls + 1 loose voxel wall (direct placement, no blueprint), proves the expandable reader registry reads them (R/U == ATLCRoomInstance data model exact, voxel-scan fallback included), then HALTS the dedicated server; run 2 proves the reads survive save/load. Only ONE halting lab may be enabled at a time — disable the thick-wall/composite-wall spikes in this file before running. Set false for production.")
            .define("wallReaderLab", true);

    public static final ModConfigSpec.BooleanValue WALL_ASSEMBLY_LAB = BUILDER
            .comment("[DEV] Phase 3D Stage 2 physical layered blueprint lab (DEC-054): authored multi-layer wall assemblies (stage2_sample.json, catalog ids + DEC-054 roles) are synthesized into a structure pack, placed via the blueprint->StructurePlacer pipeline, each cell's BE layer stack stamped, then run 1 HALTS the dedicated server for the save proof; run 2 proves the authored walls + BE layer NBT survive save/load AND the Stage 1 reader still reads them back with R/U == the data model. Default FALSE on purpose: a new halting lab must not auto-enable on a stale toml. Only ONE halting lab may be enabled at a time. Set false for production.")
            .define("wallAssemblyLab", false);

    public static final ModConfigSpec.BooleanValue WALL_SEGMENT_LAB = BUILDER
            .comment("[DEV] Run the DEC-055 wall-segment verification lab at server start (docs/07_PHASE_SPECS/phase3d_layered_wall_assembly.md). Pure data — never halts. Set false for production.")
            .define("wallSegmentLab", true);

    public static final ModConfigSpec.BooleanValue WALL_SEGMENT_CRAFTING_LAB = BUILDER
            .comment("[DEV] Phase 3D Increment 2 wall segment crafting + placement verification lab. Tests craftWallSegment() and data component round-trip. Pure computation — never halts. Set false for production.")
            .define("wallSegmentCraftingLab", true);

    public static final ModConfigSpec.BooleanValue WALL_LEDGER_INTEGRATION_LAB = BUILDER
            .comment("[DEV] Phase 3D Stage 3 wall batch-quality ledger integration lab. Tests master vs apprentice divergence, persistence, and backward compatibility. Pure computation — never halts. Set false for production.")
            .define("wallLedgerIntegrationLab", true);

    public static final ModConfigSpec.BooleanValue WALL_INSPECTOR = BUILDER
            .comment("[DEV] Phase 3D Stage 4 wall inspector command (/atlc_inspect_wall). Shows detailed wall layer information, R/U values, batch quality, and condition. Set false for production.")
            .define("wallInspector", true);

    public static final ModConfigSpec.BooleanValue WALL_STAGE4_LAB = BUILDER
            .comment("[DEV] Phase 3D Stage 4 lab: inspector legibility + insulation recipe era-gate. Pure computation — never halts. Set false for production.")
            .define("wallStage4Lab", true);

    public static final ModConfigSpec.BooleanValue WALL_SHOWCASE_YARD = BUILDER
            .comment("[DEV] Phase 3D Stage 4 wall showcase yard: visual proof of layered composite rendering. Four walls demonstrating different assemblies + quality tiers. Set false for production.")
            .define("wallShowcaseYard", true);

    public static final ModConfigSpec.BooleanValue CUTTER_CRAFT_LAB = BUILDER
            .comment("[DEV] Phase 3D Stage 4 cutter craftability lab: proves DO Architect's Cutter recipe loads + era gate works. Pure computation — never halts. Set false for production.")
            .define("cutterCraftLab", true);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {}
}

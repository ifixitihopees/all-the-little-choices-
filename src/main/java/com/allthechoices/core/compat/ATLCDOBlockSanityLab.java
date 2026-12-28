package com.allthechoices.core.compat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;

import com.ldtteam.domumornamentum.block.ModBlocks;
import com.ldtteam.domumornamentum.shingles.ShingleHeightType;
import com.minecolonies.api.crafting.IGenericRecipe;
import com.minecolonies.api.crafting.ModCraftingTypes;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Phase 3B Stage 0 (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 0,
 * DEC-045 D4): in-world sanity check of the Domum Ornamentum blocks the Architect's
 * Table will build on — BEFORE the build depends on them. The user reported DO
 * blocks as buggy in their own play ("a rewrite might not or might hurt badly"),
 * so this lab flags anything broken server-side now: registry presence, item
 * forms, blockstate validity, and a place/read-back/restore round-trip in the
 * real world. It also audits the cutter-recipe OUTPUT catalog (the exact pieces
 * the Table will produce) for honest gaps — feeding Stage 4's per-piece
 * replacement list from evidence, not guesses.
 *
 * <p>Limits (honest): a dedicated server cannot see client rendering bugs — the
 * user's bugs may be visual, which needs the dev client (kill criterion 6). This
 * lab covers everything checkable headlessly and says so in its report.
 *
 * <p>World writes are confined to a fixed AIR-only test spot above spawn and are
 * always restored to AIR, so re-running at every server start is safe.
 * MineColonies + DO-touching: only class-loaded inside the ATLCCore guards (DEC-013).
 */
public final class ATLCDOBlockSanityLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC DO Sanity] ";

    /** Representative blocks for the in-world round-trip (one per family the Table produces). */
    private static final String[] WORLD_ROUNDTRIP_FAMILIES = {
            "shingle_default", "timber_frame_0", "panel", "post", "pillar_0", "fancy_door",
            "dynamic_timber_frame",
    };

    private final List<String> results = new ArrayList<>();
    private int passed;
    private int failed;

    public static void run(final ServerLevel level) {
        new ATLCDOBlockSanityLab().execute(level);
    }

    private void execute(final ServerLevel level) {
        LOGGER.info(TAG + "=== Phase 3B Stage 0 DO block sanity starting ===");
        final Map<String, Block> families = new LinkedHashMap<>();
        try {
            collectFamilies(families);
            checkRegistryPresence(families);
            checkItemForms(families);
            checkBlockstates(families);
            checkWorldRoundTrip(level, families);
            checkCutterOutputCatalog(level);
        } catch (final RuntimeException e) {
            fail("lab crashed: " + e.getMessage());
            LOGGER.error(TAG + "lab crashed", e);
        }
        report();
    }

    // ---- family collection ----

    /** Gather one representative block per DO family the Architect's Table will produce. */
    private void collectFamilies(final Map<String, Block> families) {
        final ModBlocks do$ = ModBlocks.getInstance();
        put(families, "architects_cutter", do$.getArchitectsCutter());
        put(families, "shingle_default", do$.getShingle(ShingleHeightType.DEFAULT));
        put(families, "shingle_flat", do$.getShingle(ShingleHeightType.FLAT));
        put(families, "shingle_flat_lower", do$.getShingle(ShingleHeightType.FLAT_LOWER));
        put(families, "shingle_slab", do$.getShingleSlab());
        final List<? extends Block> frames = do$.getTimberFrames();
        put(families, "timber_frame_0", frames.isEmpty() ? null : frames.get(0));
        put(families, "panel", do$.getPanel());
        put(families, "post", do$.getPost());
        final List<? extends Block> pillars = do$.getPillars();
        put(families, "pillar_0", pillars.isEmpty() ? null : pillars.get(0));
        put(families, "fancy_door", do$.getFancyDoor());
        put(families, "dynamic_timber_frame", do$.getDynamicTimberFrame());
        put(families, "paper_wall", do$.getPaperWall());
        LOGGER.info(TAG + "collected " + families.size() + " DO block families "
                + "(timber frames total=" + frames.size() + ", pillars total=" + pillars.size() + ")");
    }

    private void put(final Map<String, Block> families, final String name, final Block block) {
        if (block != null) {
            families.put(name, block);
        } else {
            fail("family " + name + " is null from ModBlocks");
        }
    }

    // ---- checks ----

    /** SANITY 1: every family block is registered in the live BLOCK registry under domum_ornamentum. */
    private void checkRegistryPresence(final Map<String, Block> families) {
        for (final Map.Entry<String, Block> e : families.entrySet()) {
            final ResourceLocation key = BuiltInRegistries.BLOCK.getKey(e.getValue());
            final boolean ok = key != null && "domum_ornamentum".equals(key.getNamespace());
            check("SANITY 1: " + e.getKey() + " registered (domum_ornamentum ns)", ok,
                    key == null ? "no registry key" : "key=" + key);
        }
    }

    /** SANITY 2: every family block has a real, registered item form (not AIR). */
    private void checkItemForms(final Map<String, Block> families) {
        for (final Map.Entry<String, Block> e : families.entrySet()) {
            final Item item = e.getValue().asItem();
            final ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
            final boolean ok = item != Blocks.AIR.asItem() && key != null
                    && "domum_ornamentum".equals(key.getNamespace());
            check("SANITY 2: " + e.getKey() + " has registered item form", ok,
                    key == null ? "item=AIR/unregistered" : "item=" + key);
        }
    }

    /** SANITY 3: default blockstates are constructible and self-consistent. */
    private void checkBlockstates(final Map<String, Block> families) {
        for (final Map.Entry<String, Block> e : families.entrySet()) {
            boolean ok = false;
            String detail;
            try {
                final BlockState state = e.getValue().defaultBlockState();
                ok = state != null && state.getBlock() == e.getValue()
                        && e.getValue().getStateDefinition() != null;
                detail = "default state=" + state.getBlock() + ", properties="
                        + e.getValue().getStateDefinition().getProperties().size();
            } catch (final RuntimeException ex) {
                detail = "threw: " + ex.getMessage();
            }
            check("SANITY 3: " + e.getKey() + " default blockstate valid", ok, detail);
        }
    }

    /**
     * SANITY 4: place → read back → restore, in the real world, at a fixed AIR-only
     * spot above spawn. Anything not AIR is skipped with a warning (re-run safety);
     * everything we place is restored to AIR.
     */
    private void checkWorldRoundTrip(final ServerLevel level, final Map<String, Block> families) {
        final BlockPos origin = level.getSharedSpawnPos();
        int slot = 0;
        for (final String family : WORLD_ROUNDTRIP_FAMILIES) {
            final Block block = families.get(family);
            if (block == null) {
                fail("SANITY 4: " + family + " missing for round-trip");
                continue;
            }
            final BlockPos pos = origin.offset(48 + slot * 2, 40, 48);
            slot++;
            final BlockState before = level.getBlockState(pos);
            if (!before.isAir()) {
                warn("SANITY 4: " + family + " skipped — test spot " + pos + " not AIR ("
                        + before.getBlock() + "); left untouched (re-run safety)");
                continue;
            }
            boolean ok = false;
            String detail;
            try {
                final BlockState state = block.defaultBlockState();
                level.setBlockAndUpdate(pos, state);
                final BlockState read = level.getBlockState(pos);
                ok = read.getBlock() == block;
                detail = "placed " + block + " at " + pos + ", read back " + read.getBlock()
                        + (ok ? "" : " — MISMATCH");
            } catch (final RuntimeException ex) {
                detail = "threw: " + ex.getMessage();
            } finally {
                // always restore, even on failure
                try {
                    level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                } catch (final RuntimeException ex) {
                    LOGGER.warn(TAG + "failed to restore test spot " + pos, ex);
                }
            }
            check("SANITY 4: " + family + " place/read-back/restore round-trip", ok, detail);
        }
    }

    /**
     * SANITY 5: the cutter-recipe OUTPUT catalog — the exact pieces the Table will
     * produce (D4 "try those first"). Every unique output item must resolve to a
     * registered DO block with an item form; anything else is an honest gap for
     * Stage 4's per-piece replacement list.
     */
    private void checkCutterOutputCatalog(final ServerLevel level) {
        final List<IGenericRecipe> recipes = ModCraftingTypes.ARCHITECTS_CUTTER.get()
                .findRecipes(level.getServer().getRecipeManager(), level);
        final Map<Item, String> outputs = new LinkedHashMap<>();
        for (final IGenericRecipe recipe : recipes) {
            final ItemStack output = recipe.getPrimaryOutput();
            if (!output.isEmpty()) {
                outputs.putIfAbsent(output.getItem(), String.valueOf(recipe.getRecipeId()));
            }
        }
        int blockOk = 0;
        int gap = 0;
        final List<String> gaps = new ArrayList<>();
        for (final Map.Entry<Item, String> e : outputs.entrySet()) {
            final Item item = e.getKey();
            final ResourceLocation itemKey = BuiltInRegistries.ITEM.getKey(item);
            if (item instanceof final BlockItem blockItem) {
                final Block block = blockItem.getBlock();
                final ResourceLocation blockKey = BuiltInRegistries.BLOCK.getKey(block);
                if (blockKey != null && "domum_ornamentum".equals(blockKey.getNamespace())
                        && BuiltInRegistries.ITEM.getKey(block.asItem()) != null) {
                    blockOk++;
                    continue;
                }
            }
            gap++;
            gaps.add((itemKey == null ? "<unregistered>" : itemKey) + " (e.g. " + e.getValue() + ")");
        }
        check("SANITY 5: cutter outputs are registered DO blocks", gap == 0 && blockOk > 0,
                "unique outputs=" + outputs.size() + ", DO-block-resolved=" + blockOk
                        + ", gaps=" + gap + (gaps.isEmpty() ? "" : ", gap list=" + gaps));
        if (gap > 0) {
            warn("SANITY 5: " + gap + " cutter output(s) do NOT resolve to registered DO blocks — "
                    + "these are honest gaps for Stage 4's per-piece replacement list (D4): " + gaps);
        }
    }

    // ---- report ----

    private void check(final String name, final boolean ok, final String detail) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        results.add((ok ? "PASS" : "FAIL") + " | " + name + " | " + detail);
        LOGGER.info(TAG + (ok ? "PASS" : "FAIL") + " | " + name + " | " + detail);
    }

    private void warn(final String message) {
        LOGGER.warn(TAG + message);
    }

    private void fail(final String name) {
        failed++;
        results.add("FAIL | " + name);
        LOGGER.error(TAG + name);
    }

    private void report() {
        LOGGER.info(TAG + "---------------------------------------------");
        for (final String line : results) {
            LOGGER.info(TAG + line);
        }
        LOGGER.info(TAG + "DO BLOCK SANITY: " + (failed == 0 ? "PASS" : "FAIL")
                + " (" + passed + "/" + (passed + failed) + " checks passed)");
        LOGGER.info(TAG + "note: server-side only — client rendering bugs need the dev client "
                + "(kill criterion 6). Gaps found above feed Stage 4's per-piece replacement list.");
        LOGGER.info(TAG + "=== Phase 3B Stage 0 DO block sanity complete ===");
    }

    private ATLCDOBlockSanityLab() {
    }
}
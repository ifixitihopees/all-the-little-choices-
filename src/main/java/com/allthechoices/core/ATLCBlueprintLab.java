package com.allthechoices.core;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

import com.allthechoices.core.compat.ATLCStructurePackBootstrap;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.blueprints.v1.BlueprintUtil;
import com.ldtteam.structurize.storage.StructurePacks;

/**
 * Spike A prototype lab (bible doc 13): proves the runtime-blueprint chain end to end
 * using ONLY public Structurize APIs (DEC-013: no mixins/ATs/invasive reflection).
 *
 * Chain under test:
 *   1. Synthesize a Blueprint in memory via the public 9-arg constructor
 *   2. Serialize with the public BlueprintUtil.writeToStream (compressed NBT = .blueprint format)
 *   3. Write it into a local structure pack at <gamedir>/blueprints/atlc_gen/
 *   4. Register via the public StructurePacks.discoverPackAtPath
 *   5. Read back via the public StructurePacks.getBlueprint
 *   6. Compare size/palette/structure contents and log PASS/FAIL
 *
 * Also logs whether the jar-bundled pack (atlc_proto) was auto-discovered, which
 * validates the in-jar pack layout convention (resources/blueprints/<pack>/pack.json)
 * on the first dev run.
 *
 * Dev-only: runs at server start when config blueprintLab=true; every failure is
 * logged, never fatal. See 13_P0_SPIKE_RESULTS.md for the traced API chain.
 */
public final class ATLCBlueprintLab {
    public static final String GENERATED_PACK = "atlc_gen";
    public static final String BUNDLED_PACK = "atlc_proto";
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final short SIZE = 5;
    // Palette indices (structure[y][z][x] stores these)
    private static final short IDX_AIR = 0;
    private static final short IDX_OAK = 1;
    private static final short IDX_COBBLE = 2;

    private ATLCBlueprintLab() {}

    public static void runRoundTrip(ServerLevel level) {
        LOGGER.info("[ATLC Blueprint Lab] === Spike A round-trip start ===");
        try {
            // 0) Jar-bundled pack auto-discovery check (validates resources/blueprints layout)
            LOGGER.info("[ATLC Blueprint Lab] jar-bundled pack '{}' auto-discovered: {}",
                    BUNDLED_PACK, StructurePacks.getStructurePack(BUNDLED_PACK) != null ? "YES" : "no");

            // 1) Synthesize a 5x5x5 test hut entirely in memory
            final List<BlockState> palette = new ArrayList<>();
            palette.add(Blocks.AIR.defaultBlockState());          // 0 - canonical createBlueprint pattern
            palette.add(Blocks.OAK_PLANKS.defaultBlockState());   // 1
            palette.add(Blocks.COBBLESTONE.defaultBlockState());  // 2

            final short[][][] structure = new short[SIZE][SIZE][SIZE]; // [y][z][x]
            for (int y = 0; y < SIZE; y++) {
                for (int z = 0; z < SIZE; z++) {
                    for (int x = 0; x < SIZE; x++) {
                        structure[y][z][x] = synthesizeCell(x, y, z);
                    }
                }
            }

            final Blueprint bp = new Blueprint(SIZE, SIZE, SIZE, (short) palette.size(), palette,
                    structure, new CompoundTag[0], List.of(ATLCCore.MODID), level.registryAccess());
            // The 9-arg ctor leaves `entities` null and the NBT writer streams it -> set empty
            // (BlueprintUtil.createBlueprint does exactly the same after constructing).
            bp.setEntities(new CompoundTag[0]);
            bp.setName("atlc_testhut");

            // 2) Write pack.json + structures/testhut.blueprint into <gamedir>/blueprints/atlc_gen/
            final Path packRoot = FMLPaths.GAMEDIR.get().resolve("blueprints").resolve(GENERATED_PACK);
            final Path structuresDir = packRoot.resolve("structures");
            Files.createDirectories(structuresDir);
            Files.writeString(packRoot.resolve("pack.json"), packJson());
            final Path bpFile = structuresDir.resolve("testhut.blueprint");
            try (OutputStream os = Files.newOutputStream(bpFile)) {
                BlueprintUtil.writeToStream(os, bp);
            }
            LOGGER.info("[ATLC Blueprint Lab] wrote {} ({} bytes)", bpFile.toAbsolutePath(), Files.size(bpFile));

            // 3) Register through the public discovery API
            final List<String> modIds = new ArrayList<>();
            ModList.get().getMods().forEach(m -> modIds.add(m.getModId()));
            try {
                // 5-arg overload is what the published 1.0.837 jar offers (owner = source name)
                StructurePacks.discoverPackAtPath(packRoot, false, modIds, false, "ATLC");
            } catch (Throwable t) {
                // Second+ runs: the game-dir scan already registered this pack at server start.
                LOGGER.warn("[ATLC Blueprint Lab] discoverPackAtPath threw (pack likely already registered): {}", t.toString());
            }

            // 4) Read it back through the pack system
            // Single-player fix: fire Structurize's server-side pack loader if never started
            // (integrated servers miss the dedicated-server-only trigger), else the blocking
            // read below waits forever on the server thread and freezes world load.
            ATLCStructurePackBootstrap.ensureServerPackLoading();
            Blueprint read = null;
            try {
                read = StructurePacks.getBlueprint(GENERATED_PACK, "structures/testhut.blueprint", level.registryAccess());
            } catch (Throwable t) {
                LOGGER.error("[ATLC Blueprint Lab] getBlueprint threw", t);
            }

            // 5) Verify
            final List<String> failures = new ArrayList<>();
            if (read == null) {
                failures.add("getBlueprint returned null (pack not registered or file unreadable)");
            } else {
                // NOTE: getSizeX()/getSizeZ() return int in the published jar (getSizeY() returns short);
                // cast to match the writer's own convention (see BlueprintUtil.writeBlueprintToNBT).
                check(failures, "sizeX", SIZE, (short) read.getSizeX());
                check(failures, "sizeY", SIZE, read.getSizeY());
                check(failures, "sizeZ", SIZE, (short) read.getSizeZ());
                check(failures, "paletteSize", (short) palette.size(), read.getPalleteSize());
                // Full-structure comparison: every cell of the read-back blueprint must equal
                // the synthesized source. Proves the write->pack->read round-trip is lossless
                // (the earlier hand-picked-cell checks had scrambled y/z/x args and gave false
                // negatives even though serialization was correct).
                final short[][][] got = read.getStructure();
                int mismatches = 0;
                for (int y = 0; y < SIZE && mismatches < 5; y++)
                    for (int z = 0; z < SIZE && mismatches < 5; z++)
                        for (int x = 0; x < SIZE && mismatches < 5; x++) {
                            final short expected = synthesizeCell(x, y, z);
                            if (got[y][z][x] != expected) {
                                mismatches++;
                                failures.add("cell (x=" + x + ",y=" + y + ",z=" + z + "): expected palette idx "
                                        + expected + " got " + got[y][z][x]);
                            }
                        }
            }

            if (failures.isEmpty()) {
                LOGGER.info("[ATLC Blueprint Lab] ROUND-TRIP: PASS — synthesized blueprint survived write -> pack -> read-back ({} bytes)", Files.size(bpFile));
            } else {
                LOGGER.error("[ATLC Blueprint Lab] ROUND-TRIP: FAIL — {}", failures);
            }
        } catch (Throwable t) {
            LOGGER.error("[ATLC Blueprint Lab] ROUND-TRIP: CRASHED (dev-env issue, not fatal)", t);
        }
        LOGGER.info("[ATLC Blueprint Lab] === Spike A round-trip end ===");
    }

    /** 5x5x5 test hut: cobble floor, oak walls with a 1-wide 2-tall door on z=0, oak roof. */
    private static short synthesizeCell(int x, int y, int z) {
        if (y == 0) return IDX_COBBLE;                       // floor
        if (y == SIZE - 1) return IDX_OAK;                   // roof
        final boolean perimeter = (x == 0 || x == SIZE - 1 || z == 0 || z == SIZE - 1);
        if (!perimeter) return IDX_AIR;                      // hollow interior
        final boolean door = (z == 0 && x == 2 && y <= 2);   // door hole on front face
        return door ? IDX_AIR : IDX_OAK;
    }

    private static void check(List<String> failures, String what, short expected, short actual) {
        if (expected != actual) failures.add(what + ": expected " + expected + " got " + actual);
    }

    private static String packJson() {
        // Schema verified against StructurePackMeta (doc 13): name/icon/authors/desc/mods/version/pack-format.
        // "name" is the registry key (packMetas.put(pack.getName(), ...)) -> keep it equal to the folder name.
        return """
                {
                  "name": "atlc_gen",
                  "icon": "atlc_core:text/block/prototype_icon",
                  "authors": ["ATLC Team"],
                  "desc": "Runtime-generated pack written by ATLCBlueprintLab (Spike A prototype, bible doc 13).",
                  "mods": ["atlc_core"],
                  "version": 1.0,
                  "pack-format": 1
                }
                """;
    }
}

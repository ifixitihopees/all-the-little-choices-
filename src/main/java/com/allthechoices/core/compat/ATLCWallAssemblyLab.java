package com.allthechoices.core.compat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;

import com.allthechoices.core.ATLCCore;
import com.allthechoices.core.building.ATLCCompositeBlocks;
import com.allthechoices.core.building.ATLCCompositeWall;
import com.allthechoices.core.building.ATLCCompositeWallBE;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCRoomInstance;
import com.allthechoices.core.wall.ATLCWallRead;
import com.allthechoices.core.wall.ATLCWallReaderRegistry;
import com.allthechoices.core.wall.CompositeWallShapeReader;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.blueprints.v1.BlueprintUtil;
import com.ldtteam.structurize.placement.BlockPlacementResult;
import com.ldtteam.structurize.placement.StructurePhasePlacementResult;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.CreativeStructureHandler;
import com.ldtteam.structurize.storage.StructurePacks;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Phase 3D Stage 2 — physical layered blueprint (data → world)
 * (docs/07_PHASE_SPECS/phase3d_layered_wall_assembly.md Stage 2, kill 2).
 *
 * <p>Why this exists: Stage 0b proved ATLC's composite wall block + BE layer stack is
 * physically persistent; Stage 1 proved the expandable reader turns that world state
 * back into data exactly. Stage 2 closes the FULL loop: an AUTHORED multi-layer wall
 * assembly (the committed resource
 * {@code data/atlc_core/wall_assemblies/stage2_sample.json} — the physical-authoring
 * mirror of the Python generator's {@code wall_assemblies} output, with catalog
 * material ids) is synthesized into a blueprint, placed through the SAME
 * blueprint → {@code StructurePlacer} pipeline the builder AI uses, stamped per cell,
 * and then SCANNED BACK by the Stage 1 reader. Kill 2: each placed segment's scanned
 * layer stack (material ids + thicknesses + ORDER) must equal the authored assembly
 * exactly, and the reader's R/U must equal the {@code ATLCRoomInstance} data model
 * bit-for-bit (|Δ| &lt; 1e-9) — end-to-end authored-data → world → reader.
 *
 * <p>What it proves:
 * <ol>
 *   <li>a 16×3×1 blueprint holding THREE authored wall segments (modern insulated
 *       3-layer / renaissance brick 2-layer / medieval mud 1-layer, separated by
 *       2-block air gaps) synthesizes in memory, survives the write → structure-pack
 *       → read-back round trip losslessly, and places through the builder pipeline
 *       with world == blueprint (36 non-air cells) and zero orphans,</li>
 *   <li>every cell of segment i carries a {@link ATLCCompositeWallBE} stamped with
 *       assembly i's authored layer stack (integrity 1.0, batch quality 1.0 — clean
 *       equality; field fidelity was already proven in Stage 0b run 2),</li>
 *   <li>KILL 2: {@link ATLCWallReaderRegistry#read} on each segment returns the
 *       authored stack EXACTLY — shape "composite", material ids + thicknesses +
 *       order, totalThickness == Σ, per-layer integrity parallel — and R/U equal the
 *       data model bit-exactly; the resource's {@code computed} block is logged as a
 *       loose cross-check (never trusted),</li>
 *   <li>on a dedicated server the whole chain survives save/load: run 1 places +
 *       stamps + verifies + halts; run 2 (fresh JVM) re-reads the persisted pack,
 *       re-verifies world == blueprint, BE stacks field-by-field, AND re-runs the
 *       kill-2 reader verification against the data model — the authored design is
 *       still standing, still readable, still exact after a full server stop.</li>
 * </ol>
 *
 * <p>The save/load proof is headless-only (dedicated server): run 1 halts via
 * {@code halt(false)} → graceful "Saving worlds" → chunks + BE NBT flushed to disk.
 * On an integrated server the lab still synthesizes + places + stamps + verifies but
 * skips the marker/halt and logs that the save/load proof is headless-only.
 *
 * <p>Dev-only: gated by {@code Config.WALL_ASSEMBLY_LAB}, run from
 * {@code ATLCCore.onServerStartedWallAssemblyLab}. Needs only Structurize (the lab
 * lives in {@code core.compat} and imports Structurize classes; the wall package
 * stays vanilla + ATLC). Guard is {@code ModList.get().isLoaded("structurize")} —
 * class-loaded only inside the guard (DEC-050). NOTE: run 1 halts the dedicated
 * server, so only ONE halting lab may be enabled at a time (the wall-reader lab and
 * the spikes must be disabled in runs/server/config/atlc_core-common.toml before
 * running).
 *
 * <p>Layout (base = site center (cx, groundY+1, cz)): one flat wall row along X,
 * 16 wide × 3 tall × 1 composite-cell thick. Segment 0 (modern_insulated) at
 * x[0..3], 2-block gap, segment 1 (renaissance_brick) at x[6..9], 2-block gap,
 * segment 2 (medieval_mud) at x[12..15]. Each segment is 4 wide × 3 tall = 12
 * composite cells; 36 non-air cells total. The row-of-segments showcase keeps the
 * layer-order proof per-segment (kill 2 is explicitly per-segment); a full building
 * shell arrangement is a later extension (the data model keeps per-segment positions).
 */
public final class ATLCWallAssemblyLab {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC WallAssembly]";

    /** The authored resource (catalog ids, DEC-054 roles, generator-shaped). */
    private static final String RESOURCE_PATH = "data/atlc_core/wall_assemblies/stage2_sample.json";

    // --- geometry: three 4x3 segments in a row, 2-block air gaps -------------------
    // Thickness is carried by the BE layer stack, NOT by z-slices: every cell is one
    // composite-wall block whose BE holds that segment's authored layer stack.
    private static final int SEGMENT_W = 4;
    private static final int SEGMENT_GAP = 2;
    /** Start x of each segment (index == assembly index in the resource). */
    private static final int[] SEGMENT_START_X = { 0, SEGMENT_W + SEGMENT_GAP, 2 * (SEGMENT_W + SEGMENT_GAP) };
    private static final int SIZE_X = SEGMENT_START_X.length * (SEGMENT_W + SEGMENT_GAP) - SEGMENT_GAP; // 16
    private static final int SIZE_Y = 3;
    private static final int SIZE_Z = 1;

    // Palette indices (structure[y][z][x] stores these; palette list order defines them).
    private static final short IDX_AIR = 0;
    private static final short IDX_COMPOSITE = 1;

    // Every segment cell is composite => 3 segments * 4 wide * 3 tall = 36 non-air cells.
    private static final int NON_AIR_CELLS = SEGMENT_START_X.length * SEGMENT_W * SIZE_Y;

    // --- pack / marker identity ----------------------------------------------------
    private static final String PACK_NAME = "atlc_wall_assembly_stage2";
    private static final String STRUCTURE_PATH = "structures/wall_assembly_stage2.blueprint";
    /** Lives in the WORLD dir, so it dies with runs/server/world/ (fresh world => PLACE). */
    private static final String MARKER_NAME = "atlc_wall_assembly_run1.marker";

    // --- fixed lab site (growth 200, bridge 500, table 700, thick-wall 900,
    //     composite 1000, wall-reader 1100) ------------------------------------------
    private static final int SITE_X = 1200;
    private static final int SITE_Z = 1200;
    private static final int SITE_MAX_RADIUS = 16;
    private static final int HEADROOM = 12;
    /** Flatten margin around the footprint (blocks). */
    private static final int PAD_MARGIN = 2;

    // Remembered by runPlaceMode/runReloadMode so /atlc_wall can teleport the viewer to
    // wherever the walls actually ended up (findDrySite may nudge the site off SITE_X/SITE_Z).
    private static BlockPos lastSiteCenter;

    /** Room fixture for the data-model comparison (any valid type works — only walls matter). */
    private static final String FIXTURE_ROOM = "atlc:bedroom";

    // --- report plumbing (house style, mirrors ATLCCompositeWallSpikeLab) ----------
    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    private ATLCWallAssemblyLab() {
    }

    public static void run(final ServerLevel level) {
        new ATLCWallAssemblyLab().runInternal(level);
    }

    private void runInternal(final ServerLevel level) {
        final Path marker = markerPath(level);
        if (marker != null && Files.exists(marker)) {
            runReloadMode(level, marker);
        } else {
            runPlaceMode(level);
        }
    }

    // =============================================================================
    // RUN 1 — PLACE mode (fresh world, marker absent)
    // =============================================================================

    private void runPlaceMode(final ServerLevel level) {
        LOGGER.info(TAG + "=== RUN 1 (place): fresh world, synthesizing + placing the authored wall assemblies ===");
        try {
            // 0) Load the authored resource + catalogs (the reader needs the catalog ids).
            final Stage2Resource resource = loadResource();
            if (resource.assemblies().size() != SEGMENT_START_X.length) {
                fail("resource has " + resource.assemblies().size() + " assemblies, expected "
                        + SEGMENT_START_X.length + " (one per segment)");
                reportPlace(false, false);
                return;
            }
            final ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            final ATLCWallReaderRegistry registry = ATLCWallReaderRegistry.withDefaults(catalogs);
            LOGGER.info(TAG + " loaded resource '{}' ({} assemblies) from {}", resource.name(),
                    resource.assemblies().size(), RESOURCE_PATH);
            for (int i = 0; i < resource.assemblies().size(); i++) {
                LOGGER.info(TAG + " segment {} => assembly '{}': {}", i,
                        resource.assemblies().get(i).wallId(),
                        describeLayers(resource.assemblies().get(i)));
            }

            // 1) Synthesize the blueprint entirely in memory: composite cells exactly
            //    where a segment lives, air everywhere else.
            final List<BlockState> palette = List.of(
                    Blocks.AIR.defaultBlockState(),
                    ATLCCompositeBlocks.COMPOSITE_WALL.get().defaultBlockState());
            final short[][][] structure = new short[SIZE_Y][SIZE_Z][SIZE_X]; // [y][z][x]
            for (int y = 0; y < SIZE_Y; y++) {
                for (int z = 0; z < SIZE_Z; z++) {
                    for (int x = 0; x < SIZE_X; x++) {
                        structure[y][z][x] = synthesizeCell(x, y, z);
                    }
                }
            }
            final Blueprint synthesized = new Blueprint((short) SIZE_X, (short) SIZE_Y, (short) SIZE_Z,
                    (short) palette.size(), palette, structure, new CompoundTag[0],
                    List.of(ATLCCore.MODID), level.registryAccess());
            synthesized.setEntities(new CompoundTag[0]);
            synthesized.setName(PACK_NAME);

            // 2) Write pack.json + the .blueprint into <gamedir>/blueprints/atlc_wall_assembly_stage2/.
            final Path packRoot = FMLPaths.GAMEDIR.get().resolve("blueprints").resolve(PACK_NAME);
            final Path structuresDir = packRoot.resolve("structures");
            Files.createDirectories(structuresDir);
            Files.writeString(packRoot.resolve("pack.json"), packJson());
            final Path bpFile = structuresDir.resolve("wall_assembly_stage2.blueprint");
            try (OutputStream os = Files.newOutputStream(bpFile)) {
                BlueprintUtil.writeToStream(os, synthesized);
            }
            LOGGER.info(TAG + " wrote {} ({} bytes)", bpFile.toAbsolutePath(), Files.size(bpFile));
            check("pack file written", Files.exists(bpFile), bpFile.toAbsolutePath().toString());

            // 3) Register through the public discovery API (re-run-safe: a 2nd+ run on the
            //    same gamedir already registered it at server start, so the throw is expected).
            final List<String> modIds = new ArrayList<>();
            ModList.get().getMods().forEach(m -> modIds.add(m.getModId()));
            try {
                StructurePacks.discoverPackAtPath(packRoot, false, modIds, false, "ATLC");
            } catch (Throwable t) {
                LOGGER.warn(TAG + " discoverPackAtPath threw (pack likely already registered): {}", t.toString());
            }

            // 4) Read it back through the pack system and verify the round trip is lossless.
            //    DEC-048: fire the server-side pack loader first or the blocking read can
            //    wait forever on an integrated server.
            ATLCStructurePackBootstrap.ensureServerPackLoading();
            final Blueprint read = readBack(level);
            if (read == null) {
                fail("read-back getBlueprint returned null (pack not registered or file unreadable)");
                reportPlace(false, false);
                return;
            }
            read.setRotationMirror(RotationMirror.NONE, level);
            verifyRoundTrip(read, palette);

            if (failed > 0) {
                LOGGER.error(TAG + " round-trip FAILED — not placing (self-heals on a re-run)");
                reportPlace(false, false);
                return;
            }

            // 5) Resolve a dry site + flatten the pad. Footprint world-space bounds are
            //    center - anchorLocal .. center - anchorLocal + (SIZE - 1) (toWorld's own
            //    mapping), so the site scan/pad must derive from anchorLocal — NOT
            //    SIZE/2 integer division (wrong for odd sizes).
            final BlockPos anchorLocal = read.getPrimaryBlockOffset();
            final BlockPos center = findDrySiteAndFlatten(level, anchorLocal);
            if (center == null) {
                fail("no usable dry site near (" + SITE_X + "," + SITE_Z + ")");
                reportPlace(false, false);
                return;
            }
            final int groundY = center.getY() - 1;
            lastSiteCenter = center;
            LOGGER.info(TAG + " site resolved: center {} groundY={} anchorLocal={} (footprint world x[{}..{}] z[{}..{}] y[{}..{}])",
                    center.toShortString(), groundY, anchorLocal.toShortString(),
                    center.getX() - anchorLocal.getX(), center.getX() - anchorLocal.getX() + SIZE_X - 1,
                    center.getZ() - anchorLocal.getZ(), center.getZ() - anchorLocal.getZ() + SIZE_Z - 1,
                    groundY + 1, groundY + SIZE_Y);

            // 6) Place with the engine's creative placer (same classes as the builder AI).
            final CreativeStructureHandler handler =
                    new CreativeStructureHandler(level, center, read, RotationMirror.NONE, false);
            final StructurePlacer placer = new StructurePlacer(handler, "default");
            final int steps = placeWall(level, placer);
            LOGGER.info(TAG + " placed in {} placer steps", steps);

            // 7) Verify: world == blueprint, no orphans.
            verifyWorld(level, read, center, anchorLocal);
            verifyNoOrphans(level, read, center, anchorLocal);

            // 8) BE probe + stamp: count auto-minted vs explicitly minted, then stamp
            //    each cell's BE with ITS segment's authored layer stack.
            stampAndVerifyLayers(level, resource, center, anchorLocal);

            // 9) KILL 2: scan each segment back through the Stage 1 reader and verify
            //    the scanned stack == the authored assembly exactly, R/U == data model.
            verifyKill2(level, resource, registry, center, anchorLocal);

            final boolean allPass = failed == 0;
            if (allPass) {
                // 10) Marker (world dir) remembering the exact site, then maybe halt.
                writeMarker(level, center.getX(), center.getZ(), groundY);
                final boolean dedicated = level.getServer() != null && level.getServer().isDedicatedServer();
                reportPlace(true, dedicated);
                if (dedicated) {
                    LOGGER.info(TAG + " halting the dedicated server now so run 2 can prove the save/load "
                            + "(graceful stop => 'Saving worlds' => chunks + BE NBT flushed to disk)");
                    level.getServer().halt(false);
                }
            } else {
                reportPlace(false, false);
                LOGGER.error(TAG + " RUN 1 FAIL — no marker written, no halt (self-heals on a re-run)");
            }
        } catch (Throwable t) {
            LOGGER.error(TAG + " RUN 1 CRASHED (dev-env issue, not fatal)", t);
            reportPlace(false, false);
        }
    }

    // =============================================================================
    // RUN 2 — RELOAD mode (same world, marker present): the actual save/load proof
    // =============================================================================

    private void runReloadMode(final ServerLevel level, final Path marker) {
        LOGGER.info(TAG + "=== RUN 2 (save/load): fresh JVM, verifying the authored walls + BE layer NBT survived save/load ===");
        try {
            // The marker remembers where run 1 built the wall (findDrySite may have moved
            // the site off the fixed (1200,1200) coordinate, so we read it back rather than
            // re-deriving it).
            final String content = Files.readString(marker).trim();
            final String[] parts = content.split(",");
            if (parts.length != 3) {
                fail("marker content unparseable (expected 'cx,cz,groundY'): " + content);
                reportReload(false);
                return;
            }
            final int cx = Integer.parseInt(parts[0]);
            final int cz = Integer.parseInt(parts[1]);
            final int groundY = Integer.parseInt(parts[2]);
            final BlockPos center = new BlockPos(cx, groundY + 1, cz);
            lastSiteCenter = center;
            LOGGER.info(TAG + " marker says site center {} groundY={} (marker: {})",
                    center.toShortString(), groundY, content);

            // Load the chunks covering the wall region before reading blocks/BEs back.
            final BlockPos anchorLocal = referenceAnchor(level);
            if (anchorLocal == null) {
                reportReload(false);
                return;
            }
            loadRegion(level, center, anchorLocal);

            // The wall region must still equal the reference, cell for cell. THIS is the
            // block half of the proof: a fresh JVM read these chunks off disk.
            final Blueprint reference = referenceBlueprint(level);
            verifyWorld(level, reference, center, anchorLocal);
            verifyNoOrphans(level, reference, center, anchorLocal);

            // The BE half of the proof: every cell must carry a composite-wall BE whose
            // layer stack survived NBT round-trip EXACTLY (field-by-field compare).
            final Stage2Resource resource = loadResource();
            verifyLayersSurvived(level, resource, center, anchorLocal);

            // The KILL-2 half: re-run the reader verification against the data model —
            // the authored design is still standing, still readable, still exact.
            final ATLCCatalogs catalogs = ATLCCatalogs.loadFromJar();
            final ATLCWallReaderRegistry registry = ATLCWallReaderRegistry.withDefaults(catalogs);
            verifyKill2(level, resource, registry, center, anchorLocal);

            reportReload(failed == 0);
            // No halt, no re-place — run 2 is read-only verification.
        } catch (Throwable t) {
            LOGGER.error(TAG + " RUN 2 CRASHED", t);
            reportReload(false);
        }
    }

    /** Reference anchor for run 2: the persisted pack's primary block offset (same pack => identical). */
    private BlockPos referenceAnchor(final ServerLevel level) {
        final Blueprint reference = referenceBlueprint(level);
        return reference == null ? null : reference.getPrimaryBlockOffset();
    }

    /** Reference blueprint for run 2: re-read the persisted pack (no placement, just data). */
    private Blueprint referenceBlueprint(final ServerLevel level) {
        ATLCStructurePackBootstrap.ensureServerPackLoading();
        final Blueprint read = readBack(level);
        if (read == null) {
            fail("run 2 could not re-read the persisted pack " + PACK_NAME + "/" + STRUCTURE_PATH);
            return null;
        }
        read.setRotationMirror(RotationMirror.NONE, level);
        return read;
    }

    // =============================================================================
    // authored resource (Gson, jar resource — mirrors ATLCCatalogs' load pattern)
    // =============================================================================

    /** One authored layer: catalog material id + thickness + DEC-054 role + k (log-only). */
    record Stage2Layer(String material, int thickness, String role, double thermalConductivity, boolean structural) {
    }

    /** The resource's computed block — a CROSS-CHECK ONLY (logs, never trusted). */
    record Stage2Computed(double totalThickness, double rValue, double uValue, double insulationQuality) {
    }

    /** One authored wall assembly: id + era + ordered layer stack (outside -> inside). */
    record Stage2Assembly(String wallId, String era, List<Stage2Layer> layers, Stage2Computed computed) {
    }

    /** The whole committed resource. */
    record Stage2Resource(int schemaVersion, String name, List<Stage2Assembly> assemblies) {
    }

    /** Load + parse the authored resource from the jar. Readable error naming the file. */
    private static Stage2Resource loadResource() {
        try (InputStream in = ATLCWallAssemblyLab.class.getClassLoader().getResourceAsStream(RESOURCE_PATH)) {
            if (in == null) {
                throw new IllegalStateException("resource missing from jar: " + RESOURCE_PATH);
            }
            final JsonObject root =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            final int version = root.has("schema_version") ? root.get("schema_version").getAsInt() : 1;
            final String name = root.has("name") ? root.get("name").getAsString() : RESOURCE_PATH;
            final JsonArray arr = root.getAsJsonArray("assemblies");
            if (arr == null) {
                throw new IllegalStateException("resource " + RESOURCE_PATH + " has no 'assemblies' array");
            }
            final List<Stage2Assembly> assemblies = new ArrayList<>();
            for (final JsonElement e : arr) {
                final JsonObject obj = e.getAsJsonObject();
                final String wallId = require(obj, "wall_id", "assembly").getAsString();
                final String era = obj.has("era") ? obj.get("era").getAsString() : "";
                final JsonArray layersArr = obj.getAsJsonArray("layers");
                if (layersArr == null || layersArr.size() == 0) {
                    throw new IllegalStateException("assembly '" + wallId + "' has no 'layers' array");
                }
                final List<Stage2Layer> layers = new ArrayList<>();
                for (final JsonElement le : layersArr) {
                    final JsonObject lo = le.getAsJsonObject();
                    layers.add(new Stage2Layer(
                            require(lo, "material", "layer of '" + wallId + "'").getAsString(),
                            require(lo, "thickness", "layer of '" + wallId + "'").getAsInt(),
                            lo.has("role") ? lo.get("role").getAsString() : "",
                            lo.has("thermal_conductivity") ? lo.get("thermal_conductivity").getAsDouble() : 0.0,
                            lo.has("structural") && lo.get("structural").getAsBoolean()));
                }
                Stage2Computed computed = null;
                if (obj.has("computed")) {
                    final JsonObject c = obj.getAsJsonObject("computed");
                    computed = new Stage2Computed(
                            c.get("total_thickness").getAsDouble(),
                            c.get("r_value").getAsDouble(),
                            c.get("u_value").getAsDouble(),
                            c.get("insulation_quality").getAsDouble());
                }
                assemblies.add(new Stage2Assembly(wallId, era, List.copyOf(layers), computed));
            }
            return new Stage2Resource(version, name, List.copyOf(assemblies));
        } catch (IOException ex) {
            throw new IllegalStateException("failed reading resource " + RESOURCE_PATH, ex);
        }
    }

    private static JsonElement require(final JsonObject obj, final String key, final String context) {
        final JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) {
            throw new IllegalStateException(context + " missing required field '" + key + "'");
        }
        return el;
    }

    /** The BE layer stack for one authored assembly (integrity 1.0, batch 1.0 — clean equality). */
    private static List<ATLCCompositeWallBE.Layer> beLayersFor(final Stage2Assembly assembly) {
        final List<ATLCCompositeWallBE.Layer> layers = new ArrayList<>(assembly.layers().size());
        for (final Stage2Layer layer : assembly.layers()) {
            layers.add(new ATLCCompositeWallBE.Layer(layer.material(), layer.thickness(), 1.0f, 1.0f));
        }
        return List.copyOf(layers);
    }

    /** Human-readable layer list for logs: material xthickness(role) | ... */
    private static String describeLayers(final Stage2Assembly assembly) {
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < assembly.layers().size(); i++) {
            if (i > 0) {
                sb.append(" | ");
            }
            final Stage2Layer layer = assembly.layers().get(i);
            sb.append(layer.material()).append(" x").append(layer.thickness())
                    .append("(").append(layer.role()).append(")");
        }
        return sb.toString();
    }

    // =============================================================================
    // synthesis + round-trip verification
    // =============================================================================

    /**
     * Deterministic pure function: which palette index sits at local (x,y,z). Composite
     * exactly where a segment lives, air in the gaps — the thickness is carried by the
     * BE layer stack, not by z-slices.
     */
    private static short synthesizeCell(final int x, final int y, final int z) {
        return segmentOf(x) >= 0 ? IDX_COMPOSITE : IDX_AIR;
    }

    /** Which assembly index owns local x (-1 = air gap). */
    private static int segmentOf(final int x) {
        for (int i = 0; i < SEGMENT_START_X.length; i++) {
            if (x >= SEGMENT_START_X[i] && x < SEGMENT_START_X[i] + SEGMENT_W) {
                return i;
            }
        }
        return -1;
    }

    private static List<BlockState> expectedPalette() {
        return List.of(
                Blocks.AIR.defaultBlockState(),
                ATLCCompositeBlocks.COMPOSITE_WALL.get().defaultBlockState());
    }

    private Blueprint readBack(final ServerLevel level) {
        try {
            return StructurePacks.getBlueprint(PACK_NAME, STRUCTURE_PATH, level.registryAccess());
        } catch (Throwable t) {
            LOGGER.error(TAG + " getBlueprint threw", t);
            return null;
        }
    }

    /** Verify the read-back blueprint equals the synthesis: size, palette, every cell. */
    private void verifyRoundTrip(final Blueprint read, final List<BlockState> palette) {
        check("sizeX == " + SIZE_X, read.getSizeX() == SIZE_X, "got " + read.getSizeX());
        check("sizeY == " + SIZE_Y, read.getSizeY() == SIZE_Y, "got " + read.getSizeY());
        check("sizeZ == " + SIZE_Z, read.getSizeZ() == SIZE_Z, "got " + read.getSizeZ());
        check("paletteSize == " + palette.size(), read.getPalleteSize() == (short) palette.size(),
                "got " + read.getPalleteSize());
        final BlockState[] gotPalette = read.getPalette();
        boolean paletteOk = gotPalette != null && gotPalette.length == palette.size();
        if (paletteOk) {
            for (int i = 0; i < palette.size(); i++) {
                if (!gotPalette[i].is(palette.get(i).getBlock())) {
                    paletteOk = false;
                    break;
                }
            }
        }
        check("palette blocks == [air, atlc composite wall]", paletteOk,
                gotPalette == null ? "null" : (gotPalette.length + " entries"));
        // Full-structure comparison: every cell must equal the synthesis (lossless round trip).
        final short[][][] got = read.getStructure();
        int mismatches = 0;
        for (int y = 0; y < SIZE_Y; y++) {
            for (int z = 0; z < SIZE_Z; z++) {
                for (int x = 0; x < SIZE_X; x++) {
                    if (got[y][z][x] != synthesizeCell(x, y, z)) {
                        mismatches++;
                        if (mismatches <= 5) {
                            LOGGER.error(TAG + " cell (x={},y={},z={}): expected idx {} got {}",
                                    x, y, z, synthesizeCell(x, y, z), got[y][z][x]);
                        }
                    }
                }
            }
        }
        check("structure == synthesis (all " + (SIZE_X * SIZE_Y * SIZE_Z) + " cells)", mismatches == 0,
                mismatches + " mismatches");
    }

    // =============================================================================
    // placement
    // =============================================================================

    /** Drive the creative placer to completion; returns the number of executeStructureStep calls. */
    private static int placeWall(final ServerLevel level, final StructurePlacer placer) {
        // NULL_POS sentinel (-1,-1,-1), NOT BlockPos.ZERO: executeStructureStep
        // unconditionally setProgressPos(progress), and the blueprint iterator seeds
        // itself from NULL_POS on its first call. Starting at ZERO makes it advance
        // (0,0,0)->(1,0,0) so cell (0,0,0) is NEVER visited/placed (bytecode-proven
        // against structurize-1.0.837; Stage 0 run 1's single miss was exactly local (0,0,0)).
        BlockPos progress = new BlockPos(-1, -1, -1);
        int steps = 0;
        BlockPlacementResult.Result result;
        do {
            final StructurePhasePlacementResult res = placer.executeStructureStep(level, null, progress,
                    StructurePlacer.Operation.BLOCK_PLACEMENT,
                    () -> placer.getIterator().increment((info, pos, handler) -> false),
                    false);
            result = res.getBlockResult().getResult();
            progress = res.getIteratorPos();
            steps++;
            if (result == BlockPlacementResult.Result.FAIL
                    || result == BlockPlacementResult.Result.BREAK_BLOCK
                    || result == BlockPlacementResult.Result.MISSING_ITEMS) {
                LOGGER.error(TAG + " placer aborted: {} at {}", result, progress.toShortString());
                break;
            }
        } while (result != BlockPlacementResult.Result.FINISHED && steps < 500_000);
        return steps;
    }

    // =============================================================================
    // world verification
    // =============================================================================

    /** Every non-air blueprint cell must equal the world state at its mapped position. */
    private void verifyWorld(final ServerLevel level, final Blueprint bp,
            final BlockPos center, final BlockPos anchorLocal) {
        if (bp == null) {
            fail("world == blueprint (no reference blueprint)");
            return;
        }
        int mismatches = 0;
        int cells = 0;
        for (int lx = 0; lx < bp.getSizeX(); lx++) {
            for (int ly = 0; ly < bp.getSizeY(); ly++) {
                for (int lz = 0; lz < bp.getSizeZ(); lz++) {
                    final BlockPos localPos = new BlockPos(lx, ly, lz);
                    final BlockState blueprintState = bp.getBlockState(localPos);
                    if (blueprintState.isAir()) {
                        continue;
                    }
                    cells++;
                    final BlockPos worldPos = toWorld(localPos, center, anchorLocal);
                    final BlockState worldState = level.getBlockState(worldPos);
                    // Since Phase 3D Stage 4 the composite wall DOES carry blockstate
                    // properties: `exterior` and `facing`, both derived from the BE layer
                    // stack / the placement click. A blueprint only holds block identity, so
                    // those two are excluded from the comparison (the layer stack is verified
                    // separately, field by field).
                    if (!ATLCCompositeWall.matchesBlueprintState(worldState, blueprintState)) {
                        mismatches++;
                        if (mismatches <= 5) {
                            LOGGER.error(TAG + " MISMATCH at world {} (local {}): world={} blueprint={}",
                                    worldPos.toShortString(), localPos.toShortString(), worldState, blueprintState);
                        }
                    }
                }
            }
        }
        check("world == blueprint (" + cells + " non-air cells, expected " + NON_AIR_CELLS
                + ", " + mismatches + " mismatches)",
                mismatches == 0 && cells == NON_AIR_CELLS, cells + " cells matched");
    }

    /** No non-air world block inside the footprint bbox may be foreign to the blueprint (fluid-tolerant). */
    private void verifyNoOrphans(final ServerLevel level, final Blueprint bp,
            final BlockPos center, final BlockPos anchorLocal) {
        if (bp == null) {
            fail("no orphans (no reference blueprint)");
            return;
        }
        int orphans = 0;
        final BlockPos min = toWorld(BlockPos.ZERO, center, anchorLocal);
        final BlockPos max = toWorld(new BlockPos(bp.getSizeX() - 1, bp.getSizeY() - 1, bp.getSizeZ() - 1),
                center, anchorLocal);
        for (int x = min.getX(); x <= max.getX(); x++) {
            for (int y = min.getY(); y <= max.getY(); y++) {
                for (int z = min.getZ(); z <= max.getZ(); z++) {
                    final BlockPos worldPos = new BlockPos(x, y, z);
                    final BlockState worldState = level.getBlockState(worldPos);
                    // Fluid-tolerant: air and fluid are both "not a misplaced structure block".
                    if (worldState.isAir() || !worldState.getFluidState().isEmpty()) {
                        continue;
                    }
                    final BlockPos localPos = toLocal(worldPos, center, anchorLocal);
                    final BlockState blueprintState = bp.getBlockState(localPos);
                    final boolean orphan = blueprintState.isAir()
                            || !worldState.is(blueprintState.getBlock());
                    if (orphan) {
                        orphans++;
                        if (orphans <= 5) {
                            LOGGER.error(TAG + " ORPHAN at world {} (local {}): world={} blueprint={}",
                                    worldPos.toShortString(), localPos.toShortString(),
                                    worldState, blueprintState.getBlock());
                        }
                    }
                }
            }
        }
        check("no orphans in footprint bbox (fluid-tolerant)", orphans == 0, orphans + " orphans");
    }

    // =============================================================================
    // BE probe + stamp (run 1) / layer-NBT survival (run 2)
    // =============================================================================

    /**
     * Run 1: probe every composite cell's BlockEntity, count how many were AUTO-MINTED
     * by {@code LevelChunk.setBlockState} (the {@code EntityBlock.newBlockEntity} path)
     * vs how many needed an explicit {@code BlockEntityType.create} +
     * {@code Level.setBlockEntity}, then stamp each cell's BE with ITS segment's
     * authored layer stack. {@code setLayers} calls {@code setChanged()} ->
     * {@code blockEntityChanged} -> {@code setUnsaved(true)} (bytecode-proven), so the
     * stamped stack is written on chunk save.
     */
    private void stampAndVerifyLayers(final ServerLevel level, final Stage2Resource resource,
            final BlockPos center, final BlockPos anchorLocal) {
        int autoMinted = 0;
        int explicitMinted = 0;
        int missingBe = 0;
        int stamped = 0;
        for (int lx = 0; lx < SIZE_X; lx++) {
            for (int ly = 0; ly < SIZE_Y; ly++) {
                for (int lz = 0; lz < SIZE_Z; lz++) {
                    final int segment = segmentOf(lx);
                    if (segment < 0) {
                        continue; // air gap
                    }
                    final BlockPos worldPos = toWorld(new BlockPos(lx, ly, lz), center, anchorLocal);
                    final BlockState state = level.getBlockState(worldPos);
                    if (!state.is(ATLCCompositeBlocks.COMPOSITE_WALL.get())) {
                        continue; // not a composite cell (should not happen after verifyWorld)
                    }
                    BlockEntity be = level.getBlockEntity(worldPos);
                    if (be == null) {
                        // Explicit mint: create via the registered type + attach to the level.
                        be = ATLCCompositeBlocks.COMPOSITE_WALL_TYPE.get().create(worldPos, state);
                        level.setBlockEntity(be);
                        explicitMinted++;
                    } else {
                        autoMinted++;
                    }
                    if (be instanceof ATLCCompositeWallBE compositeBe) {
                        compositeBe.setLayers(beLayersFor(resource.assemblies().get(segment)));
                        // Phase 3D Stage 4: Set the blockstate property to match the exterior material
                        var exteriorMaterial = compositeBe.getExteriorMaterial();
                        BlockState newState = state.setValue(com.allthechoices.core.building.ATLCCompositeWall.EXTERIOR_MATERIAL, exteriorMaterial);
                        level.setBlock(worldPos, newState, 3); // 3 = UPDATE_NEIGHBORS | UPDATE_CLIENTS
                        stamped++;
                    } else {
                        missingBe++;
                        LOGGER.error(TAG + " BE at {} is not an ATLCCompositeWallBE: {}",
                                worldPos.toShortString(), be.getClass().getName());
                    }
                }
            }
        }
        LOGGER.info(TAG + " BE probe: auto-minted={} explicit-minted={} stamped={}/{} "
                        + "(auto-mint = LevelChunk.setBlockState EntityBlock path fired)",
                autoMinted, explicitMinted, stamped, NON_AIR_CELLS);
        check("all " + NON_AIR_CELLS + " composite cells carry an ATLCCompositeWallBE "
                + "(auto-minted " + autoMinted + ", explicit " + explicitMinted + ")",
                stamped == NON_AIR_CELLS && missingBe == 0, stamped + "/" + NON_AIR_CELLS + " stamped");
    }

    /**
     * Run 2: every composite cell must carry a composite-wall BE whose layer stack
     * survived the NBT round trip EXACTLY — compared field-by-field (material via
     * equals, thickness via ==, both floats via {@code Float.floatToIntBits}), NOT via
     * record equals, so a silent float/field drift cannot pass.
     */
    private void verifyLayersSurvived(final ServerLevel level, final Stage2Resource resource,
            final BlockPos center, final BlockPos anchorLocal) {
        int present = 0;
        int wrongType = 0;
        int mismatched = 0;
        for (int lx = 0; lx < SIZE_X; lx++) {
            final int segment = segmentOf(lx);
            if (segment < 0) {
                continue; // air gap
            }
            final List<ATLCCompositeWallBE.Layer> expected = beLayersFor(resource.assemblies().get(segment));
            for (int ly = 0; ly < SIZE_Y; ly++) {
                for (int lz = 0; lz < SIZE_Z; lz++) {
                    final BlockPos worldPos = toWorld(new BlockPos(lx, ly, lz), center, anchorLocal);
                    final BlockEntity be = level.getBlockEntity(worldPos);
                    if (!(be instanceof ATLCCompositeWallBE compositeBe)) {
                        if (be != null) {
                            wrongType++;
                            LOGGER.error(TAG + " BE at {} is not an ATLCCompositeWallBE: {}",
                                    worldPos.toShortString(), be.getClass().getName());
                        }
                        continue;
                    }
                    present++;
                    if (compositeBe.getType() != ATLCCompositeBlocks.COMPOSITE_WALL_TYPE.get()) {
                        wrongType++;
                        LOGGER.error(TAG + " BE at {} has wrong type: {}",
                                worldPos.toShortString(), compositeBe.getType());
                    }
                    if (!layersEqual(compositeBe.getLayers(), expected)) {
                        mismatched++;
                        if (mismatched <= 5) {
                            LOGGER.error(TAG + " LAYER MISMATCH at {}: got {} expected {}",
                                    worldPos.toShortString(), compositeBe.getLayers(), expected);
                        }
                    }
                }
            }
        }
        check(NON_AIR_CELLS + "/" + NON_AIR_CELLS + " cells have a composite-wall BE after reload",
                present == NON_AIR_CELLS && wrongType == 0, present + " present, " + wrongType + " wrong-type");
        check(NON_AIR_CELLS + "/" + NON_AIR_CELLS + " BE layer stacks match the authored stacks EXACTLY "
                + "(field-by-field)", mismatched == 0, mismatched + " mismatched");
    }

    /** Exact field-by-field layer comparison (floats via floatToIntBits — no record-equals reliance). */
    private static boolean layersEqual(final List<ATLCCompositeWallBE.Layer> got,
            final List<ATLCCompositeWallBE.Layer> want) {
        if (got == null || got.size() != want.size()) {
            return false;
        }
        for (int i = 0; i < want.size(); i++) {
            final ATLCCompositeWallBE.Layer g = got.get(i);
            final ATLCCompositeWallBE.Layer w = want.get(i);
            if (!w.material().equals(g.material())) {
                return false;
            }
            if (w.thickness() != g.thickness()) {
                return false;
            }
            if (Float.floatToIntBits(w.integrity()) != Float.floatToIntBits(g.integrity())) {
                return false;
            }
            if (Float.floatToIntBits(w.batchQuality()) != Float.floatToIntBits(g.batchQuality())) {
                return false;
            }
        }
        return true;
    }

    // =============================================================================
    // KILL 2 — the reader scans each segment back to its authored assembly exactly
    // =============================================================================

    /** The data-model truth: R/U via ATLCRoomInstance's own wall-layer math (the equality target). */
    private record DataModel(double resistance, double uValue) {
    }

    private static DataModel dataModel(final ATLCCatalogs catalogs, final Stage2Assembly assembly) {
        final ATLCRoomInstance room = new ATLCRoomInstance(catalogs.roomType(FIXTURE_ROOM), 50.0, 36);
        for (final Stage2Layer layer : assembly.layers()) {
            room.withWallLayer(layer.material(), layer.thickness());
        }
        return new DataModel(room.thermalResistance(catalogs), room.uValue(catalogs));
    }

    /**
     * KILL 2 (both runs): for each segment, read the wall at a mid-segment anchor via
     * the Stage 1 registry and verify the scanned stack == the authored assembly
     * EXACTLY (shape, material ids + thicknesses + order, totalThickness, per-layer
     * integrity parallel), and R/U == the data model bit-for-bit (|Δ| &lt; 1e-9). The
     * resource's {@code computed} block is logged as a loose cross-check only.
     */
    private void verifyKill2(final ServerLevel level, final Stage2Resource resource,
            final ATLCWallReaderRegistry registry, final BlockPos center, final BlockPos anchorLocal) {
        for (int segment = 0; segment < resource.assemblies().size(); segment++) {
            final Stage2Assembly assembly = resource.assemblies().get(segment);
            // Mid-segment anchor: avoids the (0,0,0) corner and any segment-edge cell.
            final BlockPos localAnchor = new BlockPos(SEGMENT_START_X[segment] + 1, 1, 0);
            final BlockPos worldAnchor = toWorld(localAnchor, center, anchorLocal);
            final Optional<ATLCWallRead> maybe = registry.read(level, worldAnchor, Direction.SOUTH);
            if (maybe.isEmpty()) {
                fail("KILL2 seg" + segment + " '" + assembly.wallId() + "': reader returned no wall at "
                        + worldAnchor.toShortString());
                continue;
            }
            final ATLCWallRead read = maybe.get();

            // 1) shape == composite (the BE reader claimed it, not the voxel fallback).
            check("KILL2 seg" + segment + " '" + assembly.wallId() + "' shape == composite",
                    CompositeWallShapeReader.ID.equals(read.shape()), "shape=" + read.shape());

            // 2) material ids + thicknesses + ORDER == the authored stack exactly.
            final List<String> authoredIds = new ArrayList<>();
            final List<Double> authoredThickness = new ArrayList<>();
            double expectedTotal = 0.0;
            for (final Stage2Layer layer : assembly.layers()) {
                authoredIds.add(layer.material());
                authoredThickness.add((double) layer.thickness());
                expectedTotal += layer.thickness();
            }
            final List<String> scannedIds = read.materialIds();
            boolean idsOk = scannedIds.size() == authoredIds.size();
            boolean thicknessOk = read.layers().size() == authoredThickness.size();
            for (int i = 0; idsOk && i < authoredIds.size(); i++) {
                if (!authoredIds.get(i).equals(scannedIds.get(i))) {
                    idsOk = false;
                }
                if (Double.compare(authoredThickness.get(i), read.layers().get(i).thickness()) != 0) {
                    thicknessOk = false;
                }
            }
            check("KILL2 seg" + segment + " '" + assembly.wallId() + "' layers == authored (material+thickness+order)",
                    idsOk && thicknessOk,
                    "authored=" + describeLayers(assembly) + " scanned=" + read.describe());
            check("KILL2 seg" + segment + " '" + assembly.wallId() + "' totalThickness == Σ("
                    + expectedTotal + ")",
                    Math.abs(read.totalThickness() - expectedTotal) < 1e-9,
                    "total=" + read.totalThickness());

            // 3) per-layer integrity parallel + the stamped 1.0f (the D1 degradation hook).
            boolean integrityOk = read.integrity().size() == read.layers().size();
            for (int i = 0; integrityOk && i < read.integrity().size(); i++) {
                if (Float.floatToIntBits(read.integrity().get(i)) != Float.floatToIntBits(1.0f)) {
                    integrityOk = false;
                }
            }
            check("KILL2 seg" + segment + " '" + assembly.wallId() + "' integrity parallel + 1.0f per layer",
                    integrityOk, "integrity=" + read.integrity());

            // 4) R/U == the ATLCRoomInstance data model bit-for-bit (the Stage 1 equality,
            //    now against the AUTHORED resource instead of a hardcoded spec).
            final DataModel dm = dataModel(catalogsOf(registry), assembly);
            final double deltaR = Math.abs(read.resistance() - dm.resistance());
            final double deltaU = Math.abs(read.uValue() - dm.uValue());
            final boolean ruOk = deltaR < 1e-9 && deltaU < 1e-9;
            check("KILL2 seg" + segment + " '" + assembly.wallId() + "' R/U == ATLCRoomInstance data model EXACTLY "
                    + "(|Δ|<1e-9)", ruOk,
                    "read=" + read.describe() + " dataR=" + dm.resistance() + " dataU=" + dm.uValue()
                            + " ΔR=" + deltaR + " ΔU=" + deltaU);

            // 5) computed-block cross-check — LOOSE, LOGGED, never trusted (the resource's
            //    r_value/u_value include the Java surface films, so they should match the
            //    reader's R/U to ~4 decimals; a mismatch here means the authored resource's
            //    arithmetic drifted, not that the world is wrong).
            if (assembly.computed() != null) {
                final Stage2Computed computed = assembly.computed();
                LOGGER.info(TAG + " KILL2 seg{} '{}' computed cross-check (loose, log-only): resource "
                                + "r_value={} u_value={} total={} vs reader R={} U={} total={}",
                        segment, assembly.wallId(), computed.rValue(), computed.uValue(),
                        computed.totalThickness(), read.resistance(), read.uValue(), read.totalThickness());
            }
        }
    }

    /** The catalogs the registry was built from (for the data-model comparison). */
    private static ATLCCatalogs catalogsOf(final ATLCWallReaderRegistry registry) {
        // The registry does not expose its catalogs; rebuild a fresh load (same jar bytes).
        return ATLCCatalogs.loadFromJar();
    }

    // =============================================================================
    // terrain helpers
    // =============================================================================

    /**
     * Find a dry site near the fixed (1200,1200) coordinate whose whole wall footprint is
     * above sea level, flatten a rectangular pad there, and return the placement center
     * (cx, groundY+1, cz). Returns null if no dry spot is found within SITE_MAX_RADIUS.
     */
    private BlockPos findDrySiteAndFlatten(final ServerLevel level, final BlockPos anchorLocal) {
        final int sea = level.getSeaLevel();
        int cx = SITE_X;
        int cz = SITE_Z;
        int groundY = -1;
        boolean found = false;
        for (int radius = 0; radius <= SITE_MAX_RADIUS && !found; radius++) {
            for (int dx = -radius; dx <= radius && !found; dx++) {
                for (int dz = -radius; dz <= radius && !found; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                        continue; // ring boundary only
                    }
                    final int tx = SITE_X + dx;
                    final int tz = SITE_Z + dz;
                    if (footprintDry(level, tx, tz, sea, anchorLocal)) {
                        cx = tx;
                        cz = tz;
                        groundY = topSolidY(level, tx, tz);
                        found = true;
                        if (radius > 0) {
                            LOGGER.info(TAG + " fixed site ({},{}) is not dry — using ({},{}) instead ({} blocks away)",
                                    SITE_X, SITE_Z, cx, cz, radius);
                        }
                    }
                }
            }
        }
        if (!found) {
            // Fall back to the fixed site (never fails the lab; may be underwater).
            level.getChunk(SITE_X >> 4, SITE_Z >> 4);
            cx = SITE_X;
            cz = SITE_Z;
            groundY = topSolidY(level, SITE_X, SITE_Z);
            LOGGER.warn(TAG + " no dry spot within {} blocks — falling back to ({},{}) groundY={}",
                    SITE_MAX_RADIUS, SITE_X, SITE_Z, groundY);
        }
        if (groundY < level.getMinBuildHeight() + 8 || groundY > level.getMaxBuildHeight() - HEADROOM - 8) {
            return null;
        }
        flattenPad(level, cx, cz, groundY, anchorLocal);
        return new BlockPos(cx, groundY + 1, cz);
    }

    /** True when the center + all 4 footprint corners are solid ground above sea level. */
    private boolean footprintDry(final ServerLevel level, final int cx, final int cz, final int sea,
            final BlockPos anchorLocal) {
        final int minX = cx - anchorLocal.getX();
        final int maxX = minX + SIZE_X - 1;
        final int minZ = cz - anchorLocal.getZ();
        final int maxZ = minZ + SIZE_Z - 1;
        final int[][] probes = {
                {cx, cz},
                {minX, minZ},
                {maxX, minZ},
                {minX, maxZ},
                {maxX, maxZ}
        };
        for (final int[] p : probes) {
            level.getChunk(p[0] >> 4, p[1] >> 4);
            if (topSolidY(level, p[0], p[1]) < sea) {
                return false;
            }
        }
        return true;
    }

    /** Level every column in the pad (footprint + PAD_MARGIN) to groundY; clear headroom. */
    private void flattenPad(final ServerLevel level, final int cx, final int cz, final int groundY,
            final BlockPos anchorLocal) {
        final int minX = cx - anchorLocal.getX() - PAD_MARGIN;
        final int maxX = cx - anchorLocal.getX() + SIZE_X - 1 + PAD_MARGIN;
        final int minZ = cz - anchorLocal.getZ() - PAD_MARGIN;
        final int maxZ = cz - anchorLocal.getZ() + SIZE_Z - 1 + PAD_MARGIN;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                level.getChunk(x >> 4, z >> 4);
                final int gy = topSolidY(level, x, z);
                if (gy > groundY) {
                    for (int y = groundY + 1; y <= gy; y++) {
                        final BlockPos pos = new BlockPos(x, y, z);
                        if (!level.getBlockState(pos).isAir()) {
                            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                        }
                    }
                } else if (gy < groundY) {
                    for (int y = gy + 1; y <= groundY; y++) {
                        level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.DIRT.defaultBlockState());
                    }
                }
            }
        }
        // The pad must be completely clear above groundY after flattening.
        int nonAir = 0;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = groundY + 1; y <= groundY + HEADROOM; y++) {
                    if (!level.getBlockState(new BlockPos(x, y, z)).isAir()) {
                        nonAir++;
                    }
                }
            }
        }
        if (nonAir > 0) {
            LOGGER.error(TAG + " pad not clear after flattening: {} non-air blocks", nonAir);
        } else {
            LOGGER.info(TAG + " pad clear after flattening ({}x{} columns, headroom {})",
                    maxX - minX + 1, maxZ - minZ + 1, HEADROOM);
        }
    }

    /** Ensure every chunk covering the wall region (footprint + 1) is loaded before reading blocks/BEs. */
    private void loadRegion(final ServerLevel level, final BlockPos center, final BlockPos anchorLocal) {
        final BlockPos min = toWorld(BlockPos.ZERO, center, anchorLocal).offset(-1, -1, -1);
        final BlockPos max = toWorld(new BlockPos(SIZE_X - 1, SIZE_Y - 1, SIZE_Z - 1), center, anchorLocal)
                .offset(1, 1, 1);
        for (int x = min.getX(); x <= max.getX(); x++) {
            for (int z = min.getZ(); z <= max.getZ(); z++) {
                level.getChunk(x >> 4, z >> 4);
            }
        }
    }

    /** Topmost non-air, non-fluid block y of a column, or the build floor when empty. */
    private static int topSolidY(final ServerLevel level, final int x, final int z) {
        for (int y = level.getMaxBuildHeight() - 1; y >= level.getMinBuildHeight(); y--) {
            final BlockState state = level.getBlockState(new BlockPos(x, y, z));
            if (!state.isAir() && !state.getFluidState().isEmpty()) {
                continue; // fluid (water/lava) is not solid ground
            }
            if (!state.isAir()) {
                return y;
            }
        }
        return level.getMinBuildHeight();
    }

    private static BlockPos toWorld(final BlockPos localPos, final BlockPos center, final BlockPos anchorLocal) {
        return center.subtract(anchorLocal).offset(localPos.getX(), localPos.getY(), localPos.getZ());
    }

    private static BlockPos toLocal(final BlockPos worldPos, final BlockPos center, final BlockPos anchorLocal) {
        return worldPos.subtract(center).offset(anchorLocal.getX(), anchorLocal.getY(), anchorLocal.getZ());
    }

    // =============================================================================
    // marker
    // =============================================================================

    private static Path markerPath(final ServerLevel level) {
        if (level.getServer() == null) {
            return null;
        }
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve(MARKER_NAME);
    }

    /** Remember the exact site so run 2 verifies the same location (findDrySite may have moved it). */
    private static void writeMarker(final ServerLevel level, final int cx, final int cz, final int groundY) {
        try {
            Files.writeString(markerPath(level), cx + "," + cz + "," + groundY + "\n");
            LOGGER.info(TAG + " wrote run-1 marker {} = {},{},{}", markerPath(level), cx, cz, groundY);
        } catch (Throwable t) {
            LOGGER.error(TAG + " could not write run-1 marker", t);
        }
    }

    // =============================================================================
    // pack.json + reporting
    // =============================================================================

    private static String packJson() {
        // Schema verified against StructurePackMeta (doc 13); "name" is the registry key.
        return """
                {
                  "name": "atlc_wall_assembly_stage2",
                  "icon": "atlc_core:text/block/prototype_icon",
                  "authors": ["ATLC Team"],
                  "desc": "Phase 3D Stage 2: three authored multi-layer wall assemblies (modern insulated / renaissance brick / medieval mud) placed as composite-wall segments via the blueprint pipeline (kill 2).",
                  "mods": ["atlc_core"],
                  "version": 1.0,
                  "pack-format": 1
                }
                """;
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        results.add((ok ? "PASS" : "FAIL") + " | " + name + " | " + detail);
        LOGGER.info(TAG + (ok ? "PASS" : "FAIL") + " | " + name + " | " + detail);
    }

    private void fail(final String name) {
        failed++;
        results.add("FAIL | " + name);
        LOGGER.error(TAG + "FAIL | " + name);
    }

    private void reportPlace(final boolean allPass, final boolean dedicated) {
        LOGGER.info(TAG + "---------------------------------------------");
        for (final String line : results) {
            LOGGER.info(TAG + line);
        }
        final String banner = "WALL ASSEMBLY STAGE 2 RUN 1 (place): " + (allPass ? "PASS" : "FAIL")
                + " " + passed + "/" + (passed + failed)
                + (allPass && dedicated ? " — halting for save proof" : "");
        LOGGER.info(TAG + banner);
        if (!allPass) {
            LOGGER.error(TAG + "RUN 1 did not fully pass — see FAIL lines above");
        } else if (!dedicated) {
            LOGGER.info(TAG + "integrated server: no marker/halt — the save/load proof is headless-only "
                    + "(run ./gradlew runServer on a fresh world, then again on the same world)");
        }
        LOGGER.info(TAG + "=== Phase 3D Stage 2 physical layered blueprint run 1 complete ===");
    }

    private void reportReload(final boolean allPass) {
        LOGGER.info(TAG + "---------------------------------------------");
        for (final String line : results) {
            LOGGER.info(TAG + line);
        }
        final String banner = "WALL ASSEMBLY STAGE 2 RUN 2 (save/load): " + (allPass ? "PASS" : "FAIL")
                + " " + passed + "/" + (passed + failed);
        LOGGER.info(TAG + banner);
        if (!allPass) {
            LOGGER.error(TAG + "RUN 2 FAIL — the marker exists but the walls / BE layer NBT / reader reads "
                    + "did NOT survive save/load (this is the exact failure case Stage 2 tests; report loudly)");
        } else {
            LOGGER.info(TAG + "the three authored wall segments AND their BE layer stacks survived a full "
                    + "server stop (save) + restart (load), and the Stage 1 reader still scans each segment "
                    + "back to its authored assembly exactly — kill 2 (generator→world→reader) is proven");
        }
        LOGGER.info(TAG + "=== Phase 3D Stage 2 physical layered blueprint run 2 complete ===");
    }

    // =============================================================================
    // /atlc_wall — teleport the viewer to the built walls (dev viewing command)
    // =============================================================================

    /**
     * Register /atlc_wall (dev command): teleport the player to the three authored wall
     * segments so they can SEE the physical layered blueprint. The site sits ~1200 blocks
     * from spawn, so without this the user would have to walk there. Call only inside the
     * Structurize class-presence guard (see ATLCCore, DEC-050).
     */
    public static void registerCommand(final RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("atlc_wall")
                        .executes(ctx -> teleportToWalls(ctx.getSource())));
        LOGGER.info(TAG + "registered /atlc_wall (teleport to the Phase 3D wall assembly lab)");
    }

    private static int teleportToWalls(final CommandSourceStack src) {
        try {
            if (!(src.getEntity() instanceof final ServerPlayer player)) {
                src.sendFailure(Component.literal("/atlc_wall must be run by a player."));
                return 0;
            }
            if (lastSiteCenter == null) {
                src.sendFailure(Component.literal(
                        "Walls not built yet — enable wallAssemblyLab in the config and load a world first."));
                return 0;
            }
            final ServerLevel level = player.serverLevel();
            // The wall is a single-z-thick plane at z = center.getZ(), spanning
            // x [center-8 .. center+7], y [groundY+1 .. groundY+3]. Stand ~6 blocks to the
            // north (-Z) facing south (+Z) toward the wall for a frontal view of all three
            // segments. topSolidY finds safe ground at the viewing column; if that column is
            // underwater, fall back to the flattened pad's north edge.
            final int vx = lastSiteCenter.getX();
            int vz = lastSiteCenter.getZ() - 6;
            int groundY = topSolidY(level, vx, vz);
            if (groundY < level.getSeaLevel()) {
                vz = lastSiteCenter.getZ() - 2;
                groundY = topSolidY(level, vx, vz);
            }
            final double dx = lastSiteCenter.getX() - vx;
            final double dz = lastSiteCenter.getZ() - vz;
            final float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
            player.teleportTo(level, vx + 0.5, groundY + 2.0, vz + 0.5, yaw, 0.0f);
            src.sendSuccess(() -> Component.literal(
                    "Teleported to the Phase 3D wall assembly lab — three multi-layer walls ahead "
                            + "(modern insulated / renaissance brick / medieval mud). Walk around to inspect them."),
                    true);
            LOGGER.info(TAG + "/atlc_wall: teleported {} to the wall lab (center {})",
                    player.getName().getString(), lastSiteCenter.toShortString());
            return 1;
        } catch (final Throwable t) {
            LOGGER.error(TAG + "/atlc_wall failed", t);
            src.sendFailure(Component.literal("/atlc_wall failed: " + t));
            return 0;
        }
    }
}
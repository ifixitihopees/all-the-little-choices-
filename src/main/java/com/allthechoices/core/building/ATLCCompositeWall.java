package com.allthechoices.core.building;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * The composite wall block (Phase 3D Stage 0b, DEC-053 D1 a'): ONE physical block per
 * wall cell whose layer stack — material / thickness / integrity / batch quality per
 * layer — lives in the {@link ATLCCompositeWallBE} BlockEntity, NOT in blockstate
 * properties. It renders a single clean face while the BE carries each stratum
 * separately, so per-layer degradation (the user's D1 hard requirement) is native to
 * the data rather than smeared across a multi-block stack.
 *
 * <p>1.21.1 BE wiring (verified against the compiled jar, 2026-12-28): a block declares
 * its BlockEntity by implementing {@link EntityBlock} and overriding
 * {@link #newBlockEntity}. {@code LevelChunk.setBlockState} auto-mints the BE on
 * placement for {@code hasBlockEntity()} blocks (bytecode: checkcast EntityBlock ->
 * {@code EntityBlock.newBlockEntity} -> {@code addAndRegisterBlockEntity} ->
 * {@code updateBlockEntityTicker}), and {@code Level.setBlockEntity} gates on the same
 * predicate + {@code BlockEntityType.isValid(state)}. Vanilla BE blocks do exactly this
 * via {@code BaseEntityBlock}; we implement the interface directly to stay minimal — no
 * blockstate properties, no {@code MapCodec} (which {@code BaseEntityBlock} demands).
 *
 * <p>Vanilla-only content: registered unconditionally from {@code ATLCCore}
 * (no MineColonies guard needed — DEC-013 safe). The MineColonies-gated hut blocks live
 * in {@link ATLCBlocks}.
 */
public class ATLCCompositeWall extends Block implements EntityBlock {

    /**
     * Exterior material enum for blockstate property (Phase 3D Stage 4).
     * This drives which model/texture the block renders with, allowing different
     * wall segments to look visually distinct based on their outermost layer.
     */
    public enum ExteriorMaterial implements StringRepresentable {
        DEFAULT("default"),
        OAK_PLANKS("oak_planks"),
        SPRUCE_LOG("spruce_log"),
        SPRUCE_PLANKS("spruce_planks"),
        BIRCH_PLANKS("birch_planks"),
        DARK_OAK_PLANKS("dark_oak_planks"),
        STONE_BRICKS("stone_bricks"),
        COBBLESTONE("cobblestone"),
        ANDESITE("andesite"),
        GRANITE("granite"),
        POLISHED_ANDESITE("polished_andesite"),
        DEEPSLATE("deepslate"),
        DEEPSLATE_TILES("deepslate_tiles"),
        TUFF("tuff"),
        CALCITE("calcite"),
        PACKED_MUD("packed_mud"),
        MUD_BRICKS("mud_bricks"),
        BRICKS("bricks"),
        GYPSUM_BOARD("gypsum_board"),
        GRAY_CONCRETE("gray_concrete"),
        CUT_COPPER("cut_copper");

        private final String serializedName;

        ExteriorMaterial(final String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }
    }

    /**
     * Catalog material id -> render variant.
     *
     * <p>Previously this was three hardcoded {@code if}s covering gray_concrete/bricks/mud_bricks,
     * so every other wall material fell through to {@link ExteriorMaterial#DEFAULT} and rendered
     * the flat grey placeholder — a cobblestone-cored wall looked identical to an unstamped one.
     * The map now covers every {@code category: wall} material in the quality catalog, so the
     * outer face is the material the player actually built with. Adding a catalog material means
     * adding one row here plus one entry to {@code tools/gen_wall_visuals.py}.
     */
    private static final Map<String, ExteriorMaterial> BY_MATERIAL_ID = Map.ofEntries(
            Map.entry("atlc:oak_planks", ExteriorMaterial.OAK_PLANKS),
            Map.entry("atlc:spruce_log", ExteriorMaterial.SPRUCE_LOG),
            Map.entry("atlc:spruce_planks", ExteriorMaterial.SPRUCE_PLANKS),
            Map.entry("atlc:birch_planks", ExteriorMaterial.BIRCH_PLANKS),
            Map.entry("atlc:dark_oak_planks", ExteriorMaterial.DARK_OAK_PLANKS),
            Map.entry("atlc:stone_bricks", ExteriorMaterial.STONE_BRICKS),
            Map.entry("atlc:cobblestone", ExteriorMaterial.COBBLESTONE),
            Map.entry("atlc:andesite", ExteriorMaterial.ANDESITE),
            Map.entry("atlc:granite", ExteriorMaterial.GRANITE),
            Map.entry("atlc:polished_andesite", ExteriorMaterial.POLISHED_ANDESITE),
            Map.entry("atlc:deepslate", ExteriorMaterial.DEEPSLATE),
            Map.entry("atlc:deepslate_tiles", ExteriorMaterial.DEEPSLATE_TILES),
            Map.entry("atlc:tuff", ExteriorMaterial.TUFF),
            Map.entry("atlc:calcite", ExteriorMaterial.CALCITE),
            Map.entry("atlc:packed_mud", ExteriorMaterial.PACKED_MUD),
            Map.entry("atlc:mud_bricks", ExteriorMaterial.MUD_BRICKS),
            Map.entry("atlc:bricks", ExteriorMaterial.BRICKS),
            Map.entry("atlc:gypsum_board", ExteriorMaterial.GYPSUM_BOARD),
            Map.entry("atlc:gray_concrete", ExteriorMaterial.GRAY_CONCRETE),
            Map.entry("atlc:cut_copper", ExteriorMaterial.CUT_COPPER));

    /**
     * Resolve a catalog material id to its render variant, or {@link ExteriorMaterial#DEFAULT}
     * when the id is unknown (a non-wall material, or a typo). Never null.
     */
    public static ExteriorMaterial forMaterialId(final String materialId) {
        return BY_MATERIAL_ID.getOrDefault(materialId, ExteriorMaterial.DEFAULT);
    }

    /** Blockstate property for the exterior material. */
    public static final EnumProperty<ExteriorMaterial> EXTERIOR_MATERIAL = 
            EnumProperty.create("exterior", ExteriorMaterial.class);

    /**
     * Which horizontal direction the exterior cladding faces (Phase 3D Stage 4 visuals).
     *
     * <p>The two faces normal to this axis render cladding (outer) and interior finish
     * (inner); the remaining four faces render the layer cross-section. Those four are
     * hidden by neighbouring blocks inside a run, so the strata only become visible at
     * wall ends, corners and the top course — "until the corner then you only should see
     * the outside". Runs along X and runs along Z both render correctly because this says
     * which side is outside rather than hard-coding north/south.
     *
     * <p>This is vanilla's own {@code facing} property ({@code BlockStateProperties.HORIZONTAL_FACING})
     * rather than a private enum: the blockstate JSON is identical (`facing=north|east|south|west`),
     * and blueprints, debug tools and other mods already understand the standard property.
     * The model binds the cladding to its north face; the blockstate supplies the Y rotation.
     */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    public ATLCCompositeWall() {
        super(Properties.of()
                .strength(2.0f, 6.0f)
                .sound(SoundType.STONE)
                .noLootTable());
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(EXTERIOR_MATERIAL, ExteriorMaterial.DEFAULT)
                .setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(EXTERIOR_MATERIAL, FACING);
    }

    @Override
    public BlockEntity newBlockEntity(final BlockPos pos, final BlockState state) {
        return new ATLCCompositeWallBE(pos, state);
    }

    /**
     * True when a world state faithfully satisfies a blueprint cell.
     *
     * <p>A blueprint carries block identity and properties — it never carries a BlockEntity
     * layer stack. {@link #EXTERIOR_MATERIAL} and {@link #FACING} are RENDER properties
     * derived from that stack and from the placement click (Phase 3D Stage 4), so a placed
     * wall always differs from the blueprint's default variant in exactly those two. They are
     * therefore excluded from the blueprint contract; the layer stack itself is compared
     * field-by-field by the labs.
     *
     * <p>(This replaces the pre-Stage-4 assumption, written into both wall labs, that the
     * composite wall had "ZERO blockstate properties" — true until the visuals landed, and
     * the reason the Stage 2 save/load run started reporting 36/36 mismatches.)
     */
    public static boolean matchesBlueprintState(final BlockState world, final BlockState blueprint) {
        if (world.getBlock() != blueprint.getBlock()) {
            return false;
        }
        if (!(world.getBlock() instanceof ATLCCompositeWall)) {
            return world.equals(blueprint);
        }
        final Map<Property<?>, Comparable<?>> worldProps = new HashMap<>(world.getValues());
        worldProps.remove(EXTERIOR_MATERIAL);
        worldProps.remove(FACING);
        final Map<Property<?>, Comparable<?>> blueprintProps = new HashMap<>(blueprint.getValues());
        blueprintProps.remove(EXTERIOR_MATERIAL);
        blueprintProps.remove(FACING);
        return worldProps.equals(blueprintProps);
    }
}
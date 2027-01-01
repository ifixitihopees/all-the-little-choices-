package com.allthechoices.core.item;

import java.util.ArrayList;
import java.util.List;

import com.allthechoices.core.building.ATLCCompositeBlocks;
import com.allthechoices.core.building.ATLCCompositeWall;
import com.allthechoices.core.building.ATLCCompositeWallBE;
import com.allthechoices.core.building.ATLCCompositeWallVisuals;
import com.allthechoices.core.quality.ATLCCatalogs;
import com.allthechoices.core.quality.ATLCRoomInstance;
import com.allthechoices.core.quality.ATLCWallSegment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * DEC-055 increment 2: a craftable wall segment item that carries the full layer stack
 * (structure → insulation → cladding) as data. Produced at the Architect's Table from
 * role-components; consumed at placement to stamp the composite block's BE with what went in.
 *
 * <p>The item is pure data carrier — it doesn't render as a special block, just carries
 * the {@link ATLCWallSegment} in NBT so the player can see what they're placing before
 * they place it. Per-layer batch quality rides on the segment (DEC-043 machinery).
 *
 * <p><b>Placement hangs off {@link #useOn}, not {@link #use}.</b> Vanilla only calls
 * {@code Item.use} for a click on empty air; a click on a block goes to {@code useOn} and the
 * {@code use} fall-through only happens after that returns PASS. The old handler lived in
 * {@code use()} and re-raytraced the target itself, so a block click depended on the
 * fall-through and the block location was re-derived server-side instead of taken from the
 * click it answered. {@code useOn} hands us the clicked block, its face and the hand, which
 * is also what makes the placement testable without a client ({@link #placeSegment}).
 */
public class ATLCWallSegmentItem extends Item {

    /** Default batch quality for a segment whose layer carries none (catalog neutral). */
    private static final float DEFAULT_BATCH_QUALITY = 50.0f;

    public ATLCWallSegmentItem(Properties properties) {
        super(properties);
    }

    /**
     * Phase 3D Increment 2: placement handler — right-click a block face with a wall segment.
     * Places the composite wall cell against the clicked face, stamps its BE with the
     * segment's layer stack, and derives the render state from that stack.
     */
    @Override
    public InteractionResult useOn(final UseOnContext context) {
        final Level level = context.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.SUCCESS; // client predicts a placement; the server decides
        }

        final ItemStack held = context.getItemInHand();
        final ATLCWallSegment segment = readSegment(held, ATLCCatalogs.loadFromJar());
        if (segment == null) {
            return InteractionResult.FAIL;
        }

        final BlockPos placePos = context.getClickedPos().relative(context.getClickedFace());
        if (!serverLevel.isInWorldBounds(placePos)
                || !serverLevel.getBlockState(placePos).canBeReplaced()) {
            return InteractionResult.FAIL; // occupied, or outside the world
        }

        if (context.getPlayer() != null && !serverLevel.mayInteract(context.getPlayer(), placePos)) {
            return InteractionResult.FAIL;
        }

        if (!placeSegment(serverLevel, placePos, segment, claddingFacing(context))) {
            return InteractionResult.FAIL;
        }
        // Say it happened: a silent placement reads as "nothing worked".
        serverLevel.playSound(null, placePos, placedSound(serverLevel, placePos),
                net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.0f);

        held.shrink(1);
        return InteractionResult.CONSUME;
    }

    private static net.minecraft.sounds.SoundEvent placedSound(final ServerLevel level, final BlockPos pos) {
        return level.getBlockState(pos).getSoundType(level, pos, null).getPlaceSound();
    }

    /**
     * The placement itself, factored out of {@link #useOn} so the runtime labs can drive the
     * exact same code path without a client (the handler used to be untested — that is how a
     * placement path that could never fire stayed in the tree).
     *
     * @return true when the cell was placed, stamped and given its render state
     */
    public static boolean placeSegment(final ServerLevel level,
                                       final BlockPos pos,
                                       final ATLCWallSegment segment,
                                       final Direction facing) {
        final BlockState placed = ATLCCompositeBlocks.COMPOSITE_WALL.get().defaultBlockState();
        if (!level.setBlockAndUpdate(pos, placed)) {
            return false;
        }
        if (!(level.getBlockEntity(pos) instanceof ATLCCompositeWallBE be)) {
            return false;
        }
        be.setLayers(toBeLayers(segment));
        ATLCCompositeWallVisuals.apply(level, pos, placed, be, facing);
        return true;
    }

    /** Segment layers (outside -> inside) as BE layers. Integrity starts pristine. */
    private static List<ATLCCompositeWallBE.Layer> toBeLayers(final ATLCWallSegment segment) {
        final List<ATLCCompositeWallBE.Layer> layers = new ArrayList<>();
        for (final ATLCRoomInstance.WallLayer wallLayer : segment.layers()) {
            layers.add(new ATLCCompositeWallBE.Layer(
                    wallLayer.materialId(),
                    Math.max(1, (int) Math.round(wallLayer.thickness())),
                    1.0f,
                    wallLayer.batchQuality() != null
                            ? wallLayer.batchQuality().floatValue()
                            : DEFAULT_BATCH_QUALITY));
        }
        return layers;
    }

    /**
     * Which way the cladding should face for this click.
     *
     * <p>Clicking a horizontal face puts the new cell on the side the player is standing on,
     * so that face is the outside. Clicking a top/bottom face gives no side information, so
     * the cladding faces away from whoever placed it — with no building interior to reference
     * yet, that is the only sane default for the exterior face.
     */
    private static Direction claddingFacing(final UseOnContext context) {
        final Direction clicked = context.getClickedFace();
        if (clicked.getAxis().isHorizontal()) {
            return clicked;
        }
        final Player player = context.getPlayer();
        return player != null ? player.getDirection().getOpposite() : Direction.NORTH;
    }

    /** Create a segment item carrying the given layer stack. */
    public static ItemStack createSegment(List<ATLCRoomInstance.WallLayer> layers, double batchQuality) {
        ItemStack stack = new ItemStack(ATLCItems.WALL_SEGMENT.get());
        
        // Build JSON representation of the layers
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < layers.size(); i++) {
            ATLCRoomInstance.WallLayer layer = layers.get(i);
            if (i > 0) json.append(",");
            json.append("{");
            json.append("\"material\":\"").append(layer.materialId()).append("\",");
            json.append("\"thickness\":").append(layer.thickness()).append(",");
            json.append("\"role\":").append(layer.role() != null ? "\"" + layer.role() + "\"" : "null").append(",");
            json.append("\"batchQuality\":").append(layer.batchQuality() != null ? layer.batchQuality() : batchQuality);
            json.append("}");
        }
        json.append("]");
        
        // Stamp the layers as a data component
        stack.set(ATLCDataComponents.wallSegmentLayers(), json.toString());
        
        return stack;
    }

    /** Read the segment from an item stack (null if not a valid segment). */
    public static ATLCWallSegment readSegment(ItemStack stack, ATLCCatalogs catalogs) {
        if (!stack.is(ATLCItems.WALL_SEGMENT.get())) {
            return null;
        }
        
        String jsonLayers = stack.get(ATLCDataComponents.wallSegmentLayers());
        if (jsonLayers == null || jsonLayers.isEmpty()) {
            return null;
        }
        
        // Parse the simple JSON format: [{"material":"...","thickness":...,"role":"...","batchQuality":...},...]
        ATLCWallSegment.Builder builder = new ATLCWallSegment.Builder();
        
        // Simple parsing — split by },{ and parse each layer
        String[] layerStrings = jsonLayers.substring(1, jsonLayers.length() - 1).split("},\\{");
        for (String layerStr : layerStrings) {
            if (!layerStr.startsWith("{")) layerStr = "{" + layerStr;
            if (!layerStr.endsWith("}")) layerStr = layerStr + "}";
            
            // Extract fields (simple string parsing)
            String material = extractString(layerStr, "material");
            double thickness = extractDouble(layerStr, "thickness");
            String role = extractString(layerStr, "role");
            Double batchQuality = extractDoubleOrNull(layerStr, "batchQuality");
            
            if (material != null && !material.isEmpty()) {
                builder.addLayer(material, thickness, batchQuality, role != null && !role.isEmpty() ? role : null);
            }
        }
        
        return builder.build();
    }
    
    private static String extractString(String json, String key) {
        String search = "\"" + key + "\":\"";
        int start = json.indexOf(search);
        if (start < 0) return null;
        start += search.length();
        int end = json.indexOf("\"", start);
        if (end < 0) return null;
        return json.substring(start, end);
    }
    
    private static double extractDouble(String json, String key) {
        String search = "\"" + key + "\":";
        int start = json.indexOf(search);
        if (start < 0) return 1.0;
        start += search.length();
        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '.')) {
            end++;
        }
        try {
            return Double.parseDouble(json.substring(start, end));
        } catch (NumberFormatException e) {
            return 1.0;
        }
    }
    
    private static Double extractDoubleOrNull(String json, String key) {
        String search = "\"" + key + "\":";
        int start = json.indexOf(search);
        if (start < 0) return null;
        start += search.length();
        // Skip to the value
        while (start < json.length() && json.charAt(start) == ' ') start++;
        if (start >= json.length() || json.charAt(start) == 'n') return null; // null
        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '.')) {
            end++;
        }
        try {
            return Double.parseDouble(json.substring(start, end));
        } catch (NumberFormatException e) {
            return null;
        }
    }


}
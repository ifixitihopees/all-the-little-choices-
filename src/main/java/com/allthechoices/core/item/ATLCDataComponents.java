package com.allthechoices.core.item;

import com.allthechoices.core.ATLCCore;
import com.mojang.serialization.Codec;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * ATLC data components that ride on ItemStacks (Phase 2B, DEC-037): the batch-quality tag
 * that a produced stack carries. "The catalog defines what a material IS; the batch carries
 * how good THIS stack is" — so two stacks of the same material can differ by workmanship.
 *
 * <p>These are vanilla NeoForge data components (registered to {@link Registries#DATA_COMPONENT_TYPE}),
 * NOT MineColonies — so this class needs no MineColonies guard. Registered to the mod event bus
 * in {@code ATLCCore} so the component types exist before any stack is built.
 *
 * <p>Additive-only rule: each new component is one {@code registerComponentType} line; the
 * persistent codec decides NBT survival across save/load. Richer batch metadata (maker, skill,
 * tools) can be added later as further components without touching existing ones.
 */
public final class ATLCDataComponents {

    public static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ATLCCore.MODID);

    /**
     * Batch quality 0-100 (float). The workmanship/quality THIS produced stack carries.
     * Persistent (survives ItemStack NBT round-trip); not network-synchronized in Phase 2B.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Float>> BATCH_QUALITY =
            COMPONENTS.registerComponentType("batch_quality",
                    (DataComponentType.Builder<Float> builder) -> builder.persistent(Codec.FLOAT));

    /** Convenience accessor for the typed component (avoids repeating {@code .value()}). */
    public static DataComponentType<Float> batchQuality() {
        return BATCH_QUALITY.value();
    }

    /**
     * DEC-055 increment 2: wall segment layer stack as a JSON string.
     * Stores the full layer spec (material, thickness, role, batch quality per layer)
     * so the item carries what will be stamped onto the composite block at placement.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> WALL_SEGMENT_LAYERS =
            COMPONENTS.registerComponentType("wall_segment_layers",
                    (DataComponentType.Builder<String> builder) -> builder.persistent(Codec.STRING));

    /** Convenience accessor for the wall segment layers component. */
    public static DataComponentType<String> wallSegmentLayers() {
        return WALL_SEGMENT_LAYERS.value();
    }

    private ATLCDataComponents() {
    }
}
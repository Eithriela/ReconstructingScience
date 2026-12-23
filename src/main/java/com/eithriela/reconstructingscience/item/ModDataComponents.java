package com.eithriela.reconstructingscience.item;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModDataComponents {
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ReconstructingScience.MODID);

    /** The fuel capacity of an upgraded Warp Core, kept by its item when the block is broken. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> FUEL_CAPACITY =
            DATA_COMPONENTS.registerComponentType("fuel_capacity",
                    builder -> builder.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    public static void register(IEventBus eventBus) {
        DATA_COMPONENTS.register(eventBus);
    }
}

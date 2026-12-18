package com.eithriela.reconstructingscience.compat.electroenergetics;

import com.eithriela.reconstructingscience.block.stabiliser.MagneticParticleStabiliserBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;

/**
 * Entry point for the optional Create: Electro Energetics support. This class never touches Electro Energetics'
 * classes itself; it calls {@link ElectroEnergeticsContent} only when the mod is loaded, so the mod runs without it.
 */
public final class ElectroEnergeticsCompat {
    public static final String MOD_ID = "electroenergetics";

    private static Boolean loaded;

    private ElectroEnergeticsCompat() {
    }

    public static boolean isLoaded() {
        if (loaded == null) loaded = ModList.get().isLoaded(MOD_ID);
        return loaded;
    }

    /** Registers the device types. Call from the mod constructor. */
    public static void register(IEventBus modEventBus) {
        if (isLoaded()) ElectroEnergeticsContent.register(modEventBus);
    }

    /** The Magnetic Particle Stabiliser block: wired with Electro Energetics, FE-powered without it. */
    public static MagneticParticleStabiliserBlock createStabiliser(BlockBehaviour.Properties properties) {
        return isLoaded()
                ? ElectroEnergeticsContent.createStabiliser(properties)
                : new MagneticParticleStabiliserBlock(properties);
    }
}

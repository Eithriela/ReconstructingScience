package com.eithriela.reconstructingscience.compat.electroenergetics;

import com.eithriela.reconstructingscience.block.collider.ParticleColliderSectionBlock;
import com.eithriela.reconstructingscience.block.field.FieldGeneratorBlock;
import com.eithriela.reconstructingscience.block.stabiliser.MagneticParticleStabiliserBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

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

    /** Registers the device types and the coloured bulbs. Call from the mod constructor. */
    public static void register(IEventBus modEventBus) {
        if (isLoaded()) ElectroEnergeticsContent.register(modEventBus);
    }

    /** Adds the coloured bulbs to a creative tab, if they exist. */
    public static void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (isLoaded()) ElectroEnergeticsContent.addCreative(event);
    }

    /** The Magnetic Particle Stabiliser block: wired with Electro Energetics, FE-powered without it. */
    public static MagneticParticleStabiliserBlock createStabiliser(BlockBehaviour.Properties properties) {
        return isLoaded()
                ? ElectroEnergeticsContent.createStabiliser(properties)
                : new MagneticParticleStabiliserBlock(properties);
    }

    /** The Electromagnetic Field Generator block: with Electro Energetics it has wire pins, besides taking FE. */
    public static FieldGeneratorBlock createFieldGenerator(BlockBehaviour.Properties properties) {
        return isLoaded()
                ? ElectroEnergeticsContent.createFieldGenerator(properties)
                : new FieldGeneratorBlock(properties);
    }

    /** The Particle Collider Section block: with Electro Energetics it has wire pins, besides taking FE. */
    public static ParticleColliderSectionBlock createColliderSection(BlockBehaviour.Properties properties) {
        return isLoaded()
                ? ElectroEnergeticsContent.createColliderSection(properties)
                : new ParticleColliderSectionBlock(properties);
    }
}

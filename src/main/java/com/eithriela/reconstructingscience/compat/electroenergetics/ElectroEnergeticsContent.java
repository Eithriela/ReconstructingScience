package com.eithriela.reconstructingscience.compat.electroenergetics;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.stabiliser.MagneticParticleStabiliserBlock;
import com.george_vi.electroenergetics.CEERegistries;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Everything that uses Create: Electro Energetics' classes. Loaded only through {@link ElectroEnergeticsCompat} when
 * the mod is present.
 */
final class ElectroEnergeticsContent {
    private static final DeferredRegister<SimulatedDeviceType<?>> DEVICES =
            DeferredRegister.create(CEERegistries.SIMULATED_DEVICE_TYPE, ReconstructingScience.MODID);

    static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<StabiliserDevice>> STABILISER =
            DEVICES.register("magnetic_particle_stabiliser", () -> new SimulatedDeviceType<>(
                    ResourceLocation.fromNamespaceAndPath(ReconstructingScience.MODID, "magnetic_particle_stabiliser"),
                    (type, level, pos, devices) -> new StabiliserDevice(level, pos, devices, type)));

    private ElectroEnergeticsContent() {
    }

    static void register(IEventBus modEventBus) {
        DEVICES.register(modEventBus);
    }

    static MagneticParticleStabiliserBlock createStabiliser(BlockBehaviour.Properties properties) {
        return new ElectricStabiliserBlock(properties);
    }
}

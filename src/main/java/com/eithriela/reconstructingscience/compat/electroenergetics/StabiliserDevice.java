package com.eithriela.reconstructingscience.compat.electroenergetics;

import com.eithriela.reconstructingscience.block.stabiliser.MagneticParticleStabiliserBlockEntity;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * The Magnetic Particle Stabiliser in Electro Energetics' circuit simulation: a
 * {@link MagneticParticleStabiliserBlockEntity#RESISTANCE} Ω resistor between pin 0 and pin 1. After each simulation
 * tick it hands the voltage across the pins (RMS for AC) to the block entity, which decides whether it is powered or
 * explodes. Both calls run on the server thread.
 */
public class StabiliserDevice extends SimpleElectricalDevice {
    public StabiliserDevice(Level level, BlockPos pos, DevicesSavedData devices, SimulatedDeviceType<?> type) {
        super(level, pos, devices, type);
    }

    @Override
    public void preTick(BridgeCollector collector) {
        collector.builder(pos).resistor(0, 1, MagneticParticleStabiliserBlockEntity.RESISTANCE);
    }

    @Override
    public void postTick(SimulationResults results) {
        if (!level.isLoaded(pos)) return;
        if (level.getBlockEntity(pos) instanceof MagneticParticleStabiliserBlockEntity stabiliser) {
            stabiliser.setSuppliedVoltage(Math.abs(results.getVoltageAt(pos, 0, 1)));
        }
    }
}

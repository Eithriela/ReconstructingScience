package com.eithriela.reconstructingscience.compat.electroenergetics;

import com.george_vi.electroenergetics.content.bulb.BulbDevice;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.SendSparkPacket;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Electro Energetics' bulb device for a {@link ColouredBulbBlock}. {@link BulbDevice} burns out only Electro Energetics'
 * own Bulb block (by swapping it for the Broken Bulb); this sets the coloured bulb's {@code broken} state instead, with
 * the same spark. The resistance, light and heating are {@link BulbDevice}'s.
 */
public class ColouredBulbDevice extends BulbDevice {
    public ColouredBulbDevice(Level level, BlockPos pos, DevicesSavedData devices, SimulatedDeviceType<?> type) {
        super(level, pos, devices, type);
    }

    @Override
    public void postTick(SimulationResults results) {
        if (level.isLoaded(pos)) {
            BlockState state = level.getBlockState(pos);
            boolean coloured = state.getBlock() instanceof ColouredBulbBlock;
            // A bulb placed already broken (a schematic, for example) conducts nothing.
            if (coloured && state.getValue(ColouredBulbBlock.BROKEN)) destroyed = true;
            if (destroyed) {
                if (coloured && !state.getValue(ColouredBulbBlock.BROKEN)) {
                    level.setBlockAndUpdate(pos, state.setValue(ColouredBulbBlock.BROKEN, true));
                    Vec3 centre = Vec3.atCenterOf(pos);
                    CatnipServices.NETWORK.sendToClientsAround((ServerLevel) level, centre, 40,
                            new SendSparkPacket(centre, SendSparkPacket.SparkSize.SMALL));
                }
                return;
            }
        }
        super.postTick(results);
    }
}

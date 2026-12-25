package com.eithriela.reconstructingscience.compat.electroenergetics;

import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNodeConnection;
import com.george_vi.electroenergetics.simulation.infrastructure.InWorldNodeData;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;

/**
 * What this mod's wired blocks do with their pins, the same as Electro Energetics' own simple devices
 * ({@code SimpleElectricalDeviceBlock}, which they cannot extend).
 */
final class WirePins {
    private WirePins() {
    }

    /** From {@code onPlace}, so also after a change of the block's state: {@link #register} on the next tick. */
    static void scheduleRegistration(Level level, BlockPos pos, Block block) {
        if (!level.getBlockTicks().hasScheduledTick(pos, block)) level.scheduleTick(pos, block, 1);
    }

    /** From the block's scheduled tick. */
    static void register(ElectricalDeviceBlock<?> block, BlockState state, ServerLevel level, BlockPos pos) {
        InfrastructureSavedData.load(level)
                .registerOrUpdateNodes(pos, new ArrayList<>(block.getNodePositions(level, pos, state).keySet()));
    }

    /** From {@code playerWillDestroy}: in creative, wires go without dropping their items. */
    static void removeInCreative(Level level, BlockPos pos, Player player) {
        if (!(level instanceof ServerLevel serverLevel) || !player.isCreative()) return;
        InfrastructureSavedData infrastructure = InfrastructureSavedData.load(serverLevel);
        for (InWorldNodeData node : infrastructure.getNodesAt(pos)) {
            for (InWorldNodeConnection connection : infrastructure.getConnections(node)) {
                infrastructure.removeConnection(connection);
            }
        }
    }
}

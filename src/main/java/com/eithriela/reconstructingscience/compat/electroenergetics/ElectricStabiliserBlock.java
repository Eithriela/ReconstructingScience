package com.eithriela.reconstructingscience.compat.electroenergetics;

import com.eithriela.reconstructingscience.block.stabiliser.MagneticParticleStabiliserBlock;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNodeConnection;
import com.george_vi.electroenergetics.simulation.infrastructure.InWorldNodeData;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Magnetic Particle Stabiliser when Create: Electro Energetics is installed: a {@link StabiliserDevice} with two
 * wire pins on its back, where the copper pins are on the model. Placing it, or a change of its state, registers the
 * pins with Electro Energetics on the next tick, the same as Electro Energetics' own simple devices
 * ({@code SimpleElectricalDeviceBlock}).
 */
public class ElectricStabiliserBlock extends MagneticParticleStabiliserBlock
        implements ElectricalDeviceBlock<StabiliserDevice>, IWrenchable {
    public static final MapCodec<ElectricStabiliserBlock> CODEC = simpleCodec(ElectricStabiliserBlock::new);

    /** The pins on the model, in pixels with the block facing up: on the base, either side of the centre. */
    private static final double[][] PINS = {{3, 0.5, 8}, {13, 0.5, 8}};

    public ElectricStabiliserBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    public SimulatedDeviceType<StabiliserDevice> getDevice() {
        return ElectroEnergeticsContent.STABILISER.get();
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return Map.of(0, getNodePosition(level, pos, state, 0), 1, getNodePosition(level, pos, state, 1));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int node) {
        Direction facing = state.getValue(FACING);
        double[] pin = PINS[node == 1 ? 1 : 0];
        return rotate(facing, pin[0], pin[1], pin[2]).scale(1.0 / 16.0);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, 1);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        List<Integer> nodes = new ArrayList<>(getNodePositions(level, pos, state).keySet());
        InfrastructureSavedData.load(level).registerOrUpdateNodes(pos, nodes);
        super.tick(state, level, pos, random);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        // As Electro Energetics' own devices: in creative, wires go without dropping their items.
        if (level instanceof ServerLevel serverLevel && player.isCreative()) {
            InfrastructureSavedData infrastructure = InfrastructureSavedData.load(serverLevel);
            for (InWorldNodeData node : infrastructure.getNodesAt(pos)) {
                for (InWorldNodeConnection connection : infrastructure.getConnections(node)) {
                    infrastructure.removeConnection(connection);
                }
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        removeWiresByPlayer(context.getPlayer(), context.getLevel(), context.getClickedPos());
        return IWrenchable.super.onSneakWrenched(state, context);
    }
}

package com.eithriela.reconstructingscience.compat.electroenergetics;

import com.eithriela.reconstructingscience.block.collider.ParticleColliderSectionBlock;
import com.eithriela.reconstructingscience.block.field.FieldGeneratorBlock;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

/**
 * The Particle Collider Section when Create: Electro Energetics is installed: a {@link ColliderSectionDevice}
 * with two wire pins on its outer side, on top of the two coolant pipes of the model.
 */
public class ElectricColliderSectionBlock extends ParticleColliderSectionBlock
        implements ElectricalDeviceBlock<ColliderSectionDevice>, IWrenchable {
    public static final MapCodec<ElectricColliderSectionBlock> CODEC = simpleCodec(ElectricColliderSectionBlock::new);

    /** The tops of the pipes on the model, in pixels with the block facing north. */
    private static final double[][] PINS = {{3.25, 9.6, 14.3}, {12.75, 9.6, 14.3}};

    public ElectricColliderSectionBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    public SimulatedDeviceType<ColliderSectionDevice> getDevice() {
        return ElectroEnergeticsContent.COLLIDER_SECTION.get();
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return Map.of(0, getNodePosition(level, pos, state, 0), 1, getNodePosition(level, pos, state, 1));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int node) {
        double[] pin = PINS[node == 1 ? 1 : 0];
        return FieldGeneratorBlock.rotate(state.getValue(FACING), pin[0], pin[1], pin[2]).scale(1.0 / 16.0);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        WirePins.scheduleRegistration(level, pos, this);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        WirePins.register(this, state, level, pos);
        super.tick(state, level, pos, random);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        WirePins.removeInCreative(level, pos, player);
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        removeWiresByPlayer(context.getPlayer(), context.getLevel(), context.getClickedPos());
        return IWrenchable.super.onSneakWrenched(state, context);
    }
}

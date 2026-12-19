package com.eithriela.reconstructingscience.compat.electroenergetics;

import com.george_vi.electroenergetics.CEETags;
import com.george_vi.electroenergetics.content.bulb.BulbBlock;
import com.george_vi.electroenergetics.content.bulb.BulbBlockEntity;
import com.george_vi.electroenergetics.content.bulb.BulbDevice;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.AllSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A coloured copy of Electro Energetics' Bulb. Electro Energetics' own bulb turns into a separate Broken Bulb block when
 * it burns out, and back into a Bulb when repaired; this one keeps its block and sets {@link #BROKEN} instead, so a
 * repaired bulb keeps its colour. Everything else (wiring, light, overheating, mob spawn prevention, shapes, rotation,
 * oil and water logging) is inherited from {@link BulbBlock}.
 */
public class ColouredBulbBlock extends BulbBlock {
    public static final MapCodec<ColouredBulbBlock> CODEC = simpleCodec(ColouredBulbBlock::new);
    public static final BooleanProperty BROKEN = BooleanProperty.create("broken");

    public ColouredBulbBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BROKEN);
    }

    @Override
    public SimulatedDeviceType<BulbDevice> getDevice() {
        return ElectroEnergeticsContent.COLOURED_BULB_DEVICE.get();
    }

    @Override
    public BlockEntityType<? extends BulbBlockEntity> getBlockEntityType() {
        return ElectroEnergeticsContent.COLOURED_BULB_ENTITY.get();
    }

    @Override
    public CompoundTag getDefaultDeviceData(Level level, BlockPos pos, BlockState state) {
        CompoundTag tag = new CompoundTag();
        if (state.getValue(BROKEN)) tag.putBoolean("Destroyed", true);
        return tag;
    }

    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(BROKEN) ? 0 : state.getValue(LIGHT);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        // BulbBlock sets the device's destroyed flag from its block; here it comes from the state.
        BlockState result = super.updateShape(state, direction, neighborState, level, pos, neighborPos);
        if (level instanceof ServerLevel serverLevel) {
            BulbDevice device = DevicesSavedData.load(serverLevel).getDevice(pos, BulbDevice.class);
            if (device != null) device.destroyed = state.getValue(BROKEN);
        }
        return result;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        // Repairing with copper wire, as Electro Energetics' Broken Bulb.
        if (!stack.is(CEETags.BULB_REPAIR_ITEM) || !state.getValue(BROKEN)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level instanceof ServerLevel serverLevel) {
            BulbDevice device = DevicesSavedData.load(serverLevel).getDevice(pos, BulbDevice.class);
            if (device != null) device.destroyed = false;
            AllSoundEvents.WRENCH_ROTATE.playOnServer(level, pos);
        }
        level.setBlockAndUpdate(pos, state.setValue(BROKEN, false));
        if (!player.isCreative()) stack.shrink(1);
        return ItemInteractionResult.SUCCESS;
    }
}

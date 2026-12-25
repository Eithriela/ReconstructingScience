package com.eithriela.reconstructingscience.block.weapon;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.Shapes;

/**
 * The Mining Laser: fires a steady beam along its facing while it is triggered. Its rear plate goes against the block it
 * was placed on. {@link #ACTIVE} is whether it is firing; it only switches the model's lights on.
 */
public class MiningLaserBlock extends WeaponBlock {
    public static final MapCodec<MiningLaserBlock> CODEC = simpleCodec(MiningLaserBlock::new);
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    public MiningLaserBlock(Properties properties) {
        super(properties, Shapes.or(
                Block.box(0, 0, 14, 16, 16, 16),
                Block.box(1, 1, 8, 15, 15, 14),
                Block.box(4, 1, 0, 12, 15, 8)));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false));
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ACTIVE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MiningLaserBlockEntity(pos, state);
    }
}

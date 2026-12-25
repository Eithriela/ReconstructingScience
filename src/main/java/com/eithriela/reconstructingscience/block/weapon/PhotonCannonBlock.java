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
import net.minecraft.world.phys.shapes.Shapes;

/**
 * The Photon Cannon: fires one shot per trigger, along its facing, or where the pilot looks in pilot mode. The model is
 * three blocks long (the barrel reaches one block forward, the tail one block back) and stands on a mount plate, so on
 * a floor it points the way its placer looks. The hitbox only covers its own block.
 */
public class PhotonCannonBlock extends WeaponBlock {
    public static final MapCodec<PhotonCannonBlock> CODEC = simpleCodec(PhotonCannonBlock::new);

    public PhotonCannonBlock(Properties properties) {
        super(properties, Shapes.or(
                Block.box(6, 0, 2, 10, 1, 14),
                Block.box(7, 1, 4, 9, 4, 12),
                Block.box(5, 5, 0, 11, 11, 4),
                Block.box(4, 4, 4, 12, 12, 16)));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /** Against a wall it points away from the wall, on a floor or ceiling the way the player looks. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction side = context.getClickedFace();
        return defaultBlockState().setValue(FACING,
                side.getAxis().isHorizontal() ? side : context.getHorizontalDirection());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PhotonCannonBlockEntity(pos, state);
    }
}

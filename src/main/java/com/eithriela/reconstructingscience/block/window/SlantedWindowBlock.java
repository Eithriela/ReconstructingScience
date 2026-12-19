package com.eithriela.reconstructingscience.block.window;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * The Slanted Window: a glass pane in a frame, tilted 22.5 degrees from vertical. It is placed like stairs: it faces
 * the way the player looks (the top of the pane leans away from them), and it is upside down when placed against
 * the underside of a block or the upper half of a side.
 * <p>
 * The model (facing south, bottom half) leans its top toward +z. The top half is that model mirrored vertically.
 */
public class SlantedWindowBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<SlantedWindowBlock> CODEC = simpleCodec(SlantedWindowBlock::new);
    public static final EnumProperty<Half> HALF = BlockStateProperties.HALF;

    /** Shapes by half, then by facing. Only the part of the frame inside the block's own cell. */
    private static final Map<Half, Map<Direction, VoxelShape>> SHAPES = new EnumMap<>(Half.class);

    static {
        for (Half half : Half.values()) {
            Map<Direction, VoxelShape> byFacing = new EnumMap<>(Direction.class);
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                byFacing.put(facing, makeShape(facing, half == Half.TOP));
            }
            SHAPES.put(half, byFacing);
        }
    }

    public SlantedWindowBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, Half.BOTTOM));
    }

    /**
     * Follows the frame in 4-pixel steps. In the south-facing model the frame's centre line is at
     * z = 1.82 + 0.414 y and it is about 4.4 pixels thick horizontally.
     */
    private static VoxelShape makeShape(Direction facing, boolean top) {
        VoxelShape shape = Shapes.empty();
        for (int y = 0; y < 16; y += 4) {
            double z1 = Math.max(0, 1.82 + 0.414 * y - 2.2);
            double z2 = Math.min(16, 1.82 + 0.414 * (y + 4) + 2.2);
            double y1 = top ? 16 - (y + 4) : y;
            double y2 = top ? 16 - y : y + 4;
            VoxelShape box = switch (facing) {
                case NORTH -> Block.box(0, y1, 16 - z2, 16, y2, 16 - z1);
                case EAST -> Block.box(z1, y1, 0, z2, y2, 16);
                case WEST -> Block.box(16 - z2, y1, 0, 16 - z1, y2, 16);
                default -> Block.box(0, y1, z1, 16, y2, z2);
            };
            shape = Shapes.or(shape, box);
        }
        return shape.optimize();
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        BlockPos pos = context.getClickedPos();
        boolean top = face == Direction.DOWN
                || (face != Direction.UP && context.getClickLocation().y - pos.getY() > 0.5);
        return defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection())
                .setValue(HALF, top ? Half.TOP : Half.BOTTOM);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(HALF)).get(state.getValue(FACING));
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}

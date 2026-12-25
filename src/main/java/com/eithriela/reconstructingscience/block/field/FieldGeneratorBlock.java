package com.eithriela.reconstructingscience.block.field;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * The Electromagnetic Field Generator: while it has power, no hostile mobs spawn in the 5x5 chunks around it
 * ({@link SpawnSuppression}). It takes FE on every side ({@link FieldGeneratorBlockEntity}). With Create: Electro
 * Energetics, the block is {@code compat.electroenergetics.ElectricFieldGeneratorBlock} instead, which adds two wire
 * pins and still takes FE.
 * <p>
 * {@link #POWERED} shows whether it got enough power this tick. The side with the terminal strip and the two copper pins
 * is its {@link #FACING}, which is toward the player who places it.
 */
public class FieldGeneratorBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<FieldGeneratorBlock> CODEC = simpleCodec(FieldGeneratorBlock::new);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            SHAPES.put(facing, Shapes.or(
                    box(facing, 0, 0, 0, 16, 5, 16), // base
                    box(facing, 0, 5, 3, 5, 15, 13), // the two coils
                    box(facing, 11, 5, 3, 16, 15, 13),
                    box(facing, 5, 8, 6, 7, 12, 10), // their poles
                    box(facing, 9, 8, 6, 11, 12, 10),
                    box(facing, 4, 5, 0, 12, 6, 4), // terminal strip
                    box(facing, 5, 6, 1, 7, 8, 3), // copper pins
                    box(facing, 9, 6, 1, 11, 8, 3)));
        }
    }

    public FieldGeneratorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POWERED, false));
    }

    /**
     * A point of the model, given in pixels as if the block faced north, moved to where it is for {@code facing}.
     * Matches the blockstate rotations.
     */
    public static Vec3 rotate(Direction facing, double x, double y, double z) {
        return switch (facing) {
            case EAST -> new Vec3(16 - z, y, x);
            case SOUTH -> new Vec3(16 - x, y, 16 - z);
            case WEST -> new Vec3(z, y, 16 - x);
            default -> new Vec3(x, y, z);
        };
    }

    private static VoxelShape box(Direction facing, double x0, double y0, double z0, double x1, double y1, double z1) {
        Vec3 a = rotate(facing, x0, y0, z0);
        Vec3 b = rotate(facing, x1, y1, z1);
        return Block.box(Math.min(a.x, b.x), y0, Math.min(a.z, b.z), Math.max(a.x, b.x), y1, Math.max(a.z, b.z));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FieldGeneratorBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.ELECTROMAGNETIC_FIELD_GENERATOR.get()) return null;
        return (lvl, pos, st, be) -> ((FieldGeneratorBlockEntity) be).serverTick();
    }
}

package com.eithriela.reconstructingscience.block.stabiliser;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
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
 * The Magnetic Particle Stabiliser: one of the four that a Pressure Stabilisation Chamber needs around it. Like the
 * Solar Panel it faces the side of the block it was placed against, in any of the six directions. Its back (the base
 * of the model, with the two copper pins) is the side opposite its facing; power comes in there.
 * <p>
 * Without Create: Electro Energetics it takes FE on its back ({@link MagneticParticleStabiliserBlockEntity}). With it,
 * the block is {@code compat.electroenergetics.ElectricStabiliserBlock} instead, which adds two wire pins on the back.
 * <p>
 * {@link #POWERED} shows whether it got enough power this tick; the chamber reads it.
 */
public class MagneticParticleStabiliserBlock extends DirectionalBlock implements EntityBlock {
    public static final MapCodec<MagneticParticleStabiliserBlock> CODEC = simpleCodec(MagneticParticleStabiliserBlock::new);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        for (Direction facing : Direction.values()) {
            // Facing up: the base plate and the coil column above it.
            SHAPES.put(facing, Shapes.or(
                    box(facing, 0, 0, 0, 16, 2, 16),
                    box(facing, 2, 2, 2, 14, 16, 14)));
        }
    }

    public MagneticParticleStabiliserBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(POWERED, false));
    }

    /**
     * A point of the model, given in pixels as if the block faced up, moved to where it is for {@code facing}. Matches
     * the blockstate rotations (the same as the Solar Panel's).
     */
    public static Vec3 rotate(Direction facing, double x, double y, double z) {
        return switch (facing) {
            case UP -> new Vec3(x, y, z);
            case DOWN -> new Vec3(x, 16 - y, 16 - z);
            case NORTH -> new Vec3(x, z, 16 - y);
            case SOUTH -> new Vec3(16 - x, z, y);
            case EAST -> new Vec3(y, z, x);
            case WEST -> new Vec3(16 - y, z, 16 - x);
        };
    }

    private static VoxelShape box(Direction facing, double x0, double y0, double z0, double x1, double y1, double z1) {
        Vec3 a = rotate(facing, x0, y0, z0);
        Vec3 b = rotate(facing, x1, y1, z1);
        return Block.box(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z),
                Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z));
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MagneticParticleStabiliserBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.MAGNETIC_PARTICLE_STABILISER.get()) return null;
        return (lvl, pos, st, be) -> ((MagneticParticleStabiliserBlockEntity) be).serverTick();
    }
}

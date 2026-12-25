package com.eithriela.reconstructingscience.block.collider;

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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Particle Collider Section: a quarter of the ring around a {@link ParticleColliderInterfaceBlock}. It takes FE on
 * every side ({@link ParticleColliderSectionBlockEntity}). With Create: Electro Energetics, the block is
 * {@code compat.electroenergetics.ElectricColliderSectionBlock} instead, which adds two wire pins and still takes FE.
 * <p>
 * {@link #FACING} is the side with the lens, which has to point at the interface two blocks away. Placed there, the
 * section turns to the interface by itself, otherwise toward the player. {@link #POWERED} shows whether it got enough
 * power this tick.
 */
public class ParticleColliderSectionBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<ParticleColliderSectionBlock> CODEC = simpleCodec(ParticleColliderSectionBlock::new);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    // The model's arms reach into the neighbouring blocks, the hitbox does not.
    private static final VoxelShape SHAPE_Z = Shapes.or(
            Block.box(0, 0, 1, 16, 15, 15), Block.box(3, 3, 0, 13, 13, 16));
    private static final VoxelShape SHAPE_X = Shapes.or(
            Block.box(1, 0, 0, 15, 15, 16), Block.box(0, 3, 3, 16, 13, 13));

    public ParticleColliderSectionBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POWERED, false));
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
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos centre = context.getClickedPos().relative(side, ParticleColliderInterfaceBlockEntity.SECTION_DISTANCE);
            if (context.getLevel().getBlockState(centre).getBlock() instanceof ParticleColliderInterfaceBlock) {
                return defaultBlockState().setValue(FACING, side);
            }
        }
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? SHAPE_Z : SHAPE_X;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ParticleColliderSectionBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.PARTICLE_COLLIDER_SECTION.get()) return null;
        return (lvl, pos, st, be) -> ((ParticleColliderSectionBlockEntity) be).serverTick();
    }
}

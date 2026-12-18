package com.eithriela.reconstructingscience.block.cable;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;

import java.util.Map;

/**
 * The Power Cable: a 4-pixel cable that joins other cables and any block that has an FE capability on the facing side
 * (Solar Panels, the back of Create: Electro Energetics' Converter, other mods' machines). Connected cables form one
 * {@link CableNetwork} that moves FE between its endpoints with no rate limit and no buffer.
 * <p>
 * Each side's connection is a block state property, so the model and shape follow it. The network's endpoints are the
 * connected non-cable sides, so a change of connection rebuilds the network.
 */
public class PowerCableBlock extends Block implements EntityBlock {
    public static final MapCodec<PowerCableBlock> CODEC = simpleCodec(PowerCableBlock::new);
    public static final Map<Direction, BooleanProperty> PROPERTY_BY_DIRECTION = PipeBlock.PROPERTY_BY_DIRECTION;

    /** One shape per combination of connected sides, indexed by a bit mask of {@link Direction#get3DDataValue()}. */
    private static final VoxelShape[] SHAPES = new VoxelShape[64];

    static {
        VoxelShape core = Block.box(6, 6, 6, 10, 10, 10);
        VoxelShape[] arms = new VoxelShape[6];
        arms[Direction.DOWN.get3DDataValue()] = Block.box(6, 0, 6, 10, 6, 10);
        arms[Direction.UP.get3DDataValue()] = Block.box(6, 10, 6, 10, 16, 10);
        arms[Direction.NORTH.get3DDataValue()] = Block.box(6, 6, 0, 10, 10, 6);
        arms[Direction.SOUTH.get3DDataValue()] = Block.box(6, 6, 10, 10, 10, 16);
        arms[Direction.WEST.get3DDataValue()] = Block.box(0, 6, 6, 6, 10, 10);
        arms[Direction.EAST.get3DDataValue()] = Block.box(10, 6, 6, 16, 10, 10);
        for (int mask = 0; mask < 64; mask++) {
            VoxelShape shape = core;
            for (int i = 0; i < 6; i++) {
                if ((mask & (1 << i)) != 0) shape = Shapes.or(shape, arms[i]);
            }
            SHAPES[mask] = shape.optimize();
        }
    }

    public PowerCableBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any();
        for (BooleanProperty property : PROPERTY_BY_DIRECTION.values()) state = state.setValue(property, false);
        registerDefaultState(state);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PROPERTY_BY_DIRECTION.values().toArray(BooleanProperty[]::new));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState state = defaultBlockState();
        for (Direction side : Direction.values()) {
            BlockPos neighbourPos = pos.relative(side);
            state = state.setValue(PROPERTY_BY_DIRECTION.get(side),
                    connectsTo(level, neighbourPos, level.getBlockState(neighbourPos), side));
        }
        return state;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbourState, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        return state.setValue(PROPERTY_BY_DIRECTION.get(side), connectsTo(level, neighbourPos, neighbourState, side));
    }

    /**
     * Whether a cable joins the block at {@code neighbourPos}, which lies on its {@code side}: another cable always,
     * any other block if it offers FE on the face that touches the cable.
     */
    private static boolean connectsTo(LevelAccessor level, BlockPos neighbourPos, BlockState neighbourState,
                                      Direction side) {
        if (neighbourState.getBlock() instanceof PowerCableBlock) return true;
        if (neighbourState.isAir() || !(level instanceof Level realLevel)) return false;
        return realLevel.getCapability(Capabilities.EnergyStorage.BLOCK, neighbourPos, side.getOpposite()) != null;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level.isClientSide) return;
        if (oldState.is(this)) {
            // Only a connection changed: the set of endpoints is different.
            if (level.getBlockEntity(pos) instanceof PowerCableBlockEntity cable) cable.invalidateNetwork();
        } else {
            // A new cable may join or merge the networks around it.
            PowerCableBlockEntity.invalidateAdjacentNetworks(level, pos);
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int mask = 0;
        for (Direction side : Direction.values()) {
            if (state.getValue(PROPERTY_BY_DIRECTION.get(side))) mask |= 1 << side.get3DDataValue();
        }
        return SHAPES[mask];
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PowerCableBlockEntity(pos, state);
    }
}

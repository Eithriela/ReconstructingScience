package com.eithriela.reconstructingscience.block.warp;

import com.eithriela.reconstructingscience.network.WarpCoreOpenPayload;
import com.eithriela.reconstructingscience.space.WarpDrive;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The Warp Core: moves the ship it is on to another star system. Right-click opens a GUI listing the star systems
 * (every space dimension); a rising redstone signal then warps the ship, with everyone aboard, to the selected one.
 * See {@link WarpDrive}.
 */
public class WarpCoreBlock extends Block implements EntityBlock {
    public static final MapCodec<WarpCoreBlock> CODEC = simpleCodec(WarpCoreBlock::new);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 0, 0, 16, 2, 16),
            Block.box(0, 14, 0, 16, 16, 16),
            Block.box(1, 2, 1, 3, 14, 3),
            Block.box(1, 2, 13, 3, 14, 15),
            Block.box(13, 2, 1, 15, 14, 3),
            Block.box(13, 2, 13, 15, 14, 15),
            Block.box(6, 6, 6, 10, 10, 10));

    public WarpCoreBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(POWERED, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(POWERED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // Placing it next to a powered block does not warp: only a signal that turns on afterwards does.
        return defaultBlockState().setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hitResult) {
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof WarpCoreBlockEntity core) {
            // The server knows every dimension and its type; the client only knows the one it is in.
            PacketDistributor.sendToPlayer(serverPlayer, new WarpCoreOpenPayload(pos,
                    WarpDrive.starSystems(serverLevel.getServer()), core.getDestinationId()));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                   BlockPos neighborPos, boolean movedByPiston) {
        if (level.isClientSide) return;
        boolean powered = level.hasNeighborSignal(pos);
        if (powered == state.getValue(POWERED)) return;
        level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS);
        if (powered && level instanceof ServerLevel serverLevel) {
            WarpDrive.request(serverLevel, pos);
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WarpCoreBlockEntity(pos, state);
    }
}

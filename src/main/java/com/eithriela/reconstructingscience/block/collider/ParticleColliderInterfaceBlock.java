package com.eithriela.reconstructingscience.block.collider;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.client.ClientHooks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * The Particle Collider Interface: the middle of the Particle Collider. It turns two items into one
 * ({@link ParticleColliderInterfaceBlockEntity}) while the four {@link ParticleColliderSectionBlock}s around it have
 * power. {@link #ACTIVE} is on while it does, and starts its sound on clients.
 * <p>
 * Hoppers, funnels and chutes put the materials in and take the results out, on every side. By hand: right-click with a
 * material to put it in, right-click with an empty hand to take the results out, sneak-right-click with an empty hand
 * to take the unprocessed materials back.
 */
public class ParticleColliderInterfaceBlock extends Block implements EntityBlock {
    public static final MapCodec<ParticleColliderInterfaceBlock> CODEC = simpleCodec(ParticleColliderInterfaceBlock::new);
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    /** The claws of the model reach a little outside the block, the hitbox does not. */
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 0, 0, 16, 2.5, 16), // base
            Block.box(4, 2.5, 4, 12, 12, 12), // pedestal, coils and core
            Block.box(0, 2.5, 0, 3, 14, 3), // the four claws
            Block.box(13, 2.5, 0, 16, 14, 3),
            Block.box(0, 2.5, 13, 3, 14, 16),
            Block.box(13, 2.5, 13, 16, 14, 16));

    public ParticleColliderInterfaceBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ACTIVE, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ACTIVE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!ParticleColliderInterfaceBlockEntity.isInput(stack)
                || !(level.getBlockEntity(pos) instanceof ParticleColliderInterfaceBlockEntity collider)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            ItemStack rest = collider.insertInput(stack.copy());
            if (!player.getAbilities().instabuild) player.setItemInHand(hand, rest);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        // Also reached with an item that has no use on blocks, so check the hand.
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof ParticleColliderInterfaceBlockEntity collider)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            List<ItemStack> taken = player.isShiftKeyDown() ? collider.takeInputs() : collider.takeOutput();
            for (ItemStack stack : taken) {
                if (!player.getInventory().add(stack)) player.drop(stack, false);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())
                && level.getBlockEntity(pos) instanceof ParticleColliderInterfaceBlockEntity collider) {
            collider.dropContents();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ParticleColliderInterfaceBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (type != ModBlockEntities.PARTICLE_COLLIDER_INTERFACE.get()) return null;
        if (level.isClientSide) {
            return (lvl, pos, st, be) -> ClientHooks.colliderSound((ParticleColliderInterfaceBlockEntity) be);
        }
        return (lvl, pos, st, be) -> ((ParticleColliderInterfaceBlockEntity) be).serverTick();
    }
}

package com.eithriela.reconstructingscience.block.stabiliser;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * The Pressure Stabilisation Chamber: turns Metallic Hydrogen into Stabilised Metallic Hydrogen, crushed raw platinum
 * into a platinum ingot and raw iridium, and Substrate Precursor into Substrate
 * ({@link PressureStabilisationChamberBlockEntity}), while at least four powered Magnetic Particle Stabilisers stand
 * around it, each two blocks away on a different side.
 * <p>
 * Hoppers, funnels and chutes put the material in and take the products out. By hand: right-click with the material to
 * put it in, right-click with an empty hand to take the products out, sneak-right-click with an empty hand to take the
 * unprocessed material back.
 */
public class PressureStabilisationChamberBlock extends Block implements EntityBlock {
    public static final MapCodec<PressureStabilisationChamberBlock> CODEC = simpleCodec(PressureStabilisationChamberBlock::new);

    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 0, 0, 16, 2, 16),
            Block.box(1, 2, 1, 15, 16, 15));

    public PressureStabilisationChamberBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!PressureStabilisationChamberBlockEntity.isInput(stack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!(level.getBlockEntity(pos) instanceof PressureStabilisationChamberBlockEntity chamber)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            ItemStack rest = chamber.insertInput(stack.copy());
            if (!player.getAbilities().instabuild) player.setItemInHand(hand, rest);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        // Also reached with an item that has no use on blocks, so check the hand.
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof PressureStabilisationChamberBlockEntity chamber)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            List<ItemStack> taken = player.isShiftKeyDown() ? List.of(chamber.takeInput()) : chamber.takeOutputs();
            for (ItemStack stack : taken) {
                if (!stack.isEmpty() && !player.getInventory().add(stack)) player.drop(stack, false);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof PressureStabilisationChamberBlockEntity chamber) {
            chamber.dropContents();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PressureStabilisationChamberBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.PRESSURE_STABILISATION_CHAMBER.get()) return null;
        return (lvl, pos, st, be) -> ((PressureStabilisationChamberBlockEntity) be).serverTick();
    }
}

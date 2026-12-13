package com.eithriela.reconstructingscience.block.monitor;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * A thin, tiltable advanced monitor. Right-click with a Create wrench to turn it 15 degrees clockwise (seen from
 * above); shift-right-click to tilt the display 15 degrees upwards. Right-clicking the display with anything else
 * sends a {@code monitor_touch} event, like CC: Tweaked's advanced monitor.
 * <p>
 * The block has no chunk-mesh model: arbitrary 15 degree rotations can't be expressed in a blockstate, so
 * {@code FlatscreenMonitorRenderer} draws the rotated model and the terminal.
 */
public class FlatscreenMonitorBlock extends Block implements EntityBlock, IWrenchable {
    public static final MapCodec<FlatscreenMonitorBlock> CODEC = simpleCodec(FlatscreenMonitorBlock::new);

    public static final int YAW_STEPS = 24;
    /** Pitch runs from -90 degrees (value 0, facing down) to +90 degrees (value 12, facing up). */
    public static final int PITCH_VALUES = 13;
    /** The pitch value of an upright screen. */
    public static final int PITCH_LEVEL = 6;

    /** Turn of the screen, clockwise from north seen from above, in 15 degree steps. */
    public static final IntegerProperty YAW = IntegerProperty.create("yaw", 0, YAW_STEPS - 1);
    /** Upward tilt of the screen in 15 degree steps, offset by {@link #PITCH_LEVEL}. */
    public static final IntegerProperty PITCH = IntegerProperty.create("pitch", 0, PITCH_VALUES - 1);

    public FlatscreenMonitorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(YAW, 0).setValue(PITCH, PITCH_LEVEL));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(YAW, PITCH);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // Face the player.
        return defaultBlockState().setValue(YAW, yawSteps(context.getHorizontalDirection().getOpposite()));
    }

    /** The yaw value at which the display faces the given horizontal direction. */
    private static int yawSteps(Direction facing) {
        // toYRot: south 0, west 90, north 180, east 270. Our yaw: north 0, east 90, south 180, west 270.
        int degrees = (Math.round(facing.toYRot()) + 180) % 360;
        return degrees / (int) FlatscreenGeometry.DEGREES_PER_STEP;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        int quarterTurns = switch (rotation) {
            case NONE -> 0;
            case CLOCKWISE_90 -> 1;
            case CLOCKWISE_180 -> 2;
            case COUNTERCLOCKWISE_90 -> 3;
        };
        return state.setValue(YAW, (state.getValue(YAW) + quarterTurns * YAW_STEPS / 4) % YAW_STEPS);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FlatscreenGeometry.shape(state);
    }

    /**
     * Every face supports attachments as if the block were full, whatever the tilt. CC: Tweaked's wired modems need
     * a face that is sturdy at its centre, which the thin screen otherwise isn't on most sides.
     */
    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.block();
    }

    // Wrench handling

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        // Let the wrench's own useOn run, which calls onWrenched/onSneakWrenched below, instead of touching the
        // display.
        if (stack.getItem() instanceof WrenchItem) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return tilt(state, context, state.cycle(YAW));
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        // Past straight up, the screen wraps round to facing straight down.
        return tilt(state, context, state.cycle(PITCH));
    }

    private static InteractionResult tilt(BlockState state, UseOnContext context, BlockState tilted) {
        Level level = context.getLevel();
        if (!level.isClientSide) {
            BlockPos pos = context.getClickedPos();
            level.setBlock(pos, tilted, Block.UPDATE_ALL);
            IWrenchable.playRotateSound(level, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // Touch handling

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (player.isCrouching()) return InteractionResult.PASS;

        Vec2 touch = FlatscreenGeometry.hitDisplay(state, pos, player.getEyePosition(), player.getViewVector(1f));
        if (touch == null) return InteractionResult.PASS;

        if (!level.isClientSide && level.getBlockEntity(pos) instanceof FlatscreenMonitorBlockEntity monitor) {
            monitor.touch(touch.x, touch.y);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // Block entity

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FlatscreenMonitorBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.FLATSCREEN_MONITOR.get()) return null;
        return (lvl, pos, st, be) -> ((FlatscreenMonitorBlockEntity) be).serverTick();
    }
}

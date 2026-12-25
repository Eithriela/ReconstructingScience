package com.eithriela.reconstructingscience.block.weapon;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * An energy weapon: the {@link MiningLaserBlock} or the {@link PhotonCannonBlock}. It shoots along its facing, which a
 * wrench can turn in any of the six directions. What it does is in {@link WeaponBlockEntity}.
 */
public abstract class WeaponBlock extends DirectionalBlock implements EntityBlock, IWrenchable {
    private final Map<Direction, VoxelShape> shapes;

    /** @param north the hitbox when facing north, inside the block's own cell */
    protected WeaponBlock(Properties properties, VoxelShape north) {
        super(properties);
        shapes = rotations(north);
    }

    /** The shape for each facing, from the shape facing north. Matches the blockstate rotations. */
    private static Map<Direction, VoxelShape> rotations(VoxelShape north) {
        Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);
        for (Direction facing : Direction.values()) {
            VoxelShape[] rotated = {Shapes.empty()};
            north.forAllBoxes((x1, y1, z1, x2, y2, z2) -> {
                VoxelShape box = switch (facing) {
                    case NORTH -> Shapes.box(x1, y1, z1, x2, y2, z2);
                    case EAST -> Shapes.box(1 - z2, y1, x1, 1 - z1, y2, x2);
                    case SOUTH -> Shapes.box(1 - x2, y1, 1 - z2, 1 - x1, y2, 1 - z1);
                    case WEST -> Shapes.box(z1, y1, 1 - x2, z2, y2, 1 - x1);
                    case UP -> Shapes.box(x1, 1 - z2, y1, x2, 1 - z1, y2);
                    case DOWN -> Shapes.box(x1, z1, 1 - y2, x2, z2, 1 - y1);
                };
                rotated[0] = Shapes.or(rotated[0], box);
            });
            shapes.put(facing, rotated[0].optimize());
        }
        return shapes;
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
        return shapes.get(state.getValue(FACING));
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                   BlockPos neighborPos, boolean movedByPiston) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof WeaponBlockEntity weapon) {
            weapon.onRedstone(level.hasNeighborSignal(pos));
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof WeaponBlockEntity weapon) {
            weapon.onBroken();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return (lvl, pos, st, be) -> {
            if (be instanceof WeaponBlockEntity weapon) weapon.serverTick();
        };
    }
}

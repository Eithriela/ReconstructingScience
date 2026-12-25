package com.eithriela.reconstructingscience.block.control;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * A device that works together with one Control Terminal: the Control Seat, the Warp Core and the weapons. It remembers
 * which terminal it is bound to, as an offset from itself (see {@link ControlTerminalBlockEntity} for why offsets). The
 * terminal also remembers the device. Both sides must agree for the link to count, so a device bound to a second
 * terminal stops working with the first. A terminal has at most one seat and one Warp Core, but any number of weapons.
 */
public abstract class TerminalDeviceBlockEntity extends BlockEntity {
    private static final String TAG_TERMINAL = "terminal";

    @Nullable
    private BlockPos terminal;

    protected TerminalDeviceBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Nullable
    public BlockPos getTerminalPos() {
        return terminal == null ? null : worldPosition.offset(terminal);
    }

    void setTerminalPos(@Nullable BlockPos pos) {
        terminal = pos == null ? null : pos.subtract(worldPosition);
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (terminal != null) tag.putLong(TAG_TERMINAL, terminal.asLong());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        terminal = tag.contains(TAG_TERMINAL) ? BlockPos.of(tag.getLong(TAG_TERMINAL)) : null;
    }
}

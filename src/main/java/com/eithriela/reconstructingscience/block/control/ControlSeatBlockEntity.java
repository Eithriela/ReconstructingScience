package com.eithriela.reconstructingscience.block.control;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Remembers which Control Terminal a Control Seat is bound to, as an offset from the seat (see
 * {@link ControlTerminalBlockEntity} for why offsets). The terminal also remembers the seat. Both sides must agree for
 * the link to count, so a seat bound to a second terminal stops working with the first.
 */
public class ControlSeatBlockEntity extends BlockEntity {
    private static final String TAG_TERMINAL = "terminal";

    @Nullable
    private BlockPos terminal;

    public ControlSeatBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CONTROL_SEAT.get(), pos, state);
    }

    @Nullable
    public BlockPos getTerminalPos() {
        return terminal == null ? null : worldPosition.offset(terminal);
    }

    public void setTerminalPos(@Nullable BlockPos pos) {
        terminal = pos == null ? null : pos.subtract(worldPosition);
        setChanged();
    }

    /** The terminal this seat is bound to, if it exists and is bound back to this seat. */
    @Nullable
    public ControlTerminalBlockEntity getTerminal() {
        BlockPos pos = getTerminalPos();
        if (pos == null || level == null) return null;
        return ThrusterDriver.blockEntityAt(level, pos) instanceof ControlTerminalBlockEntity terminalBe
                && worldPosition.equals(terminalBe.getSeatPos()) ? terminalBe : null;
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

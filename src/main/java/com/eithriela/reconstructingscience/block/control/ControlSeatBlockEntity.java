package com.eithriela.reconstructingscience.block.control;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** The Control Seat's link to its Control Terminal. */
public class ControlSeatBlockEntity extends TerminalDeviceBlockEntity {
    public ControlSeatBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CONTROL_SEAT.get(), pos, state);
    }

    /** The terminal this seat is bound to, if it exists and is bound back to this seat. */
    @Nullable
    public ControlTerminalBlockEntity getTerminal() {
        BlockPos pos = getTerminalPos();
        if (pos == null || level == null) return null;
        return ThrusterDriver.blockEntityAt(level, pos) instanceof ControlTerminalBlockEntity terminal
                && worldPosition.equals(terminal.getSeatPos()) ? terminal : null;
    }
}

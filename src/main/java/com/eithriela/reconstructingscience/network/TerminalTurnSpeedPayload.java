package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client to server: the pilot mode turn speed slider of the Control Terminal GUI was moved. */
public record TerminalTurnSpeedPayload(BlockPos pos, float turnSpeed) implements CustomPacketPayload {
    public static final Type<TerminalTurnSpeedPayload> TYPE = new Type<>(ReconstructingScience.id("terminal_turn_speed"));
    public static final StreamCodec<ByteBuf, TerminalTurnSpeedPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, TerminalTurnSpeedPayload::pos,
            ByteBufCodecs.FLOAT, TerminalTurnSpeedPayload::turnSpeed,
            TerminalTurnSpeedPayload::new);

    @Override
    public Type<TerminalTurnSpeedPayload> type() {
        return TYPE;
    }

    static void handle(TerminalTurnSpeedPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        ControlTerminalBlockEntity terminal = TerminalModePayload.terminalInReach(player, payload.pos());
        // The terminal clamps the value to its range.
        if (terminal != null) terminal.setTurnSpeed(payload.turnSpeed());
    }
}

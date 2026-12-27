package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

/** Client to server: an on/off button of the Control Terminal GUI was pressed. */
public record TerminalModePayload(BlockPos pos, Mode mode, boolean enabled) implements CustomPacketPayload {
    public enum Mode {ANTI_GRAVITY, PILOT, FREE_ROLL}

    public static final Type<TerminalModePayload> TYPE = new Type<>(ReconstructingScience.id("terminal_mode"));
    public static final StreamCodec<ByteBuf, TerminalModePayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, TerminalModePayload::pos,
            ByteBufCodecs.idMapper(i -> Mode.values()[Math.floorMod(i, Mode.values().length)], Mode::ordinal),
            TerminalModePayload::mode,
            ByteBufCodecs.BOOL, TerminalModePayload::enabled,
            TerminalModePayload::new);

    @Override
    public Type<TerminalModePayload> type() {
        return TYPE;
    }

    /** The terminal at a position, if the player is close enough to be using its GUI. */
    @Nullable
    static ControlTerminalBlockEntity terminalInReach(ServerPlayer player, BlockPos pos) {
        return ThrusterDriver.blockEntityAt(player.level(), pos) instanceof ControlTerminalBlockEntity terminal
                && terminal.isInReach(player) ? terminal : null;
    }

    static void handle(TerminalModePayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        ControlTerminalBlockEntity terminal = terminalInReach(player, payload.pos());
        if (terminal == null) return;
        switch (payload.mode()) {
            case ANTI_GRAVITY -> terminal.setAntiGravity(payload.enabled());
            case PILOT -> terminal.setPilot(payload.enabled());
            case FREE_ROLL -> terminal.setFreeRoll(payload.enabled());
        }
    }
}

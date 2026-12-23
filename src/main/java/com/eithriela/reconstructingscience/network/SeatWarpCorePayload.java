package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import com.eithriela.reconstructingscience.block.warp.WarpCoreBlockEntity;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client to server: the player pressed the star map key while sitting in a Control Seat. */
public record SeatWarpCorePayload() implements CustomPacketPayload {
    public static final SeatWarpCorePayload INSTANCE = new SeatWarpCorePayload();
    public static final Type<SeatWarpCorePayload> TYPE = new Type<>(ReconstructingScience.id("seat_warp_core"));
    public static final StreamCodec<ByteBuf, SeatWarpCorePayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<SeatWarpCorePayload> type() {
        return TYPE;
    }

    static void handle(SeatWarpCorePayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (!(player.getVehicle() instanceof SeatEntity)) return;
        ControlTerminalBlockEntity terminal = PilotTogglePayload.seatedTerminal(player);
        WarpCoreBlockEntity core = terminal == null ? null : terminal.getWarpCore();
        if (core == null) {
            player.displayClientMessage(Component.translatable(terminal == null
                    ? "message.reconstructingscience.pilot.not_linked"
                    : "message.reconstructingscience.warp_core.not_linked").withStyle(ChatFormatting.RED), true);
            return;
        }
        WarpCoreOpenPayload.send(player, core, true);
    }
}

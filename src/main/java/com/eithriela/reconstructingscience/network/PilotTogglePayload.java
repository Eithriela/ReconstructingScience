package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.control.ControlSeatBlockEntity;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

/** Client to server: the pilot pressed the pilot mode key while sitting in a Control Seat. */
public record PilotTogglePayload() implements CustomPacketPayload {
    public static final PilotTogglePayload INSTANCE = new PilotTogglePayload();
    public static final Type<PilotTogglePayload> TYPE = new Type<>(ReconstructingScience.id("pilot_toggle"));
    public static final StreamCodec<ByteBuf, PilotTogglePayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<PilotTogglePayload> type() {
        return TYPE;
    }

    /** The terminal bound to the Control Seat the player sits in, or null. */
    @Nullable
    static ControlTerminalBlockEntity seatedTerminal(ServerPlayer player) {
        if (!(player.getVehicle() instanceof SeatEntity seat)) return null;
        if (!(ThrusterDriver.blockEntityAt(player.level(), seat.blockPosition()) instanceof ControlSeatBlockEntity seatBe)) {
            return null;
        }
        return seatBe.getTerminal();
    }

    static void handle(PilotTogglePayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (!(player.getVehicle() instanceof SeatEntity)) return;
        ControlTerminalBlockEntity terminal = seatedTerminal(player);
        if (terminal == null) {
            player.displayClientMessage(Component.translatable("message.reconstructingscience.pilot.not_linked")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        terminal.setPilot(!terminal.isPilot());
        player.displayClientMessage(CommonComponents.optionNameValue(
                Component.translatable("gui.reconstructingscience.control_terminal.pilot"),
                CommonComponents.optionStatus(terminal.isPilot())), true);
    }
}

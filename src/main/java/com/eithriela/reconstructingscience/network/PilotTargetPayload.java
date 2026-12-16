package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Client to server: the world direction the pilot wants the ship to face. Sent while pilot mode is on. */
public record PilotTargetPayload(Vector3f direction) implements CustomPacketPayload {
    public static final Type<PilotTargetPayload> TYPE = new Type<>(ReconstructingScience.id("pilot_target"));
    public static final StreamCodec<ByteBuf, PilotTargetPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VECTOR3F, PilotTargetPayload::direction,
            PilotTargetPayload::new);

    @Override
    public Type<PilotTargetPayload> type() {
        return TYPE;
    }

    static void handle(PilotTargetPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        ControlTerminalBlockEntity terminal = PilotTogglePayload.seatedTerminal(player);
        if (terminal != null) terminal.setPilotTarget(new Vector3d(payload.direction()));
    }
}

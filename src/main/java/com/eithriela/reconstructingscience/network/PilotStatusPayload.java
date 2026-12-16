package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.client.PilotClient;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Server to client: whether the player is piloting, that is sitting in a Control Seat whose terminal has pilot mode
 * on, and where that seat is. The client shows the target circle and steers the ship while it is.
 */
public record PilotStatusPayload(boolean active, BlockPos seat) implements CustomPacketPayload {
    public static final Type<PilotStatusPayload> TYPE = new Type<>(ReconstructingScience.id("pilot_status"));
    public static final StreamCodec<ByteBuf, PilotStatusPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, PilotStatusPayload::active,
            BlockPos.STREAM_CODEC, PilotStatusPayload::seat,
            PilotStatusPayload::new);

    @Override
    public Type<PilotStatusPayload> type() {
        return TYPE;
    }

    /** Runs on the client only. PilotClient is loaded when this first runs, never on a dedicated server. */
    static void handle(PilotStatusPayload payload, IPayloadContext context) {
        PilotClient.onStatus(payload.active(), payload.seat());
    }
}

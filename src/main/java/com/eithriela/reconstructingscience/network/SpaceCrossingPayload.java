package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.client.ClientHooks;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.UUID;

/**
 * Server to client, sent right before the player crosses between a planet's surface and space (see
 * {@link com.eithriela.reconstructingscience.space.SpaceTransfers}). The client keeps showing its last frame until the
 * new level is ready and the ship is drawn in it ({@link com.eithriela.reconstructingscience.client.CrossingHold}).
 *
 * @param ship the sub-levels crossing with the player (keeping their ids), or empty for a player on their own
 */
public record SpaceCrossingPayload(List<UUID> ship) implements CustomPacketPayload {
    public static final Type<SpaceCrossingPayload> TYPE = new Type<>(ReconstructingScience.id("space_crossing"));
    public static final StreamCodec<ByteBuf, SpaceCrossingPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()), SpaceCrossingPayload::ship,
            SpaceCrossingPayload::new);

    @Override
    public Type<SpaceCrossingPayload> type() {
        return TYPE;
    }

    /** Runs on the client only. */
    static void handle(SpaceCrossingPayload payload, IPayloadContext context) {
        ClientHooks.spaceCrossing(payload);
    }
}

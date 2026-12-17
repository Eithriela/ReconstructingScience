package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.client.ClientHooks;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.Optional;

/**
 * Server to client: open the GUI of the Warp Core at {@code pos}, listing the star systems it can warp to and the one
 * selected now.
 */
public record WarpCoreOpenPayload(BlockPos pos, List<ResourceLocation> systems, Optional<ResourceLocation> selected)
        implements CustomPacketPayload {
    public static final Type<WarpCoreOpenPayload> TYPE = new Type<>(ReconstructingScience.id("warp_core_open"));
    public static final StreamCodec<ByteBuf, WarpCoreOpenPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, WarpCoreOpenPayload::pos,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), WarpCoreOpenPayload::systems,
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), WarpCoreOpenPayload::selected,
            WarpCoreOpenPayload::new);

    @Override
    public Type<WarpCoreOpenPayload> type() {
        return TYPE;
    }

    /** Runs on the client only. */
    static void handle(WarpCoreOpenPayload payload, IPayloadContext context) {
        ClientHooks.openWarpCore(payload.pos(), payload.systems(), payload.selected().orElse(null));
    }
}

package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.warp.WarpCoreBlockEntity;
import com.eithriela.reconstructingscience.client.ClientHooks;
import com.eithriela.reconstructingscience.space.ModSpace;
import com.eithriela.reconstructingscience.space.StarMap;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.Optional;

/**
 * Server to client: open the GUI of the Warp Core at {@code pos}.
 *
 * @param stars    the star map
 * @param selected the star system selected now
 * @param current  the star system the player is in
 * @param fuelCapacity the most fuel the core can hold, which limits how far it can jump
 * @param fromSeat whether the player opened it from the Control Seat, so it works at any distance while they sit there
 */
public record WarpCoreOpenPayload(BlockPos pos, List<StarMap.Star> stars, Optional<ResourceLocation> selected,
                                  Optional<ResourceLocation> current, int fuelCapacity, boolean fromSeat)
        implements CustomPacketPayload {
    public static final Type<WarpCoreOpenPayload> TYPE = new Type<>(ReconstructingScience.id("warp_core_open"));
    public static final StreamCodec<ByteBuf, WarpCoreOpenPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, WarpCoreOpenPayload::pos,
            StarMap.Star.STREAM_CODEC.apply(ByteBufCodecs.list()), WarpCoreOpenPayload::stars,
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), WarpCoreOpenPayload::selected,
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), WarpCoreOpenPayload::current,
            ByteBufCodecs.VAR_INT, WarpCoreOpenPayload::fuelCapacity,
            ByteBufCodecs.BOOL, WarpCoreOpenPayload::fromSeat,
            WarpCoreOpenPayload::new);

    @Override
    public Type<WarpCoreOpenPayload> type() {
        return TYPE;
    }

    /** Opens a Warp Core's GUI for a player. The server knows every dimension and its type; the client does not. */
    public static void send(ServerPlayer player, WarpCoreBlockEntity core, boolean fromSeat) {
        PacketDistributor.sendToPlayer(player, new WarpCoreOpenPayload(core.getBlockPos(),
                StarMap.stars(player.server), core.getDestinationId(),
                ModSpace.starSystemOf(player.serverLevel()).map(ResourceKey::location),
                core.getFuelCapacity(), fromSeat));
    }

    /** Runs on the client only. */
    static void handle(WarpCoreOpenPayload payload, IPayloadContext context) {
        ClientHooks.openWarpCore(payload);
    }
}

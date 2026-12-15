package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.holo.HoloGeometry;
import com.eithriela.reconstructingscience.block.holo.HoloVolume;
import com.eithriela.reconstructingscience.block.holo.HoloprojectorBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client to server: the player touched a cell of a holo-projector's hologram. Coordinates are one-based. The client
 * finds the cell, because only it knows exactly where the player was looking; the server checks that the player is
 * near enough to have reached it.
 */
public record HoloTouchPayload(BlockPos pos, int x, int y, int z) implements CustomPacketPayload {
    public static final Type<HoloTouchPayload> TYPE = new Type<>(ReconstructingScience.id("holo_touch"));
    public static final StreamCodec<ByteBuf, HoloTouchPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, HoloTouchPayload::pos,
            ByteBufCodecs.VAR_INT, HoloTouchPayload::x,
            ByteBufCodecs.VAR_INT, HoloTouchPayload::y,
            ByteBufCodecs.VAR_INT, HoloTouchPayload::z,
            HoloTouchPayload::new);

    @Override
    public Type<HoloTouchPayload> type() {
        return TYPE;
    }

    static void handle(HoloTouchPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        BlockPos pos = payload.pos();
        if (!player.level().isLoaded(pos)) return;

        // The hologram reaches up to about 3.5 blocks from the projector's centre.
        double reach = player.blockInteractionRange() + HoloGeometry.SIZE + 1;
        if (player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > reach * reach) return;

        if (player.level().getBlockEntity(pos) instanceof HoloprojectorBlockEntity holo) {
            HoloVolume volume = holo.getVolume();
            if (payload.x() < 1 || payload.x() > volume.getWidth()
                    || payload.y() < 1 || payload.y() > volume.getHeight()
                    || payload.z() < 1 || payload.z() > volume.getDepth()) {
                return;
            }
            holo.touch(payload.x(), payload.y(), payload.z());
        }
    }
}

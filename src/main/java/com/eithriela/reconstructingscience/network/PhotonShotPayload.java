package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.client.ClientHooks;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Vector3f;

/**
 * Server to client: a Photon Cannon fired. The client flies the shot by itself until {@link WeaponBlastPayload} says
 * that it hit something, or it reaches the end of its range.
 *
 * @param shot      the number of the shot
 * @param weapon    the cannon's block, which may be on a ship
 * @param origin    the muzzle, in the world
 * @param direction in the world, normalised
 * @param speed     in blocks per tick
 */
public record PhotonShotPayload(int shot, BlockPos weapon, Vec3 origin, Vector3f direction, float speed)
        implements CustomPacketPayload {
    public static final Type<PhotonShotPayload> TYPE = new Type<>(ReconstructingScience.id("photon_shot"));
    public static final StreamCodec<ByteBuf, PhotonShotPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PhotonShotPayload::shot,
            BlockPos.STREAM_CODEC, PhotonShotPayload::weapon,
            ModNetwork.VEC3, PhotonShotPayload::origin,
            ByteBufCodecs.VECTOR3F, PhotonShotPayload::direction,
            ByteBufCodecs.FLOAT, PhotonShotPayload::speed,
            PhotonShotPayload::new);

    @Override
    public Type<PhotonShotPayload> type() {
        return TYPE;
    }

    static void handle(PhotonShotPayload payload, IPayloadContext context) {
        ClientHooks.photonShot(payload);
    }
}

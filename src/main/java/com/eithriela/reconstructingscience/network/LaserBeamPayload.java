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
 * Server to client: a Mining Laser's beam as it is now. Sent whenever it changes, and every few ticks while it does
 * not.
 *
 * @param weapon    the laser's block, which may be on a ship; the client draws the beam from there if it can
 * @param origin    the muzzle, in the world
 * @param direction in the world, normalised
 * @param length    in blocks, or negative once the laser has stopped
 * @param impact    whether something stops the beam at its end
 */
public record LaserBeamPayload(BlockPos weapon, Vec3 origin, Vector3f direction, float length, boolean impact)
        implements CustomPacketPayload {
    public static final Type<LaserBeamPayload> TYPE = new Type<>(ReconstructingScience.id("laser_beam"));
    public static final StreamCodec<ByteBuf, LaserBeamPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, LaserBeamPayload::weapon,
            ModNetwork.VEC3, LaserBeamPayload::origin,
            ByteBufCodecs.VECTOR3F, LaserBeamPayload::direction,
            ByteBufCodecs.FLOAT, LaserBeamPayload::length,
            ByteBufCodecs.BOOL, LaserBeamPayload::impact,
            LaserBeamPayload::new);

    public boolean isFiring() {
        return length >= 0;
    }

    /** The message that this beam has stopped. */
    public LaserBeamPayload stopped() {
        return new LaserBeamPayload(weapon, origin, direction, -1, false);
    }

    @Override
    public Type<LaserBeamPayload> type() {
        return TYPE;
    }

    static void handle(LaserBeamPayload payload, IPayloadContext context) {
        ClientHooks.laserBeam(payload);
    }
}

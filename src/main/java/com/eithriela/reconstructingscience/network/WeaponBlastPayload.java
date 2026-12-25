package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.client.ClientHooks;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Vector3f;

/**
 * Server to client: a weapon's beam or shot hit something and exploded. It replaces vanilla's explosion packet, so
 * that only this mod's effects show.
 *
 * @param shot     the number of the Photon Cannon shot that hit, or
 *                 {@link com.eithriela.reconstructingscience.weapon.WeaponBlast#NO_SHOT}
 * @param position where it hit, in the world
 * @param normal   the direction the surface faces, in the world
 * @param power    the power of the explosion
 */
public record WeaponBlastPayload(int shot, Vec3 position, Vector3f normal, float power) implements CustomPacketPayload {
    public static final Type<WeaponBlastPayload> TYPE = new Type<>(ReconstructingScience.id("weapon_blast"));
    public static final StreamCodec<ByteBuf, WeaponBlastPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WeaponBlastPayload::shot,
            ModNetwork.VEC3, WeaponBlastPayload::position,
            ByteBufCodecs.VECTOR3F, WeaponBlastPayload::normal,
            ByteBufCodecs.FLOAT, WeaponBlastPayload::power,
            WeaponBlastPayload::new);

    @Override
    public Type<WeaponBlastPayload> type() {
        return TYPE;
    }

    static void handle(WeaponBlastPayload payload, IPayloadContext context) {
        ClientHooks.weaponBlast(payload);
    }
}

package com.eithriela.reconstructingscience.network;

import dev.ryanhcode.sable.Sable;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Registers the mod's network payloads. Handlers run on the main thread. */
public final class ModNetwork {
    private static final String PROTOCOL_VERSION = "9";
    /** How far from a weapon's beam, shot or explosion players are told about it, in blocks. */
    private static final double WEAPON_VIEW_DISTANCE = 512;

    /** A position in the world, in full precision. */
    static final StreamCodec<ByteBuf, Vec3> VEC3 = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Vec3::x,
            ByteBufCodecs.DOUBLE, Vec3::y,
            ByteBufCodecs.DOUBLE, Vec3::z,
            Vec3::new);

    private ModNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToClient(HoloSyncPayload.TYPE, HoloSyncPayload.STREAM_CODEC, HoloSyncPayload::handle);
        registrar.playToServer(HoloTouchPayload.TYPE, HoloTouchPayload.STREAM_CODEC, HoloTouchPayload::handle);
        registrar.playToServer(TerminalModePayload.TYPE, TerminalModePayload.STREAM_CODEC, TerminalModePayload::handle);
        registrar.playToServer(TerminalTurnSpeedPayload.TYPE, TerminalTurnSpeedPayload.STREAM_CODEC,
                TerminalTurnSpeedPayload::handle);
        registrar.playToServer(PilotTogglePayload.TYPE, PilotTogglePayload.STREAM_CODEC, PilotTogglePayload::handle);
        registrar.playToServer(PilotTargetPayload.TYPE, PilotTargetPayload.STREAM_CODEC, PilotTargetPayload::handle);
        registrar.playToClient(PilotStatusPayload.TYPE, PilotStatusPayload.STREAM_CODEC, PilotStatusPayload::handle);
        registrar.playToClient(WarpCoreOpenPayload.TYPE, WarpCoreOpenPayload.STREAM_CODEC, WarpCoreOpenPayload::handle);
        registrar.playToServer(SeatWarpCorePayload.TYPE, SeatWarpCorePayload.STREAM_CODEC, SeatWarpCorePayload::handle);
        registrar.playToServer(WarpCoreSelectPayload.TYPE, WarpCoreSelectPayload.STREAM_CODEC,
                WarpCoreSelectPayload::handle);
        registrar.playToClient(HyperspacePayload.TYPE, HyperspacePayload.STREAM_CODEC, HyperspacePayload::handle);
        registrar.playToClient(SpaceCrossingPayload.TYPE, SpaceCrossingPayload.STREAM_CODEC,
                SpaceCrossingPayload::handle);
        registrar.playToServer(WeaponTriggerPayload.TYPE, WeaponTriggerPayload.STREAM_CODEC,
                WeaponTriggerPayload::handle);
        registrar.playToClient(LaserBeamPayload.TYPE, LaserBeamPayload.STREAM_CODEC, LaserBeamPayload::handle);
        registrar.playToClient(PhotonShotPayload.TYPE, PhotonShotPayload.STREAM_CODEC, PhotonShotPayload::handle);
        registrar.playToClient(WeaponBlastPayload.TYPE, WeaponBlastPayload.STREAM_CODEC, WeaponBlastPayload::handle);
    }

    /** Sends something about a weapon to every player who may see the line between two points in the world. */
    public static void sendAlongLine(ServerLevel level, Vec3 from, Vec3 to, CustomPacketPayload payload) {
        Vec3 line = to.subtract(from);
        double lengthSqr = line.lengthSqr();
        for (ServerPlayer player : level.players()) {
            Vec3 position = Sable.HELPER.projectOutOfSubLevel(level, player.position());
            double along = lengthSqr < 1e-9 ? 0 : Math.clamp(position.subtract(from).dot(line) / lengthSqr, 0, 1);
            if (position.distanceToSqr(from.add(line.scale(along))) < WEAPON_VIEW_DISTANCE * WEAPON_VIEW_DISTANCE) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }
}

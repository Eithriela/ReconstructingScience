package com.eithriela.reconstructingscience.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Registers the mod's network payloads. Handlers run on the main thread. */
public final class ModNetwork {
    private static final String PROTOCOL_VERSION = "8";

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
    }
}

package com.eithriela.reconstructingscience.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Registers the mod's network payloads. Handlers run on the main thread. */
public final class ModNetwork {
    private static final String PROTOCOL_VERSION = "1";

    private ModNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToClient(HoloSyncPayload.TYPE, HoloSyncPayload.STREAM_CODEC, HoloSyncPayload::handle);
        registrar.playToServer(HoloTouchPayload.TYPE, HoloTouchPayload.STREAM_CODEC, HoloTouchPayload::handle);
    }
}

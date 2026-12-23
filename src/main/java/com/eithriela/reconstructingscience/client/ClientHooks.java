package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.network.HyperspacePayload;
import com.eithriela.reconstructingscience.network.SpaceCrossingPayload;
import com.eithriela.reconstructingscience.network.WarpCoreOpenPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * Client-only actions called from common code. Common code only calls these on the client, so this class, and the
 * client classes it uses, never load on a dedicated server.
 */
public final class ClientHooks {
    private ClientHooks() {
    }

    public static void openControlTerminal(BlockPos pos) {
        Minecraft.getInstance().setScreen(new ControlTerminalScreen(pos));
    }

    public static void openWarpCore(WarpCoreOpenPayload payload) {
        Minecraft.getInstance().setScreen(new WarpCoreScreen(payload));
    }

    public static void hyperspace(HyperspacePayload payload) {
        HyperspaceClient.handle(payload);
    }

    public static void spaceCrossing(SpaceCrossingPayload payload) {
        CrossingHold.begin(payload.ship());
    }
}

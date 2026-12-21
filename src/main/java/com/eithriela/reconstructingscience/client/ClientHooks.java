package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.network.HyperspacePayload;
import com.eithriela.reconstructingscience.network.SpaceCrossingPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.List;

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

    public static void openWarpCore(BlockPos pos, List<ResourceLocation> systems, @Nullable ResourceLocation selected) {
        Minecraft.getInstance().setScreen(new WarpCoreScreen(pos, systems, selected));
    }

    public static void hyperspace(HyperspacePayload payload) {
        HyperspaceClient.handle(payload);
    }

    public static void spaceCrossing(SpaceCrossingPayload payload) {
        CrossingHold.begin(payload.ship());
    }
}

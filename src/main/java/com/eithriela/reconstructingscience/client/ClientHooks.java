package com.eithriela.reconstructingscience.client;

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
}

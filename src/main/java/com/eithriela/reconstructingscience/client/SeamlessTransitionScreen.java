package com.eithriela.reconstructingscience.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;

import java.util.function.BooleanSupplier;

/**
 * Stands in for the "Loading terrain" screen when the player moves into or out of space. Vanilla always opens a screen
 * on a dimension change and keeps it until the chunk under the player has arrived; this one draws nothing, so the game
 * keeps rendering the new dimension behind it (sky first, then chunks as they come in), and it closes as soon as the
 * player's chunk is ready. The server keeps the chunks where ships arrive loaded, so that is usually a few frames.
 */
public class SeamlessTransitionScreen extends ReceivingLevelScreen {
    public SeamlessTransitionScreen(BooleanSupplier levelReceived, Reason reason) {
        super(levelReceived, reason);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void onClose() {
        // Skips the "ready to play" narration of the loading screen; there was no loading screen to speak of.
        if (minecraft != null) {
            minecraft.setScreen(null);
        }
    }
}

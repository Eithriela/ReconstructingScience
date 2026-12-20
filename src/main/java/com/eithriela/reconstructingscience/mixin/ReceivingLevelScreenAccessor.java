package com.eithriela.reconstructingscience.mixin;

import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.function.BooleanSupplier;

/**
 * Lets the mod swap a "Loading terrain" screen for {@link com.eithriela.reconstructingscience.client.SeamlessTransitionScreen}
 * as it opens, keeping what it waits for.
 */
@Mixin(ReceivingLevelScreen.class)
public interface ReceivingLevelScreenAccessor {
    @Accessor("levelReceived")
    BooleanSupplier reconstructingscience$levelReceived();

    @Accessor("reason")
    ReceivingLevelScreen.Reason reconstructingscience$reason();
}

package com.eithriela.reconstructingscience.mixin;

import com.eithriela.reconstructingscience.client.ShaderPipelines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells {@link ShaderPipelines} when the client changes level. Iris and Euphoria Patcher react to the change inside
 * {@code setLevel}, so its flags must be set before that runs.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftLevelChangeMixin {
    @Shadow
    @Nullable
    public ClientLevel level;

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void reconstructingscience$beforeLevelChange(ClientLevel newLevel, ReceivingLevelScreen.Reason reason,
                                                       CallbackInfo ci) {
        ShaderPipelines.beforeLevelChange(this.level, newLevel);
    }

    @Inject(method = "setLevel", at = @At("RETURN"))
    private void reconstructingscience$afterLevelChange(ClientLevel newLevel, ReceivingLevelScreen.Reason reason,
                                                      CallbackInfo ci) {
        ShaderPipelines.afterLevelChange();
    }
}

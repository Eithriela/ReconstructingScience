package com.eithriela.reconstructingscience.compat.iris;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Makes Iris's uniforms about the level ({@code cloudHeight}, {@code heightLimit}, {@code ambientLight} and so on)
 * describe the level the player is in. Iris reads them from the level its pipeline was built in, which is the wrong one
 * once {@link com.eithriela.reconstructingscience.client.ShaderPipelines} keeps a pipeline for another level: the
 * shader pack would draw the Overworld's clouds on a planet without air.
 *
 * <p>Iris is optional, so this mixin is in its own non-required config, names its target by string and is
 * {@link Pseudo}: without Iris it is skipped.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.IrisExclusiveUniforms$WorldInfoUniforms", remap = false)
public abstract class IrisWorldInfoMixin {
    @ModifyVariable(method = {"lambda$addWorldInfoUniforms$0", "lambda$addWorldInfoUniforms$1", "lambda$addWorldInfoUniforms$2",
            "lambda$addWorldInfoUniforms$3", "lambda$addWorldInfoUniforms$4", "lambda$addWorldInfoUniforms$5",
            "lambda$addWorldInfoUniforms$6"}, at = @At("HEAD"), argsOnly = true, remap = false)
    private static ClientLevel reconstructingscience$currentLevel(ClientLevel built) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null ? level : built;
    }
}

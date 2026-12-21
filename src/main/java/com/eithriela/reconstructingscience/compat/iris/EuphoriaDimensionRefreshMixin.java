package com.eithriela.reconstructingscience.compat.iris;

import com.eithriela.reconstructingscience.client.ShaderPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips Euphoria Patcher's shader pack rebuild when the client changes level between the Overworld and a space
 * dimension, or between two space dimensions (see {@link ShaderPipelines}). On a dimension change Euphoria rebuilds the pack with a define naming the new dimension
 * and destroys Iris's pipelines; the RS Space pack reads that define only for the End and the Aether, so the pack
 * built for either dimension draws both the same. Euphoria keeps its own record of the last dimension it built for,
 * so the next change to any other dimension still rebuilds.
 *
 * <p>Euphoria Patcher is optional: this names its target by string and is {@link Pseudo}, in the non-required Iris
 * config.
 */
@Pseudo
@Mixin(targets = "com.euphoriapatches.euphoria_patcher.integration.iris.DimensionShaderRefresh", remap = false)
public abstract class EuphoriaDimensionRefreshMixin {
    @Inject(method = "applySwap", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reconstructingscience$skipBetweenSharedDimensions(String dimension, boolean fastPath,
                                                                         CallbackInfo ci) {
        if (ShaderPipelines.skipShaderPackSwap()) {
            ci.cancel();
        }
    }
}

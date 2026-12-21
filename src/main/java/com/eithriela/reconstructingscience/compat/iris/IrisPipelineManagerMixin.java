package com.eithriela.reconstructingscience.compat.iris;

import com.eithriela.reconstructingscience.client.ShaderPipelines;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.shaders.Program;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.function.Function;

/**
 * Keeps Iris's pipelines when the client changes level between the Overworld and space (see
 * {@link ShaderPipelines}). Iris then switches to the pipeline it already has for the new dimension instead of
 * compiling one. Every other call, such as a shader reload, destroys them as usual.
 *
 * <p>A pipeline built while another exists is built with vanilla's shader stage cache hidden, so it compiles its own
 * programs instead of linking the other pipeline's ({@link ShaderPipelines#hideShaderStages}).
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.PipelineManager", remap = false)
public abstract class IrisPipelineManagerMixin {
    @Inject(method = "destroyPipeline", at = @At("HEAD"), cancellable = true, remap = false)
    private void reconstructingscience$keepAcrossCrossings(CallbackInfo ci) {
        if (ShaderPipelines.keepPipelines()) {
            ci.cancel();
        } else {
            ShaderPipelines.onPipelinesDestroyed();
        }
    }

    /** Wraps {@code pipelineFactory.apply(dimension)} in {@code preparePipeline}, which builds a new pipeline. */
    @WrapOperation(method = "preparePipeline", remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Ljava/util/function/Function;apply(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object reconstructingscience$ownShaderStages(Function<Object, Object> factory, Object dimension,
                                                         Operation<Object> original) {
        Map<Program.Type, Map<String, Program>> hidden = ShaderPipelines.hideShaderStages(this);
        try {
            return original.call(factory, dimension);
        } finally {
            ShaderPipelines.restoreShaderStages(hidden);
        }
    }
}

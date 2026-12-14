package com.eithriela.reconstructingscience.compat.iris;

import com.eithriela.reconstructingscience.client.sky.CelestialShaderData;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Points Iris's shadow map at the nearest bright star instead of the vanilla sun. Iris derives the shadow direction
 * from the time of day and a fixed tilt, which can only sweep one plane; a star can be in any direction. Both the
 * shadow pass and the {@code shadowModelView} uniform go through this method, so shadows, culling and lighting stay
 * consistent. The shader pack's light direction comes from the same star (see {@code shaders/lib/rs/celestialData.glsl}).
 *
 * <p>Iris is optional, so this mixin is in its own non-required config, names its target by string and is
 * {@link Pseudo}: without Iris it is skipped.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shadows.ShadowMatrices", remap = false)
public abstract class IrisShadowMatricesMixin {
    @Inject(method = "createBaselineModelViewMatrix", at = @At("TAIL"), remap = false)
    private static void reconstructingscience$aimAtStar(PoseStack target, float shadowAngle, float sunPathRotation,
                                                       float unused1, float unused2, CallbackInfo ci) {
        Vector3f toStar = CelestialShaderData.shadowLightDirection();
        if (toStar == null) {
            return;
        }
        // Iris's shadow view looks down -Z with the light behind it: the direction to the star becomes +Z.
        Vector3f up = Math.abs(toStar.y) > 0.99F ? new Vector3f(1.0F, 0.0F, 0.0F) : new Vector3f(0.0F, 1.0F, 0.0F);
        Matrix4f pose = target.last().pose();
        pose.setLookAlong(-toStar.x, -toStar.y, -toStar.z, up.x, up.y, up.z);
        target.last().normal().set(new Matrix3f(pose));
    }
}

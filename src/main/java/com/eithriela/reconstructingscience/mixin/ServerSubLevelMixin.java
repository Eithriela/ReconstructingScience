package com.eithriela.reconstructingscience.mixin;

import com.eithriela.reconstructingscience.space.ModSpace;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Sable deletes sub-levels whose bounds go below {@code sub_level_remove_min} (y -10000) or above
 * {@code sub_level_remove_max} (y 100000), to clean up ships that fell out of the world. In space, height is just one
 * axis of an orbit, so these limits are lifted there. Other dimensions keep Sable's settings.
 */
@Mixin(value = ServerSubLevel.class, remap = false)
public abstract class ServerSubLevelMixin {
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/neoforged/neoforge/common/ModConfigSpec$DoubleValue;getAsDouble()D", ordinal = 0))
    private double reconstructingscience$noMinimumHeightInSpace(double minimum) {
        return ModSpace.isSpace(((ServerSubLevel) (Object) this).getLevel()) ? Double.NEGATIVE_INFINITY : minimum;
    }

    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/neoforged/neoforge/common/ModConfigSpec$DoubleValue;getAsDouble()D", ordinal = 1))
    private double reconstructingscience$noMaximumHeightInSpace(double maximum) {
        return ModSpace.isSpace(((ServerSubLevel) (Object) this).getLevel()) ? Double.POSITIVE_INFINITY : maximum;
    }
}

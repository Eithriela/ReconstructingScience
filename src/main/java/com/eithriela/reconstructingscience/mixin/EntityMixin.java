package com.eithriela.reconstructingscience.mixin;

import com.eithriela.reconstructingscience.space.ModSpace;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {
    @Shadow
    public abstract Level level();

    /**
     * In space, vanilla's constant downward gravity is replaced by the celestial bodies' field (EntityGravity).
     * Every entity type reads its gravity through this final method.
     */
    @Inject(method = "getGravity", at = @At("HEAD"), cancellable = true)
    private void reconstructingscience$noVanillaGravityInSpace(CallbackInfoReturnable<Double> cir) {
        if (ModSpace.isSpace(level())) {
            cir.setReturnValue(0.0);
        }
    }

    /**
     * Space has no bottom: an orbit can dip below the dimension's build limit, and that must not kill the pilot or
     * delete entities.
     */
    @Inject(method = "checkBelowWorld", at = @At("HEAD"), cancellable = true)
    private void reconstructingscience$noVoidInSpace(CallbackInfo ci) {
        if (ModSpace.isSpace(level())) {
            ci.cancel();
        }
    }
}

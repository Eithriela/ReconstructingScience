package com.eithriela.reconstructingscience.mixin;

import com.eithriela.reconstructingscience.space.EntityGravity;
import com.eithriela.reconstructingscience.space.ModSpace;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    /**
     * No air drag while drifting in space. Vanilla multiplies an airborne entity's velocity by 0.91 (horizontal) and
     * 0.98 (vertical) every tick unless friction is discarded.
     */
    @Inject(method = "shouldDiscardFriction", at = @At("RETURN"), cancellable = true)
    private void reconstructingscience$noDragInSpace(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && EntityGravity.isDrifting((LivingEntity) (Object) this)) {
            cir.setReturnValue(true);
        }
    }

    /**
     * No steering while drifting in space. Vanilla lets an airborne entity accelerate in the direction of its input;
     * without drag that would be a free, unlimited thruster.
     */
    @ModifyVariable(method = "travel", at = @At("HEAD"), argsOnly = true)
    private Vec3 reconstructingscience$noAirControlInSpace(Vec3 travelVector) {
        return EntityGravity.isDrifting((LivingEntity) (Object) this) ? Vec3.ZERO : travelVector;
    }

    /**
     * No world border damage in space. Vanilla gives every dimension the overworld's border, but star systems are far
     * wider than a world is usually limited to, so players falling past a planet were killed by it. (The void is
     * switched off in {@code EntityMixin}.)
     */
    @ModifyExpressionValue(method = "baseTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/border/WorldBorder;isWithinBounds(Lnet/minecraft/world/phys/AABB;)Z"))
    private boolean reconstructingscience$noBorderDamageInSpace(boolean withinBounds) {
        return withinBounds || ModSpace.isSpace(((LivingEntity) (Object) this).level());
    }
}

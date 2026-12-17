package com.eithriela.reconstructingscience.compat.oreexcavation;

import com.eithriela.reconstructingscience.space.ModSpace;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create: Ore Excavation (optional) picks a chunk's vein by biome alone, so a vein without a biome whitelist would
 * also generate in space. In space dimensions this only lets through veins whose whitelist is exactly
 * {@link ModSpace#SPACE_ORE_VEINS}: this mod's gold, platinum, titanium and metallic hydrogen veins, or a datapack's
 * vein that opts in with the same tag. Other dimensions are untouched.
 * <p>
 * {@link Pseudo}, and in its own non-required mixin config, because Ore Excavation may be absent. Its classes are not
 * on the compile classpath; the method only uses vanilla types.
 */
@Pseudo
@Mixin(targets = "com.tom.createores.recipe.VeinRecipe", remap = false)
public abstract class VeinRecipeMixin {
    @Shadow
    public TagKey<Biome> biomeWhitelist;

    @Inject(method = "canGenerate", at = @At("HEAD"), cancellable = true)
    private void reconstructingscience$onlySpaceVeinsInSpace(ServerLevel level, Holder<Biome> biome,
                                                             CallbackInfoReturnable<Boolean> cir) {
        if (ModSpace.isSpace(level) && !ModSpace.SPACE_ORE_VEINS.equals(biomeWhitelist)) {
            cir.setReturnValue(false);
        }
    }
}

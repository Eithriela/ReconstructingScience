package com.eithriela.reconstructingscience.mixin;

import com.eithriela.reconstructingscience.client.PlanetSky;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** On a generated planet, blends every biome's colours with the planet's ({@link PlanetSky}). */
@Mixin(Biome.class)
public abstract class BiomeColourMixin {
    @ModifyReturnValue(method = "getSkyColor", at = @At("RETURN"))
    private int reconstructingscience$sky(int colour) {
        return PlanetSky.sky(colour);
    }

    @ModifyReturnValue(method = "getFogColor", at = @At("RETURN"))
    private int reconstructingscience$fog(int colour) {
        return PlanetSky.fog(colour);
    }

    @ModifyReturnValue(method = "getWaterColor", at = @At("RETURN"))
    private int reconstructingscience$water(int colour) {
        return PlanetSky.water(colour);
    }

    @ModifyReturnValue(method = "getWaterFogColor", at = @At("RETURN"))
    private int reconstructingscience$waterFog(int colour) {
        return PlanetSky.waterFog(colour);
    }

    @ModifyReturnValue(method = "getGrassColor", at = @At("RETURN"))
    private int reconstructingscience$grass(int colour) {
        return PlanetSky.grass(colour);
    }

    @ModifyReturnValue(method = "getFoliageColor", at = @At("RETURN"))
    private int reconstructingscience$foliage(int colour) {
        return PlanetSky.foliage(colour);
    }
}

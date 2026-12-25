package com.eithriela.reconstructingscience.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Lets {@code planet.PlanetChunkGenerator} decide which features each biome places on its planet. Vanilla only lets a
 * generator do so through a constructor that {@code NoiseBasedChunkGenerator} does not offer.
 */
@Mixin(ChunkGenerator.class)
public interface ChunkGeneratorAccessor {
    @Mutable
    @Accessor("generationSettingsGetter")
    void reconstructingscience$setGenerationSettingsGetter(Function<Holder<Biome>, BiomeGenerationSettings> getter);

    @Mutable
    @Accessor("featuresPerStep")
    void reconstructingscience$setFeaturesPerStep(Supplier<List<FeatureSorter.StepFeatureData>> features);
}

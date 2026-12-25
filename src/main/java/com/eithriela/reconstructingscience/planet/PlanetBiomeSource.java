package com.eithriela.reconstructingscience.planet;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.stream.Stream;

/** Hands out the biomes of a planet ({@link PlanetBiomes}) in the places its terrain gives them. */
public final class PlanetBiomeSource extends BiomeSource {
    /**
     * Planet dimensions are never written to a world or read from one: they are made again from the planet's JSON file.
     * The registry only needs a codec to be there.
     */
    public static final MapCodec<PlanetBiomeSource> CODEC = Codec.STRING.<PlanetBiomeSource>flatXmap(
            id -> DataResult.error(() -> "Planet " + id + " can only be created from its celestial body"),
            source -> DataResult.success(source.planet)).fieldOf("planet");

    private final String planet;
    private final PlanetBiomes biomes;

    PlanetBiomeSource(String planet, PlanetBiomes biomes) {
        this.planet = planet;
        this.biomes = biomes;
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return biomes.all().stream();
    }

    @Override
    public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
        return biomes.at(QuartPos.toBlock(x), QuartPos.toBlock(y), QuartPos.toBlock(z));
    }
}

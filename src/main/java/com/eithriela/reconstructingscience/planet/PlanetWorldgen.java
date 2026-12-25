package com.eithriela.reconstructingscience.planet;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Optional;

/**
 * The {@code worldgen} block of a celestial body's {@code surface}: tells the planet generator to create the surface
 * dimension.
 *
 * @param seed decides everything about the planet that is the same in every world: its terrain types, rocks, biomes,
 *             plants, ores and civilisation. Where things are also depends on the world's seed.
 * @param type the kind of planet. If absent, worked out from the body's texture, temperature and atmosphere
 *             ({@link PlanetClimate}).
 */
public record PlanetWorldgen(long seed, Optional<PlanetType> type) {
    public static final Codec<PlanetWorldgen> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("seed").forGetter(PlanetWorldgen::seed),
            PlanetType.CODEC.optionalFieldOf("type").forGetter(PlanetWorldgen::type)
    ).apply(instance, PlanetWorldgen::new));
}

package com.eithriela.reconstructingscience.space;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * How a celestial body looks. Only the client uses it: the shader pack draws every body as a sphere (see
 * {@code client/sky/CelestialShaderData}). Optional in the body file; a body without it gets
 * {@link #defaultFor(CelestialBody.Kind)}.
 *
 * @param color      planets: surface colour, used when there is no texture. Stars: colour of the light they give
 * @param brightness stars only: strength of their light. 1 lights a planet like the overworld sun
 * @param texture    planets: a surface texture, for example {@code reconstructingscience:textures/planet/venus.png}.
 *                   Either an equirectangular map (2:1) or a cubemap (a 4:3 cross or a 6:1 strip, see
 *                   {@code client/sky/CubemapProjection}). Without one the surface is a simple test pattern
 * @param atmosphere the glowing layer of air around a planet, if it has one
 * @param clouds     the cloud layer of a planet, if it has one
 */
public record BodyAppearance(
        Vec3 color,
        double brightness,
        Optional<ResourceLocation> texture,
        Optional<Atmosphere> atmosphere,
        Optional<Clouds> clouds
) {
    public static final Codec<BodyAppearance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Vec3.CODEC.optionalFieldOf("color", new Vec3(0.6, 0.6, 0.6)).forGetter(BodyAppearance::color),
            Codec.doubleRange(0.0, 1000.0).optionalFieldOf("brightness", 1.0).forGetter(BodyAppearance::brightness),
            ResourceLocation.CODEC.optionalFieldOf("texture").forGetter(BodyAppearance::texture),
            Atmosphere.CODEC.optionalFieldOf("atmosphere").forGetter(BodyAppearance::atmosphere),
            Clouds.CODEC.optionalFieldOf("clouds").forGetter(BodyAppearance::clouds)
    ).apply(instance, BodyAppearance::new));

    private static final BodyAppearance STAR = new BodyAppearance(new Vec3(1.0, 0.92, 0.8), 1.0,
            Optional.empty(), Optional.empty(), Optional.empty());
    private static final BodyAppearance PLANET = new BodyAppearance(new Vec3(0.6, 0.6, 0.6), 1.0,
            Optional.empty(), Optional.empty(), Optional.empty());

    public static BodyAppearance defaultFor(CelestialBody.Kind kind) {
        return kind == CelestialBody.Kind.STAR ? STAR : PLANET;
    }

    /**
     * @param height  thickness of the atmosphere above the surface, in blocks. It thins out with height and ends here
     * @param density 1 is an Earth-like sky; higher is hazier
     * @param color   how strongly each colour scatters. Blue scattering most gives a blue sky and a red sunset
     */
    public record Atmosphere(double height, double density, Vec3 color) {
        public static final Codec<Atmosphere> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.doubleRange(1.0, 100_000.0).fieldOf("height").forGetter(Atmosphere::height),
                Codec.doubleRange(0.0, 100.0).optionalFieldOf("density", 1.0).forGetter(Atmosphere::density),
                Vec3.CODEC.optionalFieldOf("color", new Vec3(0.18, 0.42, 1.0)).forGetter(Atmosphere::color)
        ).apply(instance, Atmosphere::new));
    }

    /**
     * The shader pack's own volumetric clouds, wrapped around the planet in a spherical shell.
     *
     * @param altitude  height of the bottom of the cloud layer above the surface, in blocks
     * @param thickness thickness of the cloud layer, in blocks
     * @param coverage  amount of cloud; 1 is the shader pack's own amount
     * @param scale     size of the cloud shapes; 1 is the size of the shader pack's overworld clouds
     * @param speed     how fast the clouds drift around the planet (west to east about its y axis), in blocks/s
     */
    public record Clouds(double altitude, double thickness, double coverage, double scale, double speed) {
        public static final Codec<Clouds> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.doubleRange(0.0, 100_000.0).fieldOf("altitude").forGetter(Clouds::altitude),
                Codec.doubleRange(1.0, 10_000.0).optionalFieldOf("thickness", 32.0).forGetter(Clouds::thickness),
                Codec.doubleRange(0.0, 10.0).optionalFieldOf("coverage", 1.0).forGetter(Clouds::coverage),
                Codec.doubleRange(0.01, 100.0).optionalFieldOf("scale", 1.0).forGetter(Clouds::scale),
                Codec.doubleRange(-10_000.0, 10_000.0).optionalFieldOf("speed", 5.0).forGetter(Clouds::speed)
        ).apply(instance, Clouds::new));
    }
}

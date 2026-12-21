package com.eithriela.reconstructingscience.space;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.Vec3;

import java.util.List;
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
 * @param rings      the ring system of a planet, if it has one
 */
public record BodyAppearance(
        Vec3 color,
        double brightness,
        Optional<ResourceLocation> texture,
        Optional<Atmosphere> atmosphere,
        Optional<Clouds> clouds,
        Optional<Rings> rings
) {
    public static final Codec<BodyAppearance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Vec3.CODEC.optionalFieldOf("color", new Vec3(0.6, 0.6, 0.6)).forGetter(BodyAppearance::color),
            Codec.doubleRange(0.0, 1000.0).optionalFieldOf("brightness", 1.0).forGetter(BodyAppearance::brightness),
            ResourceLocation.CODEC.optionalFieldOf("texture").forGetter(BodyAppearance::texture),
            Atmosphere.CODEC.optionalFieldOf("atmosphere").forGetter(BodyAppearance::atmosphere),
            Clouds.CODEC.optionalFieldOf("clouds").forGetter(BodyAppearance::clouds),
            Rings.CODEC.optionalFieldOf("rings").forGetter(BodyAppearance::rings)
    ).apply(instance, BodyAppearance::new));

    private static final BodyAppearance STAR = new BodyAppearance(new Vec3(1.0, 0.92, 0.8), 1.0,
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
    private static final BodyAppearance PLANET = new BodyAppearance(new Vec3(0.6, 0.6, 0.6), 1.0,
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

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

    /**
     * A ring system: a thin, flat disc of particles around the planet, in a plane through its centre. The shader pack
     * draws it lit by the planet's star, with the planet's shadow on it and its own shadow on the planet. How it looks
     * across its width (bands, gaps, colours) is generated from these settings once, on the client
     * ({@code client/sky/RingPattern}). Settings left out default to what suits the {@link Style}.
     *
     * @param innerRadius    where the rings begin, in blocks from the planet's centre
     * @param outerRadius    where they end, in blocks from the planet's centre
     * @param inclination    tilt of the ring plane from the planet's equator (the xz plane), in degrees
     * @param tiltDirection  the direction in which the rings rise highest above the equator, in degrees from +x
     *                       towards +z. On the opposite side they dip the same amount below it
     * @param style          the kind of structure, see {@link Style}
     * @param color          colour of the ring material, at the inner edge if {@code outerColor} is given
     * @param outerColor     colour at the outer edge; the colour blends across the width between the two
     * @param colorVariation how much the colour and brightness change from band to band, 0 to 1
     * @param opacity        how much light the densest part blocks, seen face-on, 0 to 1
     * @param bands          how many bands or separate ringlets there are across the width
     * @param divisions      how many dark gaps split the rings, at places picked by the seed
     * @param gaps           gaps at given places, in addition to the divisions
     * @param dust           how much of the material is fine dust, 0 to 1. Dust scatters light forward, so dusty
     *                       rings are faint until seen against their star; icy rings are brightest with the star
     *                       behind the viewer
     * @param seed           picks the random parts of the pattern; by default it comes from the body's id
     */
    public record Rings(double innerRadius, double outerRadius, double inclination, double tiltDirection, Style style,
                        Vec3 color, Optional<Vec3> outerColor, double colorVariation, Optional<Double> opacity,
                        Optional<Integer> bands, Optional<Integer> divisions, List<Gap> gaps, Optional<Double> dust,
                        Optional<Integer> seed) {
        public static final Codec<Rings> CODEC = RecordCodecBuilder.<Rings>create(instance -> instance.group(
                Codec.doubleRange(1.0, 1_000_000.0).fieldOf("inner_radius").forGetter(Rings::innerRadius),
                Codec.doubleRange(1.0, 1_000_000.0).fieldOf("outer_radius").forGetter(Rings::outerRadius),
                Codec.doubleRange(-180.0, 180.0).optionalFieldOf("inclination", 0.0).forGetter(Rings::inclination),
                Codec.doubleRange(-360.0, 360.0).optionalFieldOf("tilt_direction", 0.0).forGetter(Rings::tiltDirection),
                Style.CODEC.optionalFieldOf("style", Style.BANDED).forGetter(Rings::style),
                Vec3.CODEC.optionalFieldOf("color", new Vec3(0.82, 0.76, 0.66)).forGetter(Rings::color),
                Vec3.CODEC.optionalFieldOf("outer_color").forGetter(Rings::outerColor),
                Codec.doubleRange(0.0, 1.0).optionalFieldOf("color_variation", 0.3).forGetter(Rings::colorVariation),
                Codec.doubleRange(0.0, 1.0).optionalFieldOf("opacity").forGetter(Rings::opacity),
                Codec.intRange(0, 500).optionalFieldOf("bands").forGetter(Rings::bands),
                Codec.intRange(0, 32).optionalFieldOf("divisions").forGetter(Rings::divisions),
                Gap.CODEC.listOf().optionalFieldOf("gaps", List.of()).forGetter(Rings::gaps),
                Codec.doubleRange(0.0, 1.0).optionalFieldOf("dust").forGetter(Rings::dust),
                Codec.INT.optionalFieldOf("seed").forGetter(Rings::seed)
        ).apply(instance, Rings::new)).validate(rings -> rings.outerRadius() > rings.innerRadius()
                ? DataResult.success(rings)
                : DataResult.error(() -> "rings: outer_radius " + rings.outerRadius()
                        + " must be above inner_radius " + rings.innerRadius()));

        public Vec3 resolvedOuterColor() {
            return outerColor.orElse(color);
        }

        public double resolvedOpacity() {
            return opacity.orElse(style.opacity);
        }

        public int resolvedBands() {
            return bands.orElse(style.bands);
        }

        public int resolvedDivisions() {
            return divisions.orElse(style.divisions);
        }

        public double resolvedDust() {
            return dust.orElse(style.dust);
        }

        /** A gap free of ring material, like Saturn's Cassini Division. Both values are in blocks. */
        public record Gap(double radius, double width) {
            public static final Codec<Gap> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    Codec.doubleRange(0.0, 1_000_000.0).fieldOf("radius").forGetter(Gap::radius),
                    Codec.doubleRange(0.0, 1_000_000.0).fieldOf("width").forGetter(Gap::width)
            ).apply(instance, Gap::new));
        }

        /** The structure of the rings across their width, and the defaults that suit it. */
        public enum Style implements StringRepresentable {
            /** Broad, dense rings of many fine bands, in zones of different density split by dark divisions (Saturn). */
            BANDED("banded", 0.85, 40, 2, 0.05),
            /** A few narrow, sharp, separate ringlets with nearly empty space between them (Uranus). */
            RINGLETS("ringlets", 0.9, 9, 0, 0.1),
            /** A faint, smooth sheet of dust: a brighter main ring, a halo inside it and a long fading outer part (Jupiter). */
            DIFFUSE("diffuse", 0.2, 5, 0, 0.85),
            /** One even sheet with soft edges and only faint streaks. */
            UNIFORM("uniform", 0.7, 12, 0, 0.2);

            public static final Codec<Style> CODEC = StringRepresentable.fromEnum(Style::values);

            private final String name;
            private final double opacity;
            private final int bands;
            private final int divisions;
            private final double dust;

            Style(String name, double opacity, int bands, int divisions, double dust) {
                this.name = name;
                this.opacity = opacity;
                this.bands = bands;
                this.divisions = divisions;
                this.dust = dust;
            }

            @Override
            public String getSerializedName() {
                return name;
            }
        }
    }
}

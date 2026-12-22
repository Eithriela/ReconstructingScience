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
 * @param nebula     stars: the nebula around the star, if it has one
 */
public record BodyAppearance(
        Vec3 color,
        double brightness,
        Optional<ResourceLocation> texture,
        Optional<Atmosphere> atmosphere,
        Optional<Clouds> clouds,
        Optional<Rings> rings,
        Optional<Nebula> nebula
) {
    public static final Codec<BodyAppearance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Vec3.CODEC.optionalFieldOf("color", new Vec3(0.6, 0.6, 0.6)).forGetter(BodyAppearance::color),
            Codec.doubleRange(0.0, 1000.0).optionalFieldOf("brightness", 1.0).forGetter(BodyAppearance::brightness),
            ResourceLocation.CODEC.optionalFieldOf("texture").forGetter(BodyAppearance::texture),
            Atmosphere.CODEC.optionalFieldOf("atmosphere").forGetter(BodyAppearance::atmosphere),
            Clouds.CODEC.optionalFieldOf("clouds").forGetter(BodyAppearance::clouds),
            Rings.CODEC.optionalFieldOf("rings").forGetter(BodyAppearance::rings),
            Nebula.CODEC.optionalFieldOf("nebula").forGetter(BodyAppearance::nebula)
    ).apply(instance, BodyAppearance::new));

    private static final BodyAppearance STAR = new BodyAppearance(new Vec3(1.0, 0.92, 0.8), 1.0,
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
    private static final BodyAppearance PLANET = new BodyAppearance(new Vec3(0.6, 0.6, 0.6), 1.0,
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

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

    /**
     * A nebula: a cloud of gas and dust around a star, centred on it and reaching across its star system. The client
     * generates its 3D structure once from these settings ({@code client/sky/NebulaField}); the shader pack draws it as
     * a volume lit by the star, with shadows and light shafts, in the star's space dimension. A dimension has at most
     * one: if several of its stars have a nebula, the largest is drawn. Settings left out default to what suits the
     * {@link Style}.
     *
     * @param style          the kind of structure, see {@link Style}
     * @param radius         size: how far the nebula reaches from the star's centre, in blocks
     * @param innerRadius    the star has cleared the gas out to about this distance from its centre, in blocks
     * @param density        how thick the gas is. 1 suits the style: dense parts nearly opaque, thin ones translucent
     * @param haze           how much thin gas fills the space between the structures, 0 to 1. It shows light shafts and
     *                       the shadows of planets
     * @param turbulence     how torn the structures are, 0 (smooth) to 1 (ragged and wispy)
     * @param structureScale size of the clumps and strands; 1 suits the style
     * @param colors         the palette: 1 to 4 colours, from the inside of the nebula to its outer edge
     * @param glow           how much light the gas gives off by itself where the star's light reaches it, 0 for a
     *                       nebula that only scatters starlight
     * @param shadowStrength how strongly the gas blocks the star's light from what lies behind it, 0 for no shadows. 1
     *                       is as strong as the gas looks from the side
     * @param inclination    tilt of the nebula's axis from the y axis, in degrees
     * @param tiltDirection  the direction in which its equator rises highest, in degrees from +x towards +z
     * @param rotationSpeed  how fast it turns about its axis, in degrees per minute
     * @param arms           accretion discs: number of spiral arms
     * @param planetGaps     accretion discs: width of the gaps the planets have cleared, 1 for the usual width, 0 for none
     * @param seed           picks the random parts of the structure; by default it comes from the star's id
     */
    public record Nebula(Style style, double radius, Optional<Double> innerRadius, double density,
                         Optional<Double> haze, Optional<Double> turbulence, double structureScale,
                         Optional<List<Vec3>> colors, Optional<Double> glow, Optional<Double> shadowStrength,
                         double inclination, double tiltDirection, Optional<Double> rotationSpeed, int arms,
                         double planetGaps, Optional<Integer> seed) {
        /** The most colours a palette can have; the shader pack takes this many. */
        public static final int MAX_COLORS = 4;

        public static final Codec<Nebula> CODEC = RecordCodecBuilder.<Nebula>create(instance -> instance.group(
                Style.CODEC.optionalFieldOf("style", Style.BUBBLE).forGetter(Nebula::style),
                Codec.doubleRange(100.0, 1_000_000.0).fieldOf("radius").forGetter(Nebula::radius),
                Codec.doubleRange(0.0, 1_000_000.0).optionalFieldOf("inner_radius").forGetter(Nebula::innerRadius),
                Codec.doubleRange(0.0, 20.0).optionalFieldOf("density", 1.0).forGetter(Nebula::density),
                Codec.doubleRange(0.0, 1.0).optionalFieldOf("haze").forGetter(Nebula::haze),
                Codec.doubleRange(0.0, 1.0).optionalFieldOf("turbulence").forGetter(Nebula::turbulence),
                Codec.doubleRange(0.1, 10.0).optionalFieldOf("structure_scale", 1.0).forGetter(Nebula::structureScale),
                Vec3.CODEC.listOf(1, MAX_COLORS).optionalFieldOf("colors").forGetter(Nebula::colors),
                Codec.doubleRange(0.0, 10.0).optionalFieldOf("glow").forGetter(Nebula::glow),
                Codec.doubleRange(0.0, 10.0).optionalFieldOf("shadow_strength").forGetter(Nebula::shadowStrength),
                Codec.doubleRange(-180.0, 180.0).optionalFieldOf("inclination", 0.0).forGetter(Nebula::inclination),
                Codec.doubleRange(-360.0, 360.0).optionalFieldOf("tilt_direction", 0.0).forGetter(Nebula::tiltDirection),
                Codec.doubleRange(-3600.0, 3600.0).optionalFieldOf("rotation_speed").forGetter(Nebula::rotationSpeed),
                Codec.intRange(0, 12).optionalFieldOf("arms", 2).forGetter(Nebula::arms),
                Codec.doubleRange(0.0, 10.0).optionalFieldOf("planet_gaps", 1.0).forGetter(Nebula::planetGaps),
                Codec.INT.optionalFieldOf("seed").forGetter(Nebula::seed)
        ).apply(instance, Nebula::new)).validate(nebula -> nebula.resolvedInnerRadius() < nebula.radius()
                ? DataResult.success(nebula)
                : DataResult.error(() -> "nebula: inner_radius " + nebula.resolvedInnerRadius()
                        + " must be below radius " + nebula.radius()));

        public double resolvedInnerRadius() {
            return innerRadius.orElse(style.innerFraction * radius);
        }

        public double resolvedHaze() {
            return haze.orElse(style.haze);
        }

        public double resolvedTurbulence() {
            return turbulence.orElse(style.turbulence);
        }

        public List<Vec3> resolvedColors() {
            return colors.orElse(style.colors);
        }

        public double resolvedGlow() {
            return glow.orElse(style.glow);
        }

        public double resolvedShadowStrength() {
            return shadowStrength.orElse(style.shadowStrength);
        }

        public double resolvedRotationSpeed() {
            return rotationSpeed.orElse(style.rotationSpeed);
        }

        /** The structure of the gas, and the defaults that suit it. */
        public enum Style implements StringRepresentable {
            /**
             * A primordial cloud whose inside has collapsed into the star: a broken outer shell, with loose clumps and
             * strands hanging around the system.
             */
            BUBBLE("bubble", 0.12, 0.2, 0.7, 0.25, 0.5, 0.0,
                    new Vec3(0.35, 0.65, 1.0), new Vec3(0.95, 0.4, 0.7), new Vec3(1.0, 0.3, 0.2)),
            /** A flat disc swirling around the star in spiral arms, with gaps where the planets have cleared their orbits. */
            ACCRETION_DISC("accretion_disc", 0.1, 0.25, 0.5, 0.2, 0.12, 1.5,
                    new Vec3(1.0, 0.8, 0.5), new Vec3(0.95, 0.5, 0.22), new Vec3(0.55, 0.28, 0.3)),
            /** An hourglass: two lobes blown out along the axis from a dense, dark ring around the star's equator. */
            BIPOLAR("bipolar", 0.06, 0.25, 0.45, 0.5, 0.5, 0.0,
                    new Vec3(1.0, 0.7, 0.35), new Vec3(0.25, 0.8, 0.95), new Vec3(1.0, 0.25, 0.35)),
            /** The debris of an explosion: a crumpled shell woven from many thin, glowing filaments. */
            REMNANT("remnant", 0.1, 0.2, 0.8, 0.9, 0.5, 0.0,
                    new Vec3(0.3, 0.55, 1.0), new Vec3(0.25, 0.95, 0.7), new Vec3(1.0, 0.35, 0.15)),
            /** A star-forming cloud: thick walls all around, eroded by the star into pillars that point at it. */
            PILLARS("pillars", 0.3, 0.3, 0.55, 0.35, 0.6, 0.0,
                    new Vec3(0.3, 0.75, 0.9), new Vec3(1.0, 0.65, 0.3), new Vec3(0.75, 0.25, 0.12)),
            /** A thick, soft ring of gas around the star's equator, with a faint filling (the Ring Nebula). */
            RING("ring", 0.05, 0.3, 0.4, 0.7, 0.5, 0.0,
                    new Vec3(0.2, 0.5, 1.0), new Vec3(0.3, 0.95, 0.6), new Vec3(1.0, 0.35, 0.15)),
            /** Thin, translucent sheets and streaks of dust drifting past the star (the Pleiades). */
            VEIL("veil", 0.05, 0.4, 0.35, 0.05, 0.6, 0.0,
                    new Vec3(0.5, 0.75, 1.0), new Vec3(0.3, 0.5, 1.0), new Vec3(0.4, 0.3, 0.85));

            public static final Codec<Style> CODEC = StringRepresentable.fromEnum(Style::values);

            private final String name;
            private final double innerFraction;
            private final double haze;
            private final double turbulence;
            private final double glow;
            private final double shadowStrength;
            private final double rotationSpeed;
            private final List<Vec3> colors;

            Style(String name, double innerFraction, double haze, double turbulence, double glow, double shadowStrength,
                  double rotationSpeed, Vec3... colors) {
                this.name = name;
                this.innerFraction = innerFraction;
                this.haze = haze;
                this.turbulence = turbulence;
                this.glow = glow;
                this.shadowStrength = shadowStrength;
                this.rotationSpeed = rotationSpeed;
                this.colors = List.of(colors);
            }

            @Override
            public String getSerializedName() {
                return name;
            }
        }
    }
}

package com.eithriela.reconstructingscience.space;

import com.eithriela.reconstructingscience.planet.PlanetWorldgen;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * A massive object in a space dimension: a star, planet, moon or asteroid. Loaded from the datapack registry
 * {@code reconstructingscience:celestial_body}, so each body is one file at
 * {@code data/<namespace>/reconstructingscience/celestial_body/<name>.json}. A star system is simply every body that
 * names the same space dimension, so a system can have any number of stars, and a third-party datapack can add bodies
 * to an existing system (or replace one by reusing its id).
 *
 * <p>Bodies are fixed in place and do not attract each other. Each one pulls on sub-levels, players and entities with
 * {@code a = G * mass / r^2} (see {@link GravityField}); orbits, escape velocities and balance points follow from that.
 * Inside a lighter body's Hill sphere, the pull of the other bodies on its centre is subtracted, as if it fell freely with them.
 *
 * <p>Units: blocks, seconds and the mod's mass unit, with {@link GravityField#G} = 1. A body's surface gravity is
 * {@code mass / radius^2} blocks/s^2; Sable's 1 g is {@link GravityField#STANDARD_GRAVITY} = 11 blocks/s^2.
 *
 * @param dimension the space dimension the body is in
 * @param kind      what the body is; informational only, every kind follows the same physics
 * @param mass      mass in mod units (surface gravity = mass / radius^2)
 * @param radius    radius in blocks
 * @param position  centre of the body in the space dimension
 * @param surface   the dimension that is the body's surface, if ships can land on it
 * @param appearance how the shader pack draws the body; see {@link BodyAppearance}
 * @param luminosity a star's light output relative to the Sun (1.0, the overworld's star); sets Solar Panel output.
 *                   Optional, default 1.0. Ignored for bodies that are not stars.
 */
public record CelestialBody(
        ResourceKey<Level> dimension,
        Kind kind,
        double mass,
        double radius,
        Vec3 position,
        Optional<Surface> surface,
        Optional<BodyAppearance> appearance,
        double luminosity
) {
    public static final Codec<CelestialBody> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(CelestialBody::dimension),
            Kind.CODEC.optionalFieldOf("kind", Kind.PLANET).forGetter(CelestialBody::kind),
            Codec.doubleRange(0.0, Double.MAX_VALUE).fieldOf("mass").forGetter(CelestialBody::mass),
            Codec.doubleRange(1.0, 100_000.0).fieldOf("radius").forGetter(CelestialBody::radius),
            Vec3.CODEC.fieldOf("position").forGetter(CelestialBody::position),
            Surface.CODEC.optionalFieldOf("surface").forGetter(CelestialBody::surface),
            BodyAppearance.CODEC.optionalFieldOf("appearance").forGetter(CelestialBody::appearance),
            Codec.doubleRange(0.0, Double.MAX_VALUE).optionalFieldOf("luminosity", 1.0).forGetter(CelestialBody::luminosity)
    ).apply(instance, CelestialBody::new));

    /** The body's appearance, or the default one for its kind. */
    public BodyAppearance resolvedAppearance() {
        return appearance.orElseGet(() -> BodyAppearance.defaultFor(kind));
    }

    /** Gravitational acceleration at the body's surface, in blocks/s^2. */
    public double surfaceGravity() {
        return GravityField.G * mass / (radius * radius);
    }

    /**
     * Links a body to the dimension that represents its surface, and sets where ships cross between the two.
     *
     * @param dimension    the surface dimension, for example {@code minecraft:overworld}
     * @param exitHeight   leaving: above this y in the surface dimension, ships move to space
     * @param entryHeight  arriving: ships coming down from space appear at this y in the surface dimension
     * @param spaceMargin  in space, ships arrive this many blocks above the radius
     * @param landingMargin in space, ships land when they get closer than {@code radius + landingMargin} to the
     *                     centre. At most {@code spaceMargin}. Keeping it below {@code spaceMargin} leaves room for an
     *                     orbit through the arrival point, which otherwise always comes back to the landing line.
     * @param worldgen     if present, {@code dimension} is not a datapack dimension: the planet generator creates it
     *                     the first time it is needed, from these settings and the body itself
     */
    public record Surface(ResourceKey<Level> dimension, double exitHeight, double entryHeight, double spaceMargin,
                          double landingMargin, Optional<PlanetWorldgen> worldgen) {
        public static final Codec<Surface> CODEC = RecordCodecBuilder.<Surface>create(instance -> instance.group(
                ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Surface::dimension),
                Codec.DOUBLE.optionalFieldOf("exit_height", 2000.0).forGetter(Surface::exitHeight),
                Codec.DOUBLE.optionalFieldOf("entry_height", 1800.0).forGetter(Surface::entryHeight),
                Codec.doubleRange(0.0, 100_000.0).optionalFieldOf("space_margin", 200.0).forGetter(Surface::spaceMargin),
                Codec.doubleRange(0.0, 100_000.0).optionalFieldOf("landing_margin", 100.0).forGetter(Surface::landingMargin),
                PlanetWorldgen.CODEC.optionalFieldOf("worldgen").forGetter(Surface::worldgen)
        ).apply(instance, Surface::new)).validate(surface -> surface.landingMargin() <= surface.spaceMargin()
                ? DataResult.success(surface)
                : DataResult.error(() -> "landing_margin " + surface.landingMargin()
                        + " is above space_margin " + surface.spaceMargin() + "; ships would land as soon as they arrive"));
    }

    public enum Kind implements StringRepresentable {
        STAR("star"),
        PLANET("planet"),
        MOON("moon"),
        ASTEROID("asteroid");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}

package com.eithriela.reconstructingscience.space;

import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysics;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/**
 * Newtonian gravity of the celestial bodies in a space dimension. This is the only gravity in space: the acceleration
 * at a point is the sum of every body's pull, {@code G * mass / r^2} toward its centre. Inside a body the pull falls off
 * linearly to zero at the centre (a uniform-density sphere), so the field has no singularity.
 *
 * <p>Bodies are fixed in place. A real planet falls toward its star together with everything near it, so near the
 * planet only the star's tidal pull (the difference across the neighbourhood) is felt. Fixed bodies don't fall, so
 * without help a star's pull would act on low orbits as a constant push in one direction and wreck them. To make up
 * for that, each body that is lighter than the body pulling on it hardest has a Hill sphere, of radius
 * {@code d * cbrt(m / 3M)}, and inside it gravity is measured in that body's free-falling frame: the pull that every
 * other body exerts on the body's centre is subtracted. Where Hill spheres nest (a moon's inside a planet's), the
 * smallest one applies. Everything else (orbits, escape velocity, balance points) comes from integrating the result.
 */
public final class GravityField {
    /** Gravitational constant, in blocks^3 / (mass unit * s^2). Masses in the datapack are scaled to it. */
    public static final double G = 1.0;

    /** Sable's Overworld gravity, the mod's 1 g: 11 blocks/s^2. */
    public static final double STANDARD_GRAVITY = -DimensionPhysics.DEFAULT_GRAVITY.y();

    /** Body systems per registry instance (the server's and the client's are separate), per dimension. */
    private static final Map<Registry<CelestialBody>, Map<ResourceKey<Level>, Bodies>> CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    private GravityField() {
    }

    /**
     * The bodies of one space dimension, with each body's Hill sphere and free-fall frame worked out once.
     *
     * @param list              the bodies
     * @param hillRadius        per body, its Hill sphere radius, or 0 if it has none
     * @param frameAcceleration per body, the pull of every other body on its centre
     */
    public record Bodies(List<CelestialBody> list, double[] hillRadius, Vec3[] frameAcceleration) {
        static final Bodies EMPTY = new Bodies(List.of(), new double[0], new Vec3[0]);

        public boolean isEmpty() {
            return list.isEmpty();
        }

        static Bodies of(List<CelestialBody> list) {
            int count = list.size();
            double[] hillRadius = new double[count];
            Vec3[] frameAcceleration = new Vec3[count];
            for (int i = 0; i < count; i++) {
                CelestialBody body = list.get(i);
                Vec3 centre = body.position();
                Vector3d sum = new Vector3d();
                Vector3d pull = new Vector3d();
                CelestialBody strongest = null;
                double strongestPull = 0.0;
                for (int j = 0; j < count; j++) {
                    if (j == i) {
                        continue;
                    }
                    CelestialBody other = list.get(j);
                    pullOf(other, centre.x, centre.y, centre.z, pull);
                    sum.add(pull);
                    double magnitude = pull.length();
                    if (magnitude > strongestPull) {
                        strongestPull = magnitude;
                        strongest = other;
                    }
                }
                if (strongest != null && strongest.mass() > body.mass()) {
                    double distance = centre.distanceTo(strongest.position());
                    hillRadius[i] = distance * Math.cbrt(body.mass() / (3.0 * strongest.mass()));
                    frameAcceleration[i] = new Vec3(sum.x, sum.y, sum.z);
                } else {
                    frameAcceleration[i] = Vec3.ZERO;
                }
            }
            return new Bodies(List.copyOf(list), hillRadius, frameAcceleration);
        }
    }

    /** The registry of celestial bodies as {@code level} sees it, or {@code null} before registries are loaded. */
    public static Registry<CelestialBody> registry(Level level) {
        return level.registryAccess().registry(ModSpace.CELESTIAL_BODY).orElse(null);
    }

    /** Every celestial body in {@code level}'s dimension. Empty outside space dimensions. */
    public static List<CelestialBody> bodiesIn(Level level) {
        return fieldIn(level).list();
    }

    /** The star a system is built around: the most massive one of {@code bodies}. Empty if there is no star. */
    public static Optional<CelestialBody> mainStar(List<CelestialBody> bodies) {
        return bodies.stream()
                .filter(body -> body.kind() == CelestialBody.Kind.STAR)
                .max(Comparator.comparingDouble(CelestialBody::mass));
    }

    /** The bodies in {@code level}'s dimension, ready for {@link #acceleration}. Empty outside space dimensions. */
    public static Bodies fieldIn(Level level) {
        return fieldIn(level, level.dimension());
    }

    /** The bodies in any dimension, as the registry of {@code level} has them. Empty outside space dimensions. */
    public static Bodies fieldIn(Level level, ResourceKey<Level> dimension) {
        Registry<CelestialBody> registry = registry(level);
        if (registry == null) {
            return Bodies.EMPTY;
        }
        return CACHE.computeIfAbsent(registry, GravityField::groupByDimension).getOrDefault(dimension, Bodies.EMPTY);
    }

    private static Map<ResourceKey<Level>, Bodies> groupByDimension(Registry<CelestialBody> registry) {
        Map<ResourceKey<Level>, List<CelestialBody>> byDimension = new HashMap<>();
        for (CelestialBody body : registry) {
            byDimension.computeIfAbsent(body.dimension(), key -> new ArrayList<>()).add(body);
        }
        Map<ResourceKey<Level>, Bodies> result = new HashMap<>();
        byDimension.forEach((key, list) -> result.put(key, Bodies.of(list)));
        return result;
    }

    /**
     * Gravitational acceleration at {@code (x, y, z)}, in blocks/s^2, written to {@code dest}. Inside a Hill sphere it
     * is relative to that body's free-falling frame (see the class description).
     */
    public static Vector3d acceleration(Bodies bodies, double x, double y, double z, Vector3d dest) {
        dest.zero();
        Vector3d pull = new Vector3d();
        int frame = -1;
        double frameRadius = Double.MAX_VALUE;
        List<CelestialBody> list = bodies.list();
        for (int i = 0; i < list.size(); i++) {
            CelestialBody body = list.get(i);
            pullOf(body, x, y, z, pull);
            dest.add(pull);
            double hillRadius = bodies.hillRadius()[i];
            if (hillRadius > 0.0 && hillRadius < frameRadius && body.position().distanceToSqr(x, y, z) < hillRadius * hillRadius) {
                frame = i;
                frameRadius = hillRadius;
            }
        }
        if (frame >= 0) {
            Vec3 frameAcceleration = bodies.frameAcceleration()[frame];
            dest.sub(frameAcceleration.x, frameAcceleration.y, frameAcceleration.z);
        }
        return dest;
    }

    /** One body's pull at {@code (x, y, z)}, written to {@code dest}. */
    private static Vector3d pullOf(CelestialBody body, double x, double y, double z, Vector3d dest) {
        Vec3 centre = body.position();
        double dx = centre.x - x;
        double dy = centre.y - y;
        double dz = centre.z - z;
        double distanceSquared = dx * dx + dy * dy + dz * dz;
        double distance = Math.sqrt(distanceSquared);
        double radius = body.radius();
        double mu = G * body.mass();
        // Outside: mu / r^2 along the unit vector, i.e. mu / r^3 times the offset. Inside: mu * r / R^3.
        double scale = distance >= radius ? mu / (distanceSquared * distance) : mu / (radius * radius * radius);
        return dest.set(dx * scale, dy * scale, dz * scale);
    }
}

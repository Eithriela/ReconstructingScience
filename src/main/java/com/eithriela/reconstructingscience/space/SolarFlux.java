package com.eithriela.reconstructingscience.space;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * Starlight at a position, relative to what the overworld gets from its star. Each star in the system adds
 * {@code luminosity / distance^2} (inverse-square law, see {@link CelestialBody#luminosity()}), so a system with
 * several stars sums them all.
 * <ul>
 *     <li>In a space dimension, the distance is from the position itself (on a Sable ship, its position in the world)
 *     to each star of that dimension.</li>
 *     <li>In a planet's surface dimension (a body whose {@code surface} names it), the distance is from the planet's
 *     centre to each star of the planet's system.</li>
 *     <li>Any other dimension gets no starlight.</li>
 * </ul>
 * The overworld's planet (the body whose surface is {@code minecraft:overworld}) is the reference, 1.0.
 */
public final class SolarFlux {
    /** Used as the reference if no body has the overworld as its surface: a Sun-like star this far away. */
    private static final double FALLBACK_REFERENCE_DISTANCE = 40_000.0;

    private SolarFlux() {
    }

    /** Starlight at {@code pos} in {@code level}, relative to the overworld's (1.0). */
    public static double relativeAt(Level level, BlockPos pos) {
        Registry<CelestialBody> registry = GravityField.registry(level);
        if (registry == null) return 0.0;

        double flux;
        if (ModSpace.isSpace(level)) {
            flux = fluxAt(registry, level.dimension(), worldPosition(level, pos));
        } else {
            CelestialBody planet = planetWithSurface(registry, level.dimension());
            if (planet == null) return 0.0;
            flux = fluxAt(registry, planet.dimension(), planet.position());
        }
        return flux / referenceFlux(registry);
    }

    private static double referenceFlux(Registry<CelestialBody> registry) {
        CelestialBody overworld = planetWithSurface(registry, Level.OVERWORLD);
        double flux = overworld == null ? 0.0 : fluxAt(registry, overworld.dimension(), overworld.position());
        return flux > 0.0 ? flux : 1.0 / (FALLBACK_REFERENCE_DISTANCE * FALLBACK_REFERENCE_DISTANCE);
    }

    /** Sum of {@code luminosity / distance^2} over the stars of {@code system}, at {@code point}. */
    private static double fluxAt(Registry<CelestialBody> registry, ResourceKey<Level> system, Vec3 point) {
        double flux = 0.0;
        for (CelestialBody body : registry) {
            if (body.kind() != CelestialBody.Kind.STAR || !body.dimension().equals(system)) continue;
            // Never closer than the star's surface, so a point inside a star does not divide by ~zero.
            double distance = Math.max(body.position().distanceTo(point), body.radius());
            flux += body.luminosity() / (distance * distance);
        }
        return flux;
    }

    private static CelestialBody planetWithSurface(Registry<CelestialBody> registry, ResourceKey<Level> surface) {
        for (CelestialBody body : registry) {
            if (body.surface().isPresent() && body.surface().get().dimension().equals(surface)) return body;
        }
        return null;
    }

    /** The block's centre in the world: on a Sable ship, its plot position moved by the ship's pose. */
    private static Vec3 worldPosition(Level level, BlockPos pos) {
        Vec3 centre = Vec3.atCenterOf(pos);
        SubLevel ship = Sable.HELPER.getContaining(level, pos);
        if (ship == null) return centre;
        Vector3d world = ship.logicalPose().transformPosition(new Vector3d(centre.x, centre.y, centre.z), new Vector3d());
        return new Vec3(world.x, world.y, world.z);
    }
}

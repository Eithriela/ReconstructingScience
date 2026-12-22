package com.eithriela.reconstructingscience.client.sky;

import com.eithriela.reconstructingscience.space.BodyAppearance;
import com.eithriela.reconstructingscience.space.CelestialBody;
import com.eithriela.reconstructingscience.space.GravityField;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * The nebula of a star system: the star it surrounds, everything its {@link NebulaVolume} depends on, and which way it
 * is turned.
 *
 * @param star   the star at its centre
 * @param source what the volume is generated from
 * @param tilt   turns directions in the world into the nebula's own axes, before it turns about its axis
 */
record StarNebula(CelestialBody star, Source source, Matrix3d tilt) {
    /**
     * Everything the volume of a nebula is generated from. The same source always gives the same volume.
     *
     * @param planets the planets of the star system, in the nebula's own axes
     */
    record Source(BodyAppearance.Nebula nebula, long seed, double starRadius, List<NebulaField.Planet> planets) {
        NebulaVolume generate() {
            return NebulaVolume.generate(nebula, seed, starRadius, planets);
        }
    }

    /** The nebula of a star system, or null if none of its stars has one. With several, the largest. */
    @Nullable
    static StarNebula of(GravityField.Bodies bodies, @Nullable Registry<CelestialBody> registry) {
        CelestialBody star = null;
        BodyAppearance.Nebula nebula = null;
        for (CelestialBody body : bodies.list()) {
            BodyAppearance.Nebula candidate = body.kind() == CelestialBody.Kind.STAR
                    ? body.resolvedAppearance().nebula().orElse(null) : null;
            if (candidate != null && (nebula == null || candidate.radius() > nebula.radius())) {
                star = body;
                nebula = candidate;
            }
        }
        if (nebula == null) {
            return null;
        }

        Matrix3d tilt = tilt(Math.toRadians(nebula.inclination()), Math.toRadians(nebula.tiltDirection()));
        List<NebulaField.Planet> planets = new ArrayList<>();
        // Only accretion discs depend on the planets.
        if (nebula.style() == BodyAppearance.Nebula.Style.ACCRETION_DISC) {
            for (int i = 0; i < bodies.list().size(); i++) {
                CelestialBody body = bodies.list().get(i);
                if (body.kind() != CelestialBody.Kind.PLANET) {
                    continue;
                }
                Vec3 offset = body.position().subtract(star.position());
                double radius = Math.max(body.radius(), body.resolvedAppearance().rings()
                        .map(BodyAppearance.Rings::outerRadius).orElse(0.0));
                planets.add(new NebulaField.Planet(tilt.transform(new Vector3d(offset.x, offset.y, offset.z)), radius,
                        bodies.hillRadius()[i]));
            }
        }
        ResourceLocation id = registry == null ? null : registry.getKey(star);
        long seed = nebula.seed().map(Integer::longValue)
                .orElse((long) (id == null ? star.position().hashCode() : id.toString().hashCode()));
        return new StarNebula(star, new Source(nebula, seed, star.radius(), List.copyOf(planets)), tilt);
    }

    /**
     * The matrix that turns world axes into the nebula's own: its axis (y) is tilted by {@code inclination}, so that its
     * equator rises highest towards {@code direction}, as for {@link BodyAppearance.Rings}. Angles in radians.
     */
    private static Matrix3d tilt(double inclination, double direction) {
        double cosD = Math.cos(direction);
        double sinD = Math.sin(direction);
        double cosI = Math.cos(inclination);
        double sinI = Math.sin(inclination);
        // The equator's highest direction, and the level one at right angles to it, in world axes.
        Vector3d high = new Vector3d(cosI * cosD, sinI, cosI * sinD);
        Vector3d level = new Vector3d(-sinD, 0, cosD);
        Vector3d axis = new Vector3d(-sinI * cosD, cosI, -sinI * sinD);
        // Turned back by the direction, so that a nebula that isn't tilted keeps the world's axes.
        Vector3d x = new Vector3d(high).mul(cosD).fma(-sinD, level);
        Vector3d z = new Vector3d(high).mul(sinD).fma(cosD, level);
        return new Matrix3d().setRow(0, x).setRow(1, axis).setRow(2, z);
    }

    /** The matrix from world axes to the nebula's own at a time in ticks: it slowly turns about its axis. */
    Matrix3d toLocal(double time) {
        double angle = Math.toRadians(time / 1200.0 * source.nebula().resolvedRotationSpeed() % 360.0);
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        Matrix3d turn = new Matrix3d().setRow(0, new Vector3d(cos, 0, sin)).setRow(1, new Vector3d(0, 1, 0))
                .setRow(2, new Vector3d(-sin, 0, cos));
        return turn.mul(tilt);
    }
}

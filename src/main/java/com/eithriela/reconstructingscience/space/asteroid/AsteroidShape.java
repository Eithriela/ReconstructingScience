package com.eithriela.reconstructingscience.space.asteroid;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import org.joml.Matrix3d;
import org.joml.Vector3d;

/**
 * The irregular shape of one asteroid: a few ellipsoid lobes melted together, distorted by noise, with craters cut
 * out. It is built at an arbitrary size (the main lobe is about 2 units long), measured, and then scaled so that it is
 * exactly as wide as asked. Immutable, so any number of threads can read it.
 */
final class AsteroidShape {
    /** The largest an asteroid may be along any axis, in blocks: 50, less a little for rounding to whole blocks. */
    static final double MAX_SIZE = 49.0;

    /** Half the size of the cube the shape is measured in, in units. Every shape fits inside it. */
    private static final double REACH = 2.3;
    /** Measuring points along each edge of that cube. */
    private static final int SAMPLES = 24;
    private static final double SAMPLE_STEP = 2.0 * REACH / (SAMPLES - 1);
    /** How far apart two lobes' surfaces still melt together, in units. */
    private static final double LOBE_BLEND = 0.25;

    private final Lobe[] lobes;
    private final Crater[] craters;
    private final ImprovedNoise noise;

    /** Centre of the bounding box, in units. */
    private final Vector3d centre = new Vector3d();
    /** Half the size of the bounding box, in blocks. */
    private final Vector3d halfSize = new Vector3d();
    private final double unitsPerBlock;

    /**
     * An ellipsoid.
     *
     * @param toUnitSphere turns an offset from the centre into one where the ellipsoid is the unit sphere
     * @param axes         the three semi-axes
     */
    private record Lobe(Vector3d centre, Matrix3d toUnitSphere, Vector3d axes) {
        /** Roughly the distance to the surface: positive inside, negative outside. */
        double depth(double x, double y, double z) {
            double dx = x - centre.x;
            double dy = y - centre.y;
            double dz = z - centre.z;
            Matrix3d m = toUnitSphere;
            double ux = m.m00 * dx + m.m10 * dy + m.m20 * dz;
            double uy = m.m01 * dx + m.m11 * dy + m.m21 * dz;
            double uz = m.m02 * dx + m.m12 * dy + m.m22 * dz;
            double radius = Math.sqrt(ux * ux + uy * uy + uz * uz);
            if (radius < 1.0E-6) {
                return axes.z;
            }
            // How fast radius grows with distance here. Dividing by it turns radius into a distance.
            double slope = Math.sqrt(Mth.square(ux / axes.x) + Mth.square(uy / axes.y) + Mth.square(uz / axes.z)) / radius;
            return (1.0 - radius) / slope;
        }

        /** Distance from the centre to the surface in the direction of a unit vector. */
        double radiusToward(Vector3d direction) {
            return 1.0 / toUnitSphere.transform(direction, new Vector3d()).length();
        }
    }

    /** A sphere cut out of the surface. */
    private record Crater(Vector3d centre, double radius) {
    }

    /** @param width the longer of the two horizontal sizes, in blocks. Smaller if the asteroid would get too tall */
    AsteroidShape(RandomSource random, double width) {
        noise = new ImprovedNoise(random);
        lobes = new Lobe[1 + random.nextInt(4)];
        lobes[0] = lobe(random, new Vector3d(), 1.0);
        for (int i = 1; i < lobes.length; i++) {
            // Its centre is always inside the main lobe, so the two hold together.
            Vector3d direction = direction(random);
            double distance = lobes[0].radiusToward(direction) * Mth.lerp(random.nextDouble(), 0.6, 0.95);
            lobes[i] = lobe(random, direction.mul(distance), Mth.lerp(random.nextDouble(), 0.4, 0.75));
        }

        // The craters go on the finished surface, so they are left out while it is being searched for.
        Crater[] found = new Crater[2 + random.nextInt(7)];
        for (int i = 0; i < found.length; i++) {
            double radius = Mth.lerp(random.nextDouble() * random.nextDouble(), 0.12, 0.45);
            found[i] = crater(direction(random), radius, Mth.lerp(random.nextDouble(), 0.4, 0.75));
        }
        craters = found;

        unitsPerBlock = measure(width);
    }

    private static Lobe lobe(RandomSource random, Vector3d centre, double size) {
        double b = size * Mth.lerp(random.nextDouble(), 0.6, 0.95);
        double c = size * Mth.lerp(random.nextDouble(), 0.5, 0.85);
        Vector3d axis = direction(random);
        Matrix3d toUnitSphere = new Matrix3d()
                .scaling(1.0 / size, 1.0 / b, 1.0 / c)
                .rotate(random.nextDouble() * Math.PI, axis.x, axis.y, axis.z);
        return new Lobe(centre, toUnitSphere, new Vector3d(size, b, c));
    }

    /** A random unit vector, every direction equally likely. */
    private static Vector3d direction(RandomSource random) {
        double y = random.nextDouble() * 2.0 - 1.0;
        double angle = random.nextDouble() * 2.0 * Math.PI;
        double horizontal = Math.sqrt(1.0 - y * y);
        return new Vector3d(horizontal * Math.cos(angle), y, horizontal * Math.sin(angle));
    }

    /** @param rise how far the crater's sphere sits out of the surface, relative to its radius: higher is shallower */
    private Crater crater(Vector3d direction, double radius, double rise) {
        double surface = REACH;
        while (surface > 0.0 && body(direction.x * surface, direction.y * surface, direction.z * surface) <= 0.0) {
            surface -= 0.02;
        }
        return new Crater(direction.mul(surface + radius * rise), radius);
    }

    /** Depth below the surface before the craters are cut out, in units. Negative outside. */
    private double body(double x, double y, double z) {
        double depth = lobes[0].depth(x, y, z);
        for (int i = 1; i < lobes.length; i++) {
            double other = lobes[i].depth(x, y, z);
            double blend = Math.max(LOBE_BLEND - Math.abs(depth - other), 0.0);
            depth = Math.max(depth, other) + blend * blend / (4.0 * LOBE_BLEND);
        }
        // Lumps, bumps and roughness. Each octave is too weak to break pieces off the asteroid.
        return depth
                + 0.28 * noise.noise(x * 0.9, y * 0.9, z * 0.9)
                + 0.11 * noise.noise(x * 2.3 + 40.0, y * 2.3, z * 2.3)
                + 0.035 * noise.noise(x * 6.1 + 80.0, y * 6.1, z * 6.1);
    }

    private double depth(double x, double y, double z) {
        double depth = body(x, y, z);
        for (Crater crater : craters) {
            double dx = x - crater.centre.x;
            double dy = y - crater.centre.y;
            double dz = z - crater.centre.z;
            depth = Math.min(depth, Math.sqrt(dx * dx + dy * dy + dz * dz) - crater.radius);
        }
        return depth;
    }

    /** Finds the bounding box, sets {@link #centre} and {@link #halfSize}, and returns the scale in units per block. */
    private double measure(double width) {
        double[] depths = new double[SAMPLES * SAMPLES * SAMPLES];
        for (int i = 0, index = 0; i < SAMPLES; i++) {
            for (int j = 0; j < SAMPLES; j++) {
                for (int k = 0; k < SAMPLES; k++) {
                    depths[index++] = depth(i * SAMPLE_STEP - REACH, j * SAMPLE_STEP - REACH, k * SAMPLE_STEP - REACH);
                }
            }
        }
        double[] min = new double[3];
        double[] max = new double[3];
        for (int axis = 0; axis < 3; axis++) {
            min[axis] = -extent(depths, axis, -1);
            max[axis] = extent(depths, axis, 1);
        }
        centre.set(min[0] + max[0], min[1] + max[1], min[2] + max[2]).mul(0.5);
        halfSize.set(max[0] - min[0], max[1] - min[1], max[2] - min[2]).mul(0.5);
        double blocksPerUnit = Math.min(width / (2.0 * Math.max(halfSize.x, halfSize.z)), MAX_SIZE / (2.0 * halfSize.y));
        halfSize.mul(blocksPerUnit);
        return 1.0 / blocksPerUnit;
    }

    /**
     * How far the shape reaches from the origin along an axis (0 = x, 1 = y, 2 = z), in units. The measuring points
     * give the rough place of the tip, and a search around it finds the tip itself.
     *
     * @param sign 1 for the positive direction, -1 for the negative one
     */
    private double extent(double[] depths, int axis, int sign) {
        int[] strides = {SAMPLES * SAMPLES, SAMPLES, 1};
        int along = strides[axis];
        int across = strides[(axis + 1) % 3];
        int up = strides[(axis + 2) % 3];
        double reach = -REACH;
        double tipJ = 0.0;
        double tipK = 0.0;
        for (int j = 0; j < SAMPLES; j++) {
            for (int k = 0; k < SAMPLES; k++) {
                int row = j * across + k * up + (sign > 0 ? 0 : (SAMPLES - 1) * along);
                for (int i = SAMPLES - 2; i >= 0; i--) {
                    double inside = depths[row + sign * i * along];
                    if (inside <= 0.0) {
                        continue;
                    }
                    // The surface is between this point and the next one out, about where a straight line crosses zero.
                    double outside = depths[row + sign * (i + 1) * along];
                    double crossing = (i + (outside < 0.0 ? inside / (inside - outside) : 1.0)) * SAMPLE_STEP - REACH;
                    if (crossing > reach) {
                        reach = crossing;
                        tipJ = j * SAMPLE_STEP - REACH;
                        tipK = k * SAMPLE_STEP - REACH;
                    }
                    break;
                }
            }
        }
        for (double step = SAMPLE_STEP / 2.0; step > 0.01; step /= 2.0) {
            double fromJ = tipJ;
            double fromK = tipK;
            for (int j = -2; j <= 2; j++) {
                for (int k = -2; k <= 2; k++) {
                    double atJ = fromJ + j * step;
                    double atK = fromK + k * step;
                    // Any point of the shape beyond the tip so far becomes the new tip.
                    for (double beyond = reach + SAMPLE_STEP; beyond > reach; beyond -= 0.01) {
                        if (depthOnAxis(axis, sign * beyond, atJ, atK) > 0.0) {
                            reach = beyond;
                            tipJ = atJ;
                            tipK = atK;
                        }
                    }
                }
            }
        }
        return reach;
    }

    /** The depth at a point given by its coordinate along {@code axis} and those along the two axes after it. */
    private double depthOnAxis(int axis, double a, double b, double c) {
        return switch (axis) {
            case 0 -> depth(a, b, c);
            case 1 -> depth(c, a, b);
            default -> depth(b, c, a);
        };
    }

    /** Half the size of the bounding box along each axis, in blocks. */
    Vector3d halfSize() {
        return halfSize;
    }

    /** Whether a point is inside the asteroid. The coordinates are blocks from the centre of the bounding box. */
    boolean contains(double x, double y, double z) {
        return depth(x * unitsPerBlock + centre.x, y * unitsPerBlock + centre.y, z * unitsPerBlock + centre.z) > 0.0;
    }
}

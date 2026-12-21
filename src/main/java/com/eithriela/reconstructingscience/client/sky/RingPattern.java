package com.eithriela.reconstructingscience.client.sky;

import com.eithriela.reconstructingscience.space.BodyAppearance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/**
 * What a ring system looks like across its width, generated from its {@link BodyAppearance.Rings} settings: at
 * {@link #SAMPLES} evenly spaced radii from the inner edge (u = 0) to the outer edge (u = 1), how much light the
 * rings block seen face-on, and their colour. The shader pack only looks the result up ({@link RingProfiles}), so the
 * pattern can be as detailed as it likes and costs nothing per frame. The same settings and seed always give the same
 * pattern.
 */
final class RingPattern {
    static final int SAMPLES = 1024;
    /** Points averaged into each sample, so bands finer than a sample don't alias. */
    private static final int SUBSAMPLES = 4;

    /**
     * @param opacity face-on opacity of each sample, 0 to 1
     * @param color   red, green and blue of each sample, interleaved, on the same scale as the body file's colours
     */
    record Profile(float[] opacity, float[] color) {
    }

    private RingPattern() {
    }

    static Profile generate(BodyAppearance.Rings rings, long seed) {
        Generator generator = new Generator(rings, seed);
        float[] opacity = new float[SAMPLES];
        float[] color = new float[SAMPLES * 3];
        double[] rgb = new double[3];
        double maxOpacity = rings.resolvedOpacity();
        for (int i = 0; i < SAMPLES; i++) {
            double density = 0.0;
            double r = 0.0;
            double g = 0.0;
            double b = 0.0;
            for (int j = 0; j < SUBSAMPLES; j++) {
                double u = (i + (j + 0.5) / SUBSAMPLES) / SAMPLES;
                double d = generator.density(u);
                generator.color(u, d, rgb);
                density += d;
                r += rgb[0];
                g += rgb[1];
                b += rgb[2];
            }
            opacity[i] = (float) (maxOpacity * Mth.clamp(density / SUBSAMPLES, 0.0, 1.0));
            color[i * 3] = (float) Mth.clamp(r / SUBSAMPLES, 0.0, 1.0);
            color[i * 3 + 1] = (float) Mth.clamp(g / SUBSAMPLES, 0.0, 1.0);
            color[i * 3 + 2] = (float) Mth.clamp(b / SUBSAMPLES, 0.0, 1.0);
        }
        return new Profile(opacity, color);
    }

    /** The pattern of one ring system. Densities run from 0 (empty) to 1 (the rings' full opacity). */
    private static final class Generator {
        private final BodyAppearance.Rings rings;
        private final BodyAppearance.Rings.Style style;
        private final long seed;
        private final int bands;
        private final double variation;

        /** Gaps: centre and width, in u. The divisions come first, then the gaps given in the body file. */
        private final double[] gapCentre;
        private final double[] gapWidth;
        private final int divisions;
        /** Banded: density and brightness of each zone between two divisions, inside to outside. */
        private final double[] zoneDensity;
        private final double[] zoneTint;
        /** Ringlets: centre, width, density and brightness of each one. */
        private final double[] ringletCentre;
        private final double[] ringletWidth;
        private final double[] ringletDensity;
        private final double[] ringletTint;
        /** Diffuse: where the main ring is, how wide, and how far the outer part fades out. */
        private final double peak;
        private final double peakWidth;
        private final double tail;

        Generator(BodyAppearance.Rings rings, long seed) {
            this.rings = rings;
            this.style = rings.style();
            this.seed = seed;
            this.bands = rings.resolvedBands();
            this.variation = rings.colorVariation();
            Random random = new Random(seed);
            double width = rings.outerRadius() - rings.innerRadius();

            divisions = rings.resolvedDivisions();
            int gapCount = divisions + rings.gaps().size();
            gapCentre = new double[gapCount];
            gapWidth = new double[gapCount];
            for (int i = 0; i < divisions; i++) {
                // Spread out over the width, one in each stretch, mostly narrow and now and then a broad one.
                gapCentre[i] = (i + 1 + (random.nextDouble() - 0.5) * 0.6) / (divisions + 1);
                double size = random.nextDouble();
                gapWidth[i] = 0.006 + 0.045 * size * size;
            }
            for (int i = 0; i < rings.gaps().size(); i++) {
                BodyAppearance.Rings.Gap gap = rings.gaps().get(i);
                gapCentre[divisions + i] = (gap.radius() - rings.innerRadius()) / width;
                gapWidth[divisions + i] = gap.width() / width;
            }

            // A faint innermost zone, then denser ones, the densest at full opacity.
            zoneDensity = new double[divisions + 1];
            zoneTint = new double[divisions + 1];
            double densest = 0.0;
            for (int i = 0; i <= divisions; i++) {
                zoneDensity[i] = i == 0 && divisions >= 2
                        ? 0.15 + 0.2 * random.nextDouble()
                        : 0.45 + 0.55 * random.nextDouble();
                zoneTint[i] = 1.0 + variation * (random.nextDouble() - 0.5) * 0.6;
                densest = Math.max(densest, zoneDensity[i]);
            }
            for (int i = 0; i <= divisions; i++) {
                zoneDensity[i] /= densest;
            }

            // One ringlet in each equal stretch of the width; the outermost is the broadest and densest.
            int ringlets = Math.max(1, bands);
            ringletCentre = new double[ringlets];
            ringletWidth = new double[ringlets];
            ringletDensity = new double[ringlets];
            ringletTint = new double[ringlets];
            for (int i = 0; i < ringlets; i++) {
                boolean outermost = i == ringlets - 1;
                ringletCentre[i] = 0.02 + 0.96 * (i + 0.2 + 0.6 * random.nextDouble()) / ringlets;
                ringletWidth[i] = (0.08 + 0.22 * random.nextDouble()) / ringlets * (outermost ? 1.8 : 1.0);
                ringletDensity[i] = outermost ? 1.0 : 0.55 + 0.45 * random.nextDouble();
                ringletTint[i] = 1.0 + variation * (random.nextDouble() - 0.5) * 0.6;
            }

            peak = 0.12 + 0.2 * random.nextDouble();
            peakWidth = 0.05 + 0.05 * random.nextDouble();
            tail = 0.25 + 0.2 * random.nextDouble();
        }

        double density(double u) {
            double density = switch (style) {
                case BANDED -> banded(u);
                case RINGLETS -> ringlets(u);
                case DIFFUSE -> diffuse(u);
                case UNIFORM -> smoothstep(0.0, 0.04, u) * smoothstep(1.0, 0.96, u)
                        * (0.9 + 0.2 * fbm(seed + 11, u * Math.max(1, bands), 3));
            };
            for (int i = 0; i < gapCentre.length; i++) {
                double distance = Math.abs(u - gapCentre[i]) / (0.5 * gapWidth[i]);
                density *= 0.03 + 0.97 * smoothstep(0.7, 1.0, distance);
            }
            return density;
        }

        /** Zones of different density between the divisions, each made of many fine bands. */
        private double banded(double u) {
            double fine = smoothstep(0.2, 0.8, fbm(seed + 1, u * Math.max(1, bands), 4));
            double broad = fbm(seed + 2, u * Math.max(2.0, bands / 8.0), 2);
            double edges = smoothstep(0.0, 0.03, u) * smoothstep(1.0, 0.992, u);
            return zoneDensity[zone(u)] * (0.35 + 0.65 * fine) * (0.75 + 0.5 * broad) * edges;
        }

        private double ringlets(double u) {
            double density = 0.015 + 0.02 * fbm(seed + 3, u * 7.0, 2);
            for (int i = 0; i < ringletCentre.length; i++) {
                double distance = Math.abs(u - ringletCentre[i]) / (0.5 * ringletWidth[i]);
                if (distance < 1.0) {
                    double inside = 0.85 + 0.3 * noise(seed + 4 + i, u / ringletWidth[i] * 6.0);
                    density = Math.max(density, ringletDensity[i] * (1.0 - smoothstep(0.6, 1.0, distance)) * inside);
                }
            }
            return density;
        }

        /** A brighter main ring, a halo thinning towards the planet inside it, and a long fading outer part. */
        private double diffuse(double u) {
            double offset = (u - peak) / peakWidth;
            double main = Math.exp(-offset * offset);
            double around = u < peak ? 0.25 * Math.pow(u / peak, 1.5) : 0.35 * Math.exp(-(u - peak) / tail);
            double streaks = 0.75 + 0.5 * fbm(seed + 5, u * Math.max(1, bands) * 4.0, 3);
            return Math.max(main, around) * streaks * smoothstep(1.0, 0.9, u);
        }

        /** The colour at u, blended from the inner to the outer colour and varied band by band. */
        void color(double u, double density, double[] out) {
            Vec3 inner = rings.color();
            Vec3 outer = rings.resolvedOuterColor();
            double tint = switch (style) {
                case BANDED -> zoneTint[zone(u)];
                case RINGLETS -> ringletTint[nearestRinglet(u)];
                default -> 1.0;
            };
            double brightness = tint * (1.0 + variation * 0.9 * (fbm(seed + 6, u * Math.max(4, bands) * 0.7, 3) - 0.5))
                    * (0.9 + 0.1 * density);
            out[0] = Mth.lerp(u, inner.x, outer.x) * brightness * hue(u, 0);
            out[1] = Mth.lerp(u, inner.y, outer.y) * brightness * hue(u, 1);
            out[2] = Mth.lerp(u, inner.z, outer.z) * brightness * hue(u, 2);
        }

        /** Slow, slight shifts of one colour channel across the width. */
        private double hue(double u, int channel) {
            return 1.0 + variation * 0.35 * (fbm(seed + 7 + channel, u * 5.0, 2) - 0.5);
        }

        /** Banded: the zone u is in. Zone i lies between division i - 1 and division i. */
        private int zone(double u) {
            int zone = 0;
            for (int i = 0; i < divisions; i++) {
                if (u > gapCentre[i]) {
                    zone++;
                }
            }
            return zone;
        }

        private int nearestRinglet(double u) {
            int nearest = 0;
            for (int i = 1; i < ringletCentre.length; i++) {
                if (Math.abs(u - ringletCentre[i]) < Math.abs(u - ringletCentre[nearest])) {
                    nearest = i;
                }
            }
            return nearest;
        }
    }

    /** 0 below edge0, 1 above edge1, smooth between; edge0 may be above edge1 for a falling edge. */
    private static double smoothstep(double edge0, double edge1, double x) {
        double t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    /** Smooth 1D value noise, 0 to 1. */
    private static double noise(long seed, double x) {
        double cell = Math.floor(x);
        double f = x - cell;
        double s = f * f * (3.0 - 2.0 * f);
        return Mth.lerp(s, lattice(seed, (long) cell), lattice(seed, (long) cell + 1));
    }

    /** Value noise summed over octaves, each twice as fine and half as strong; 0 to 1. */
    private static double fbm(long seed, double x, int octaves) {
        double sum = 0.0;
        double weight = 1.0;
        double total = 0.0;
        for (int i = 0; i < octaves; i++) {
            sum += noise(seed + i * 7919L, x) * weight;
            total += weight;
            x *= 2.03;
            weight *= 0.5;
        }
        return sum / total;
    }

    /** A random value in [0, 1) for each integer point (SplitMix64's mixer). */
    private static double lattice(long seed, long point) {
        long h = point * 0x9E3779B97F4A7C15L + seed * 0xD1B54A32D192ED03L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 11) * 0x1.0p-53;
    }
}

package com.eithriela.reconstructingscience.planet;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;

/** Several octaves of gradient noise. Thread-safe. Results stay within about -1 to 1. */
final class Fbm {
    private final ImprovedNoise[] octaves;
    private final double frequency;
    private final double gain;
    private final double scale;

    /**
     * @param size    size in blocks of the largest features
     * @param octaves each octave has details half as large
     * @param gain    how strong each octave is compared to the one before
     */
    Fbm(PlanetRandom random, double size, int octaves, double gain) {
        this.octaves = new ImprovedNoise[octaves];
        for (int i = 0; i < octaves; i++) this.octaves[i] = new ImprovedNoise(RandomSource.create(random.nextLong()));
        this.frequency = 1.0 / size;
        this.gain = gain;
        double total = 0.0;
        double amplitude = 1.0;
        for (int i = 0; i < octaves; i++) {
            total += amplitude * amplitude;
            amplitude *= gain;
        }
        // Octaves are independent, so their squares add up. 1.7 makes the usual extremes reach about 1.
        this.scale = 1.7 / Math.sqrt(total);
    }

    double at(double x, double z) {
        return at(x, 0.0, z);
    }

    double at(double x, double y, double z) {
        double sum = 0.0;
        double amplitude = scale;
        double f = frequency;
        for (ImprovedNoise octave : octaves) {
            sum += amplitude * octave.noise(x * f, y * f, z * f);
            amplitude *= gain;
            f *= 2.0;
        }
        return sum;
    }

    /** Ridged noise: sharp crests at 1, valleys towards 0. */
    double ridged(double x, double z) {
        double sum = 0.0;
        double total = 0.0;
        double amplitude = 1.0;
        double weight = 1.0;
        double f = frequency;
        for (ImprovedNoise octave : octaves) {
            double ridge = 1.0 - Math.min(1.0, Math.abs(octave.noise(x * f, 0.0, z * f)) * 1.9);
            ridge *= ridge;
            sum += amplitude * ridge * weight;
            total += amplitude;
            weight = Math.min(1.0, ridge * 1.6);
            amplitude *= gain;
            f *= 2.0;
        }
        return sum / total;
    }
}

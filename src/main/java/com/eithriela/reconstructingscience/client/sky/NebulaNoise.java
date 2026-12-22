package com.eithriela.reconstructingscience.client.sky;

import java.util.Random;

/**
 * Seeded 3D gradient noise for {@link NebulaField}, in single precision: a volume takes tens of millions of samples.
 * Immutable, so threads can share it.
 */
final class NebulaNoise {
    /** Perlin's 12 gradient directions, with 4 repeated to fill 16. */
    private static final float[] GRADIENTS = {
            1, 1, 0, -1, 1, 0, 1, -1, 0, -1, -1, 0,
            1, 0, 1, -1, 0, 1, 1, 0, -1, -1, 0, -1,
            0, 1, 1, 0, -1, 1, 0, 1, -1, 0, -1, -1,
            1, 1, 0, -1, 1, 0, 0, -1, 1, 0, -1, -1
    };
    /** Brings the sum of a few octaves to about -1 to 1. */
    private static final float FBM_GAIN = 1.7F;

    private final int[] permutation = new int[512];

    NebulaNoise(long seed) {
        Random random = new Random(seed);
        int[] order = new int[256];
        for (int i = 0; i < 256; i++) {
            order[i] = i;
        }
        for (int i = 255; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int swap = order[i];
            order[i] = order[j];
            order[j] = swap;
        }
        for (int i = 0; i < 512; i++) {
            permutation[i] = order[i & 255];
        }
    }

    /** One octave, about -1 to 1. */
    float noise(float x, float y, float z) {
        return noise(x, y, z, 256);
    }

    /** One octave that repeats every {@code period} units along each axis; {@code period} at most 256. */
    float noise(float x, float y, float z, int period) {
        int cellX = floor(x);
        int cellY = floor(y);
        int cellZ = floor(z);
        float fx = x - cellX;
        float fy = y - cellY;
        float fz = z - cellZ;
        int x0 = Math.floorMod(cellX, period);
        int y0 = Math.floorMod(cellY, period);
        int z0 = Math.floorMod(cellZ, period);
        int x1 = x0 + 1 == period ? 0 : x0 + 1;
        int y1 = y0 + 1 == period ? 0 : y0 + 1;
        int z1 = z0 + 1 == period ? 0 : z0 + 1;
        float u = fx * fx * fx * (fx * (fx * 6 - 15) + 10);
        float v = fy * fy * fy * (fy * (fy * 6 - 15) + 10);
        float w = fz * fz * fz * (fz * (fz * 6 - 15) + 10);
        int[] p = permutation;
        int p00 = p[p[x0] + y0];
        int p01 = p[p[x0] + y1];
        int p10 = p[p[x1] + y0];
        int p11 = p[p[x1] + y1];
        float near = lerp(v,
                lerp(u, gradient(p[p00 + z0], fx, fy, fz), gradient(p[p10 + z0], fx - 1, fy, fz)),
                lerp(u, gradient(p[p01 + z0], fx, fy - 1, fz), gradient(p[p11 + z0], fx - 1, fy - 1, fz)));
        float far = lerp(v,
                lerp(u, gradient(p[p00 + z1], fx, fy, fz - 1), gradient(p[p10 + z1], fx - 1, fy, fz - 1)),
                lerp(u, gradient(p[p01 + z1], fx, fy - 1, fz - 1), gradient(p[p11 + z1], fx - 1, fy - 1, fz - 1)));
        return lerp(w, near, far);
    }

    /** Octaves summed, each twice as fine and half as strong; about -1 to 1. */
    float fbm(float x, float y, float z, int octaves) {
        float sum = 0;
        float weight = 1;
        float total = 0;
        for (int i = 0; i < octaves; i++) {
            sum += noise(x, y, z) * weight;
            total += weight;
            // Not exactly double, and shifted, so the octaves' lattices don't line up.
            x = x * 2.03F + 17.3F;
            y = y * 2.03F + 5.9F;
            z = z * 2.03F + 31.7F;
            weight *= 0.5F;
        }
        return sum / total * FBM_GAIN;
    }

    /** Sharp crests where the noise crosses zero, with finer crests on them; 0 to 1, 1 on a crest. */
    float ridged(float x, float y, float z, int octaves) {
        float sum = 0;
        float weight = 1;
        float total = 0;
        float previous = 1;
        for (int i = 0; i < octaves; i++) {
            float crest = 1 - Math.min(1, Math.abs(noise(x, y, z)) * 2.2F);
            crest *= crest;
            sum += crest * weight * previous;
            total += weight;
            previous = 0.35F + 0.65F * crest; // detail gathers on the crests
            x = x * 2.07F + 11.1F;
            y = y * 2.07F + 23.7F;
            z = z * 2.07F + 3.3F;
            weight *= 0.55F;
        }
        return sum / total;
    }

    private static float gradient(int hash, float x, float y, float z) {
        int i = (hash & 15) * 3;
        return GRADIENTS[i] * x + GRADIENTS[i + 1] * y + GRADIENTS[i + 2] * z;
    }

    private static float lerp(float t, float a, float b) {
        return a + t * (b - a);
    }

    private static int floor(float x) {
        int i = (int) x;
        return x < i ? i - 1 : i;
    }
}

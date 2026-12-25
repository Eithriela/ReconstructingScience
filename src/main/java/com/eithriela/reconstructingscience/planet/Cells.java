package com.eithriela.reconstructingscience.planet;

/**
 * Cellular noise: the plane is divided into square cells with one point each. Finds the nearest point and the second
 * nearest, for craters, spires, plates and columns.
 */
final class Cells {
    private final long seed;
    private final double size;
    private final double jitter;

    /** @param jitter how far points stray from the middle of their cell: 0 gives a square grid, 1 is fully random */
    Cells(long seed, double size, double jitter) {
        this.seed = seed;
        this.size = size;
        this.jitter = jitter;
    }

    /**
     * @param distance  to the nearest point, in blocks
     * @param second    to the second nearest point, in blocks
     * @param hash      random number belonging to the nearest point
     * @param dx        from the nearest point to the position asked for, in blocks
     */
    record Hit(double distance, double second, long hash, double dx, double dz) {
        /** A random number from 0 to 1 belonging to the nearest point; each {@code index} gives another one. */
        double random(int index) {
            return PlanetRandom.unit(PlanetRandom.mix(hash + index * 0x9E3779B97F4A7C15L));
        }

        /** Distance to the border with the neighbouring cell, in blocks (approximate). */
        double edge() {
            return (second - distance) * 0.5;
        }
    }

    double size() {
        return size;
    }

    Hit at(double x, double z) {
        double px = x / size;
        double pz = z / size;
        int cx = (int) Math.floor(px);
        int cz = (int) Math.floor(pz);
        double best = Double.MAX_VALUE;
        double second = Double.MAX_VALUE;
        double bestDx = 0.0;
        double bestDz = 0.0;
        long bestHash = 0L;
        for (int i = cx - 1; i <= cx + 1; i++) {
            for (int j = cz - 1; j <= cz + 1; j++) {
                long hash = PlanetRandom.hash(seed, i, j);
                double dx = px - (i + 0.5 + (PlanetRandom.unit(hash) - 0.5) * jitter);
                double dz = pz - (j + 0.5 + (PlanetRandom.unit(PlanetRandom.mix(hash ^ 0x5DEECE66DL)) - 0.5) * jitter);
                double d = dx * dx + dz * dz;
                if (d < best) {
                    second = best;
                    best = d;
                    bestDx = dx;
                    bestDz = dz;
                    bestHash = hash;
                } else if (d < second) {
                    second = d;
                }
            }
        }
        return new Hit(Math.sqrt(best) * size, Math.sqrt(second) * size, bestHash, bestDx * size, bestDz * size);
    }
}

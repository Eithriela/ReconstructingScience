package com.eithriela.reconstructingscience.planet;

import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.ToDoubleFunction;

/**
 * Seeded random numbers for planets. Each aspect of a planet takes its own stream ({@link #fork}), so adding a choice
 * to one aspect in a later version does not change the others.
 */
public final class PlanetRandom {
    private final long seed;
    private final SplittableRandom random;

    public PlanetRandom(long seed) {
        this.seed = seed;
        this.random = new SplittableRandom(mix(seed));
    }

    /** A stream that depends only on this one's seed and {@code name}, not on what was drawn before. */
    public PlanetRandom fork(String name) {
        long hash = seed;
        for (int i = 0; i < name.length(); i++) hash = mix(hash * 31 + name.charAt(i));
        return new PlanetRandom(hash);
    }

    public long seed() {
        return seed;
    }

    public long nextLong() {
        return random.nextLong();
    }

    /** 0 (inclusive) to 1 (exclusive). */
    public double next() {
        return random.nextDouble();
    }

    public double range(double min, double max) {
        return min + (max - min) * random.nextDouble();
    }

    /** Both ends inclusive. */
    public int range(int min, int max) {
        return max <= min ? min : random.nextInt(min, max + 1);
    }

    public int nextInt(int bound) {
        return bound <= 1 ? 0 : random.nextInt(bound);
    }

    public boolean chance(double probability) {
        return random.nextDouble() < probability;
    }

    public double gaussian() {
        return Math.sqrt(-2.0 * Math.log(1.0 - random.nextDouble())) * Math.cos(Mth.TWO_PI * random.nextDouble());
    }

    public <T> T pick(List<T> list) {
        return list.get(random.nextInt(list.size()));
    }

    @SafeVarargs
    public final <T> T pick(T... values) {
        return values[random.nextInt(values.length)];
    }

    /** Picks by weight; {@code null} only if the collection is empty or every weight is 0. */
    public <T> T weighted(Collection<T> values, ToDoubleFunction<T> weight) {
        double total = 0.0;
        for (T value : values) total += Math.max(0.0, weight.applyAsDouble(value));
        if (total <= 0.0) return null;
        double target = random.nextDouble() * total;
        T last = null;
        for (T value : values) {
            double w = Math.max(0.0, weight.applyAsDouble(value));
            if (w <= 0.0) continue;
            last = value;
            target -= w;
            if (target < 0.0) return value;
        }
        return last;
    }

    /** Up to {@code count} different values, picked by weight. */
    public <T> List<T> sample(Collection<T> values, int count, ToDoubleFunction<T> weight) {
        List<T> left = new ArrayList<>(values);
        List<T> result = new ArrayList<>();
        while (result.size() < count) {
            T value = weighted(left, weight);
            if (value == null) break;
            left.remove(value);
            result.add(value);
        }
        return result;
    }

    public static long mix(long value) {
        value = (value ^ value >>> 30) * 0xBF58476D1CE4E5B9L;
        value = (value ^ value >>> 27) * 0x94D049BB133111EBL;
        return value ^ value >>> 31;
    }

    public static long hash(long seed, int x, int z) {
        return mix(seed + x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL);
    }

    public static long hash(long seed, int x, int y, int z) {
        return mix(hash(seed, x, z) + y * 0x165667B19E3779F9L);
    }

    /** The top bits of a hash as a number from 0 to 1. */
    public static double unit(long hash) {
        return (hash >>> 11) * 0x1.0p-53;
    }
}

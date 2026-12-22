package com.eithriela.reconstructingscience.client.sky;

import com.eithriela.reconstructingscience.space.BodyAppearance;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntConsumer;

/**
 * A nebula sampled into a 3D grid of voxels, ready for the shader pack: how dense the gas is in each one
 * ({@link NebulaField}), and how much of the star's light reaches it. The light only depends on the gas between the
 * star and the voxel, so it is worked out here once, and the shader gets shadows and light shafts for one texture read.
 *
 * <p>Iris only binds 2D textures from a mod, so the volume is laid out as slices across its y axis, side by side in
 * rows of {@link #columns}. Each slice has a border of one texel, so that filtering doesn't reach the next one. A texel
 * holds two neighbouring slices, so one filtered read gives everything needed to blend between them: red and green are
 * the density in this slice and the next, blue and alpha the starlight. All are stored as square roots, which keeps
 * thin gas and deep shadows precise.
 *
 * <p>Below the slices, from row {@link #detailY}, is a small repeating volume of fine noise ({@value #DETAIL_SIZE}
 * voxels a side, 8 slices per row, borders and paired slices as above): red and green are thin wisps, blue and alpha
 * soft billows. The shader adds it to the gas for detail finer than a voxel.
 *
 * <p>Must match {@code shaders/lib/rs/nebula.glsl}.
 */
final class NebulaVolume {
    /** About how many voxels a volume has. Their size follows from it. */
    private static final int VOXELS = 144 * 144 * 144;
    static final int DETAIL_SIZE = 64;
    private static final int DETAIL_COLUMNS = 8;
    private static final int DETAIL_TILE = DETAIL_SIZE + 2;

    /** The detail noise as stored (see the class comment), the same for every nebula. */
    private static int[] detail;

    /** Voxels along the x and z axes. */
    final int across;
    /** Voxels along the y axis: the number of slices. */
    final int along;
    /** Half the size of the volume, in units of the nebula's radius: along x and z, and along y. */
    final float extentAcross;
    final float extentAlong;
    /** Slices per row of the texture. */
    final int columns;
    final int detailY;
    final int width;
    final int height;
    /** The texture, row by row, as ABGR (red in the lowest byte). */
    final int[] pixels;

    /** Density of the gas and starlight in each voxel, 0 to 255 for their square roots. */
    private final byte[] density;
    private final byte[] light;

    private NebulaVolume(int across, int along, float extentAcross, float extentAlong, float[] density, float[] light) {
        this.across = across;
        this.along = along;
        this.extentAcross = extentAcross;
        this.extentAlong = extentAlong;
        int tile = across + 2;
        // About square, and wide enough for the detail noise.
        columns = Math.max((int) Math.ceil(Math.sqrt(along)), Mth.positiveCeilDiv(DETAIL_COLUMNS * DETAIL_TILE, tile));
        width = columns * tile;
        detailY = Mth.positiveCeilDiv(along, columns) * tile;
        height = detailY + Mth.positiveCeilDiv(DETAIL_SIZE, DETAIL_COLUMNS) * DETAIL_TILE;
        pixels = new int[width * height];

        this.density = quantize(density);
        this.light = quantize(light);
        parallel(along, j -> {
            int next = Math.min(j + 1, along - 1);
            int left = j % columns * tile;
            int top = j / columns * tile;
            for (int row = 0; row < tile; row++) {
                int k = Mth.clamp(row - 1, 0, across - 1);
                for (int column = 0; column < tile; column++) {
                    int i = Mth.clamp(column - 1, 0, across - 1);
                    int here = index(i, j, k);
                    int above = index(i, next, k);
                    pixels[(top + row) * width + left + column] = pack(this.density[here], this.density[above],
                            this.light[here], this.light[above]);
                }
            }
        });
        int[] noise = detail();
        int noiseWidth = DETAIL_COLUMNS * DETAIL_TILE;
        for (int row = 0; row < height - detailY; row++) {
            System.arraycopy(noise, row * noiseWidth, pixels, (detailY + row) * width, noiseWidth);
        }
    }

    /**
     * Generates the volume of a nebula, on several threads; takes a fraction of a second.
     *
     * @param starRadius the star's radius, in blocks: light starts from its surface
     */
    static NebulaVolume generate(BodyAppearance.Nebula nebula, long seed, double starRadius,
                                 List<NebulaField.Planet> planets) {
        NebulaField field = new NebulaField(nebula, seed, planets);
        float extentAcross = NebulaField.extentAcross(nebula.style());
        float extentAlong = NebulaField.extentAlong(nebula.style());
        double voxel = Math.cbrt(8.0 * extentAcross * extentAcross * extentAlong / VOXELS);
        int across = Math.max(8, (int) Math.round(2 * extentAcross / voxel));
        int along = Math.max(8, (int) Math.round(2 * extentAlong / voxel));

        float[] density = new float[across * along * across];
        parallel(along, j -> {
            float y = centre(j, along) * extentAlong;
            for (int k = 0; k < across; k++) {
                float z = centre(k, across) * extentAcross;
                for (int i = 0; i < across; i++) {
                    density[(j * across + k) * across + i] = field.density(centre(i, across) * extentAcross, y, z);
                }
            }
        });

        // Starlight: what is left of it after the gas on the straight line from the star's surface to each voxel.
        float extinction = (float) (NebulaField.opticalDepth(nebula.style()) * nebula.density()
                * nebula.resolvedShadowStrength());
        float start = (float) Math.min(0.9, starRadius / nebula.radius());
        float[] light = new float[density.length];
        parallel(along, j -> {
            float y = centre(j, along) * extentAlong;
            for (int k = 0; k < across; k++) {
                float z = centre(k, across) * extentAcross;
                for (int i = 0; i < across; i++) {
                    float x = centre(i, across) * extentAcross;
                    float distance = Mth.sqrt(x * x + y * y + z * z);
                    float gas = 0;
                    if (distance > start && extinction > 0) {
                        int steps = (int) Math.ceil((distance - start) / (1.2 * voxel));
                        float step = (distance - start) / steps;
                        // In voxels: from the middle of the volume towards this voxel.
                        float scale = 0.5F * across / (extentAcross * distance);
                        float scaleY = 0.5F * along / (extentAlong * distance);
                        for (int s = 0; s < steps; s++) {
                            float at = start + (s + 0.5F) * step;
                            gas += sample(density, across, along, x * at * scale + 0.5F * across - 0.5F,
                                    y * at * scaleY + 0.5F * along - 0.5F, z * at * scale + 0.5F * across - 0.5F);
                        }
                        gas *= step;
                    }
                    light[(j * across + k) * across + i] = (float) Math.exp(-gas * extinction);
                }
            }
        });
        return new NebulaVolume(across, along, extentAcross, extentAlong, density, light);
    }

    /**
     * How much of the star's light reaches a point, 0 to 1. The point is in the nebula's own axes, in units of its
     * radius; outside the volume, as much as reaches its edge on the way there.
     */
    float lightAt(double x, double y, double z) {
        double outside = Math.max(Math.max(Math.abs(x), Math.abs(z)) / extentAcross, Math.abs(y) / extentAlong);
        return valueAt(light, x, y, z, outside > 1 ? 1 / outside : 1);
    }

    /** How dense the gas is at a point, 0 to 1. The point is in the nebula's own axes, in units of its radius. */
    float densityAt(double x, double y, double z) {
        double outside = Math.max(Math.max(Math.abs(x), Math.abs(z)) / extentAcross, Math.abs(y) / extentAlong);
        return outside > 1 ? 0 : valueAt(density, x, y, z, 1);
    }

    private float valueAt(byte[] values, double x, double y, double z, double scale) {
        int i = voxel(x * scale / extentAcross, across);
        int j = voxel(y * scale / extentAlong, along);
        int k = voxel(z * scale / extentAcross, across);
        float fx = (float) ((x * scale / extentAcross * 0.5 + 0.5) * across - 0.5 - i);
        float fy = (float) ((y * scale / extentAlong * 0.5 + 0.5) * along - 0.5 - j);
        float fz = (float) ((z * scale / extentAcross * 0.5 + 0.5) * across - 0.5 - k);
        float root = 0;
        for (int corner = 0; corner < 8; corner++) {
            int dx = corner & 1;
            int dy = corner >> 1 & 1;
            int dz = corner >> 2;
            float weight = (dx == 0 ? 1 - fx : fx) * (dy == 0 ? 1 - fy : fy) * (dz == 0 ? 1 - fz : fz);
            root += weight * (values[index(i + dx, j + dy, k + dz)] & 0xFF) / 255F;
        }
        root = Mth.clamp(root, 0F, 1F);
        return root * root;
    }

    /** The lower of the two voxels around {@code position}, -1 to 1 across the volume. */
    private static int voxel(double position, int size) {
        return Mth.clamp(Mth.floor((position * 0.5 + 0.5) * size - 0.5), 0, size - 2);
    }

    private int index(int i, int j, int k) {
        return (j * across + k) * across + i;
    }

    /** The middle of voxel {@code i}, -1 to 1 across the volume. */
    private static float centre(int i, int size) {
        return (i + 0.5F) / size * 2F - 1F;
    }

    /** Density blended between the 8 voxels around a point, given in voxels. */
    private static float sample(float[] density, int across, int along, float x, float y, float z) {
        x = Mth.clamp(x, 0F, across - 1.001F);
        y = Mth.clamp(y, 0F, along - 1.001F);
        z = Mth.clamp(z, 0F, across - 1.001F);
        int i = (int) x;
        int j = (int) y;
        int k = (int) z;
        float fx = x - i;
        float fz = z - k;
        int low = (j * across + k) * across + i;
        int high = low + across * across;
        float a = Mth.lerp(fz, Mth.lerp(fx, density[low], density[low + 1]),
                Mth.lerp(fx, density[low + across], density[low + across + 1]));
        float b = Mth.lerp(fz, Mth.lerp(fx, density[high], density[high + 1]),
                Mth.lerp(fx, density[high + across], density[high + across + 1]));
        return Mth.lerp(y - j, a, b);
    }

    /** Square roots as bytes, dithered so that slow changes don't turn into visible steps. */
    private static byte[] quantize(float[] values) {
        byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            float value = Mth.sqrt(values[i]) * 255F;
            if (value > 0F && value < 255F) {
                int hash = i * 0x9E3779B1;
                hash = (hash ^ hash >>> 15) * 0x85EBCA6B;
                value += (hash >>> 16) / 65536F;
            }
            result[i] = (byte) Mth.clamp((int) value, 0, 255);
        }
        return result;
    }

    private static int pack(byte red, byte green, byte blue, byte alpha) {
        return (alpha & 0xFF) << 24 | (blue & 0xFF) << 16 | (green & 0xFF) << 8 | red & 0xFF;
    }

    /** The detail noise, generated the first time. */
    private static synchronized int[] detail() {
        if (detail != null) {
            return detail;
        }
        int size = DETAIL_SIZE;
        NebulaNoise noise = new NebulaNoise(20261222L);
        float[] wisps = new float[size * size * size];
        float[] billows = new float[size * size * size];
        parallel(size, j -> {
            for (int k = 0; k < size; k++) {
                for (int i = 0; i < size; i++) {
                    float x = (i + 0.5F) / size;
                    float y = (j + 0.5F) / size;
                    float z = (k + 0.5F) / size;
                    float wx = x + 0.05F * noise.noise(x * 4, y * 4, z * 4 + 40.5F, 4);
                    float wy = y + 0.05F * noise.noise(x * 4 + 11.5F, y * 4, z * 4, 4);
                    float wz = z + 0.05F * noise.noise(x * 4, y * 4 + 23.5F, z * 4, 4);
                    float wisp = 0;
                    float billow = 0;
                    float weight = 1;
                    for (int period = 4; period <= 16; period *= 2) {
                        float crest = 1 - Math.min(1, Math.abs(noise.noise(wx * period, wy * period, wz * period, period)) * 2);
                        wisp += weight * crest * crest;
                        billow += weight * noise.noise(x * period + 0.37F * period, y * period, z * period, period);
                        weight *= 0.6F;
                    }
                    wisps[(j * size + k) * size + i] = wisp;
                    billows[(j * size + k) * size + i] = billow;
                }
            }
        });
        stretch(wisps);
        stretch(billows);

        int rows = Mth.positiveCeilDiv(size, DETAIL_COLUMNS);
        int[] result = new int[DETAIL_COLUMNS * DETAIL_TILE * rows * DETAIL_TILE];
        for (int j = 0; j < size; j++) {
            int next = (j + 1) % size;
            int left = j % DETAIL_COLUMNS * DETAIL_TILE;
            int top = j / DETAIL_COLUMNS * DETAIL_TILE;
            for (int row = 0; row < DETAIL_TILE; row++) {
                int k = Math.floorMod(row - 1, size);
                for (int column = 0; column < DETAIL_TILE; column++) {
                    int i = Math.floorMod(column - 1, size);
                    int here = (j * size + k) * size + i;
                    int above = (next * size + k) * size + i;
                    result[(top + row) * DETAIL_COLUMNS * DETAIL_TILE + left + column] = pack(
                            toByte(wisps[here]), toByte(wisps[above]), toByte(billows[here]), toByte(billows[above]));
                }
            }
        }
        detail = result;
        return result;
    }

    /** Scales values so that all but the most extreme fill 0 to 1. */
    private static void stretch(float[] values) {
        float[] sorted = values.clone();
        java.util.Arrays.sort(sorted);
        float low = sorted[sorted.length / 100];
        float high = sorted[sorted.length - 1 - sorted.length / 100];
        for (int i = 0; i < values.length; i++) {
            values[i] = Mth.clamp((values[i] - low) / (high - low), 0F, 1F);
        }
    }

    private static byte toByte(float value) {
        return (byte) Math.round(value * 255F);
    }

    /**
     * Runs {@code task} for 0 to {@code count - 1} on a few threads of the lowest priority, so that the game keeps
     * running smoothly, and waits for them.
     */
    private static void parallel(int count, IntConsumer task) {
        int threads = Mth.clamp(Runtime.getRuntime().availableProcessors() / 2, 1, 8);
        AtomicInteger next = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread[] workers = new Thread[threads];
        for (int t = 0; t < threads; t++) {
            workers[t] = new Thread(() -> {
                try {
                    for (int i = next.getAndIncrement(); i < count; i = next.getAndIncrement()) {
                        task.accept(i);
                    }
                } catch (Throwable e) {
                    failure.compareAndSet(null, e);
                    next.set(count);
                }
            }, "Nebula generator " + (t + 1));
            workers[t].setDaemon(true);
            workers[t].setPriority(Thread.MIN_PRIORITY);
            workers[t].start();
        }
        for (Thread worker : workers) {
            try {
                worker.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while generating a nebula", e);
            }
        }
        if (failure.get() != null) {
            throw new IllegalStateException("Couldn't generate a nebula", failure.get());
        }
    }
}

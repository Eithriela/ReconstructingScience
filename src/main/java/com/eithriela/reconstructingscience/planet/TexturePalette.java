package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.ReconstructingScience;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The main colours of a planet's texture, the one seen from space, most common first. The generator matches the
 * planet's rocks and dust to them, and the client its plants, so the surface looks like the planet did from orbit.
 *
 * <p>Servers have no textures from resource packs, so this only finds textures inside mod jars. For any other texture
 * it is empty and the planet falls back to its {@code appearance.color}.
 */
public final class TexturePalette {
    private static final int COLOURS = 7;
    private static final int SAMPLES_X = 96;
    private static final int SAMPLES_Y = 48;

    private static final Map<ResourceLocation, List<Swatch>> cache = new ConcurrentHashMap<>();

    private TexturePalette() {
    }

    /** One main colour, the share of the surface it covers, and how far from the equator it is (0) to the poles (1). */
    public record Swatch(Rgb color, double share, double latitude) {
    }

    /** Slow the first time for each texture (it decodes the image): call it off the main thread. */
    public static List<Swatch> of(ResourceLocation texture) {
        return cache.computeIfAbsent(texture, TexturePalette::load);
    }

    public static List<Swatch> of(Optional<ResourceLocation> texture, Rgb fallback) {
        List<Swatch> swatches = texture.map(TexturePalette::of).orElse(List.of());
        return swatches.isEmpty() ? List.of(new Swatch(fallback, 1.0, 0.5)) : swatches;
    }

    private static List<Swatch> load(ResourceLocation texture) {
        String path = "/assets/" + texture.getNamespace() + "/" + texture.getPath();
        try (InputStream stream = open(texture, path)) {
            BufferedImage image = stream == null ? null : ImageIO.read(stream);
            return image == null ? List.of() : cluster(image);
        } catch (Exception e) {
            ReconstructingScience.LOGGER.warn("Could not read the colours of planet texture {}", texture, e);
            return List.of();
        }
    }

    @Nullable
    private static InputStream open(ResourceLocation texture, String path) throws java.io.IOException {
        InputStream own = ReconstructingScience.class.getResourceAsStream(path);
        if (own != null) return own;
        var file = net.neoforged.fml.ModList.get().getModFileById(texture.getNamespace());
        if (file == null) return null;
        var found = file.getFile().findResource("assets", texture.getNamespace(), texture.getPath());
        return java.nio.file.Files.exists(found) ? java.nio.file.Files.newInputStream(found) : null;
    }

    /** K-means over a grid of samples. The start colours are spread over the image, so the result is always the same. */
    private static List<Swatch> cluster(BufferedImage image) {
        int count = SAMPLES_X * SAMPLES_Y;
        double[][] samples = new double[count][];
        for (int y = 0; y < SAMPLES_Y; y++) {
            // Rows near the poles cover less of the sphere than rows at the equator.
            double angle = Math.PI * ((y + 0.5) / SAMPLES_Y - 0.5);
            for (int x = 0; x < SAMPLES_X; x++) {
                int argb = image.getRGB(x * image.getWidth() / SAMPLES_X, y * image.getHeight() / SAMPLES_Y);
                Rgb rgb = Rgb.of(argb);
                samples[y * SAMPLES_X + x] = new double[]{rgb.r(), rgb.g(), rgb.b(), Math.cos(angle),
                        Math.abs(angle) / (Math.PI / 2.0)};
            }
        }
        double[][] centres = new double[COLOURS][];
        centres[0] = samples[count / 2].clone();
        for (int i = 1; i < COLOURS; i++) {
            // The sample farthest from every colour picked so far, so small but striking areas get their own.
            double best = -1.0;
            for (double[] sample : samples) {
                double nearest = Double.MAX_VALUE;
                for (int j = 0; j < i; j++) nearest = Math.min(nearest, squared(sample, centres[j]));
                if (nearest * sample[3] > best) {
                    best = nearest * sample[3];
                    centres[i] = sample.clone();
                }
            }
        }
        double[][] sums = new double[COLOURS][5];
        for (int pass = 0; pass < 12; pass++) {
            sums = new double[COLOURS][5];
            for (double[] sample : samples) {
                int nearest = 0;
                for (int i = 1; i < COLOURS; i++) {
                    if (squared(sample, centres[i]) < squared(sample, centres[nearest])) nearest = i;
                }
                double weight = sample[3];
                for (int c = 0; c < 3; c++) sums[nearest][c] += sample[c] * weight;
                sums[nearest][3] += weight;
                sums[nearest][4] += sample[4] * weight;
            }
            for (int i = 0; i < COLOURS; i++) {
                if (sums[i][3] <= 0.0) continue;
                for (int c = 0; c < 3; c++) centres[i][c] = sums[i][c] / sums[i][3];
            }
        }
        double total = 0.0;
        for (double[] sum : sums) total += sum[3];
        List<Swatch> result = new ArrayList<>();
        for (double[] sum : sums) {
            double weight = sum[3];
            if (weight / total < 0.01) continue;
            result.add(new Swatch(new Rgb(sum[0] / weight, sum[1] / weight, sum[2] / weight), weight / total,
                    sum[4] / weight));
        }
        result.sort(Comparator.comparingDouble(Swatch::share).reversed());
        return List.copyOf(result);
    }

    private static double squared(double[] a, double[] b) {
        double r = a[0] - b[0];
        double g = a[1] - b[1];
        double bl = a[2] - b[2];
        return r * r + g * g + bl * bl;
    }
}

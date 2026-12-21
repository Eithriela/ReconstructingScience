package com.eithriela.reconstructingscience.client.sky;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.space.BodyAppearance;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The look of the ring systems being drawn ({@link RingPattern}), in one small texture that the shader pack binds with
 * {@code customTexture.rsRingProfiles}. Each of its {@value #SLOTS} rows holds one ring system, inner edge on the
 * left, as a chain of ever more blurred levels side by side: level k is {@code 1024 / 2^k} texels wide and starts at
 * {@code x = 2048 - 2048 / 2^k}, down to 8 texels at level 7. The shader picks the level that matches how big a pixel
 * is on the rings, so fine bands don't shimmer far away, and the same levels blur the rings' shadow. Red, green and
 * blue: the colour, on the body file's scale. Alpha: the square root of the face-on opacity, which keeps faint dusty
 * rings precise. A pattern is generated the first time its ring system is drawn; when every row is taken, the one used
 * longest ago is reused. Must match {@code shaders/lib/rs/rings.glsl}.
 */
public final class RingProfiles {
    public static final ResourceLocation TEXTURE = ReconstructingScience.id("dynamic/ring_profiles");

    private static final int SLOTS = 8;
    private static final int WIDTH = 2 * RingPattern.SAMPLES;
    private static final int LEVELS = 8;

    private static DynamicTexture texture;
    private static boolean dirty;

    /** The ring system in each row, in order of last use (oldest first). */
    private static final Map<Key, Integer> SLOT_OF = new LinkedHashMap<>(16, 0.75F, true);

    private record Key(BodyAppearance.Rings rings, long seed) {
    }

    private RingProfiles() {
    }

    /** Creates the texture, empty, so Iris has something to bind before any ring system is drawn. */
    static void register() {
        if (texture == null) {
            texture = new DynamicTexture(WIDTH, SLOTS, true);
            Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
            dirty = true;
        }
    }

    /** The row holding the pattern of {@code rings}, generating it first if needed. */
    static int slotFor(BodyAppearance.Rings rings, long seed) {
        Key key = new Key(rings, seed);
        Integer slot = SLOT_OF.get(key);
        if (slot != null) {
            return slot;
        }
        NativeImage pixels = texture == null ? null : texture.getPixels();
        if (pixels == null) {
            return -1;
        }
        int free = freeSlot();
        writeRow(pixels, free, RingPattern.generate(rings, seed));
        SLOT_OF.put(key, free);
        dirty = true;
        return free;
    }

    /** Uploads the texture if a row changed since the last call, with linear filtering and clamped edges. */
    static void uploadIfChanged() {
        NativeImage pixels = texture == null ? null : texture.getPixels();
        if (dirty && pixels != null) {
            texture.bind();
            pixels.upload(0, 0, 0, 0, 0, WIDTH, SLOTS, true, true, false, false);
            dirty = false;
        }
    }

    /** Writes level 0, then each level from the one before it by averaging pairs of texels. */
    private static void writeRow(NativeImage pixels, int row, RingPattern.Profile profile) {
        float[] opacity = profile.opacity().clone();
        // Colours are averaged as light, squared like the shader does, and weighted by opacity, so the colour of an
        // empty gap doesn't bleed into the bands next to it.
        float[] light = new float[opacity.length * 3];
        for (int i = 0; i < light.length; i++) {
            light[i] = profile.color()[i] * profile.color()[i];
        }
        int width = RingPattern.SAMPLES;
        int offset = 0;
        for (int level = 0; level < LEVELS; level++) {
            for (int i = 0; i < width; i++) {
                pixels.setPixelRGBA(offset + i, row, encode(opacity[i], light[i * 3], light[i * 3 + 1], light[i * 3 + 2]));
            }
            int half = width / 2;
            float[] nextOpacity = new float[half];
            float[] nextLight = new float[half * 3];
            for (int i = 0; i < half; i++) {
                float a0 = opacity[2 * i];
                float a1 = opacity[2 * i + 1];
                float weight = a0 + a1;
                nextOpacity[i] = 0.5F * weight;
                for (int c = 0; c < 3; c++) {
                    float l0 = light[2 * i * 3 + c];
                    float l1 = light[(2 * i + 1) * 3 + c];
                    nextLight[i * 3 + c] = weight > 1.0e-6F ? (l0 * a0 + l1 * a1) / weight : 0.5F * (l0 + l1);
                }
            }
            offset += width;
            width = half;
            opacity = nextOpacity;
            light = nextLight;
        }
    }

    /** NativeImage holds pixels as ABGR. */
    private static int encode(float opacity, float red, float green, float blue) {
        int a = channel((float) Math.sqrt(opacity));
        int r = channel((float) Math.sqrt(red));
        int g = channel((float) Math.sqrt(green));
        int b = channel((float) Math.sqrt(blue));
        return a << 24 | b << 16 | g << 8 | r;
    }

    private static int channel(float value) {
        return Mth.clamp(Math.round(value * 255.0F), 0, 255);
    }

    private static int freeSlot() {
        if (SLOT_OF.size() < SLOTS) {
            boolean[] used = new boolean[SLOTS];
            SLOT_OF.values().forEach(slot -> used[slot] = true);
            for (int slot = 0; slot < SLOTS; slot++) {
                if (!used[slot]) {
                    return slot;
                }
            }
        }
        // Access order: the first entry is the one used longest ago.
        Map.Entry<Key, Integer> oldest = SLOT_OF.entrySet().iterator().next();
        SLOT_OF.remove(oldest.getKey());
        return oldest.getValue();
    }
}

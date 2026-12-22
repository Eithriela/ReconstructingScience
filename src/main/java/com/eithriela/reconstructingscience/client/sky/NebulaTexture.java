package com.eithriela.reconstructingscience.client.sky;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.space.BodyAppearance;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL12;
import org.lwjgl.system.MemoryUtil;

import java.nio.IntBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * The {@link NebulaVolume} of the current star system's nebula, in the texture that the shader pack binds with
 * {@code customTexture.rsNebulaVolume}. Volumes are generated in the background, uploaded a part per frame, and then
 * faded in.
 *
 * <p>Nothing is generated unless a shader uses the texture: without the shader pack, or with its nebulae turned off, a
 * nebula costs nothing. Iris asks a texture for its id each time it binds it for a shader that reads it, so
 * {@link Texture#getId()} notices.
 */
public final class NebulaTexture {
    public static final ResourceLocation TEXTURE = ReconstructingScience.id("dynamic/nebula_volume");

    /** How many volumes are kept, so that going back to a star system doesn't generate its nebula again. */
    private static final int CACHED = 2;
    /** Texels uploaded per frame: about 2 MB. A volume takes some 8 frames. */
    private static final int UPLOAD_TEXELS = 1 << 19;
    /** How long a nebula takes to fade in when it wasn't ready in time, in nanoseconds. */
    private static final double FADE_NANOS = 1.5e9;
    /** The memory is freed when no shader has used the texture for this many frames of a star system with a nebula. */
    private static final int UNUSED_FRAMES = 600;

    private static Texture texture;
    /** Frames since a shader last used the texture. */
    private static int unusedFrames = UNUSED_FRAMES;

    /** Generated volumes, in order of last use (oldest first). */
    private static final Map<StarNebula.Source, NebulaVolume> VOLUMES = new LinkedHashMap<>(8, 0.75F, true);
    @Nullable
    private static StarNebula.Source generating;
    @Nullable
    private static CompletableFuture<NebulaVolume> generation;
    /** A nebula that couldn't be generated. It isn't tried again. */
    @Nullable
    private static StarNebula.Source failed;

    /** The nebula in the texture, or on its way into it. */
    @Nullable
    private static StarNebula.Source uploaded;
    /** Rows of it uploaded so far. */
    private static int uploadedRows;
    private static float fade;
    private static long lastFrame;

    /** Notices when a shader binds it. */
    private static final class Texture extends AbstractTexture {
        @Override
        public int getId() {
            unusedFrames = 0;
            return super.getId();
        }

        private int ownId() {
            return super.getId();
        }

        @Override
        public void load(ResourceManager resourceManager) {
        }
    }

    private NebulaTexture() {
    }

    /** Creates the texture with a single texel, so Iris has something to bind before there is a nebula. */
    static void register() {
        if (texture == null) {
            texture = new Texture();
            allocate(1, 1);
            Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
        }
    }

    /**
     * Brings the texture closer to showing {@code source}, the nebula of the star system the player is in. Called once
     * per frame.
     *
     * @param hidden whether the sky can't be seen, as in hyperspace: then the nebula needs no fading in
     * @return how much of the nebula to draw, 0 (not ready) to 1
     */
    static float update(@Nullable StarNebula.Source source, boolean hidden) {
        long now = System.nanoTime();
        double elapsed = now - lastFrame;
        lastFrame = now;
        finishGenerating();
        if (source == null) {
            return 0;
        }
        if (++unusedFrames > UNUSED_FRAMES) {
            free();
            return 0;
        }

        NebulaVolume volume = VOLUMES.get(source);
        if (volume == null) {
            generate(source);
            return 0;
        }
        if (!source.equals(uploaded)) {
            uploaded = source;
            uploadedRows = 0;
            fade = 0;
            allocate(volume.width, volume.height);
        }
        if (uploadedRows < volume.height) {
            uploadedRows += upload(volume, uploadedRows);
            return 0;
        }
        fade = hidden ? 1 : (float) Math.min(1, fade + elapsed / FADE_NANOS);
        return fade * fade * (3 - 2 * fade);
    }

    /** Generates a nebula ahead of time, if shaders draw nebulae: the one where a warping ship is heading. */
    static void prepare(StarNebula.Source source) {
        if (unusedFrames < UNUSED_FRAMES && !VOLUMES.containsKey(source)) {
            generate(source);
        }
    }

    /** The volume in the texture, once {@link #update} has returned more than 0. */
    static NebulaVolume volume(StarNebula.Source source) {
        return VOLUMES.get(source);
    }

    private static void generate(StarNebula.Source source) {
        if (generation != null || source.equals(failed)) {
            return;
        }
        generating = source;
        generation = new CompletableFuture<>();
        CompletableFuture<NebulaVolume> result = generation;
        Thread thread = new Thread(() -> {
            try {
                long start = System.nanoTime();
                NebulaVolume volume = source.generate();
                BodyAppearance.Nebula nebula = source.nebula();
                ReconstructingScience.LOGGER.info("Generated a {} nebula of {} x {} x {} voxels in {} ms",
                        nebula.style().getSerializedName(), volume.across, volume.along, volume.across,
                        (System.nanoTime() - start) / 1_000_000);
                result.complete(volume);
            } catch (Throwable e) {
                result.completeExceptionally(e);
            }
        }, "Nebula generator");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    private static void finishGenerating() {
        if (generation == null || !generation.isDone()) {
            return;
        }
        try {
            VOLUMES.put(generating, generation.join());
            if (VOLUMES.size() > CACHED) {
                // Access order: the first one is the one used longest ago.
                VOLUMES.remove(VOLUMES.keySet().iterator().next());
            }
        } catch (RuntimeException e) {
            ReconstructingScience.LOGGER.error("Couldn't generate a nebula; it won't be drawn", e);
            failed = generating;
        }
        generation = null;
        generating = null;
    }

    private static void free() {
        unusedFrames = UNUSED_FRAMES;
        VOLUMES.clear();
        if (uploaded != null) {
            uploaded = null;
            allocate(1, 1);
        }
    }

    /** Gives the texture its size, with linear filtering and clamped edges. Its content is undefined. */
    private static void allocate(int width, int height) {
        TextureUtil.prepareImage(texture.ownId(), 0, width, height);
        GlStateManager._texParameter(GL12.GL_TEXTURE_2D, GL12.GL_TEXTURE_MIN_FILTER, GL12.GL_LINEAR);
        GlStateManager._texParameter(GL12.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAG_FILTER, GL12.GL_LINEAR);
        GlStateManager._texParameter(GL12.GL_TEXTURE_2D, GL12.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL12.GL_TEXTURE_2D, GL12.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }

    /** Uploads the next rows of a volume. Returns how many. */
    private static int upload(NebulaVolume volume, int firstRow) {
        int rows = Math.min(Math.max(1, UPLOAD_TEXELS / volume.width), volume.height - firstRow);
        int texels = rows * volume.width;
        IntBuffer buffer = MemoryUtil.memAllocInt(texels);
        try {
            buffer.put(0, volume.pixels, firstRow * volume.width, texels);
            GlStateManager._bindTexture(texture.ownId());
            GlStateManager._pixelStore(GL12.GL_UNPACK_ROW_LENGTH, 0);
            GlStateManager._pixelStore(GL12.GL_UNPACK_SKIP_ROWS, 0);
            GlStateManager._pixelStore(GL12.GL_UNPACK_SKIP_PIXELS, 0);
            GlStateManager._pixelStore(GL12.GL_UNPACK_ALIGNMENT, 4);
            GlStateManager._texSubImage2D(GL12.GL_TEXTURE_2D, 0, 0, firstRow, volume.width, rows, GL12.GL_RGBA,
                    GL12.GL_UNSIGNED_BYTE, MemoryUtil.memAddress(buffer));
        } finally {
            MemoryUtil.memFree(buffer);
        }
        return rows;
    }
}

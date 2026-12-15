package com.eithriela.reconstructingscience.client.sky;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Surface textures of the planets being drawn, packed into one texture that the shader pack binds with
 * {@code customTexture.rsPlanetAtlas}. The atlas has {@value #SLOTS} slots of {@value #SLOT_WIDTH} x
 * {@value #SLOT_HEIGHT} in a 2 x 4 grid, one per planet, each holding an equirectangular map (longitude across, north
 * pole at the top). Textures of any 2:1 size are scaled to fit. Cubemaps (a 4:3 cross or a 6:1 strip, see
 * {@link CubemapProjection}) are reprojected to that format when they load, so the shader only ever sees one. When
 * every slot is taken, the slot used longest ago is reused. The atlas is created the first time a planet has a texture.
 */
public final class PlanetTextureAtlas {
    public static final ResourceLocation ATLAS_TEXTURE = ReconstructingScience.id("dynamic/planet_atlas");

    private static final int SLOTS = 8;
    private static final int COLUMNS = 2;
    private static final int SLOT_WIDTH = 1024;
    private static final int SLOT_HEIGHT = 512;

    private static DynamicTexture atlas;
    private static boolean dirty;

    /** Texture in each slot, in order of last use (oldest first). */
    private static final Map<ResourceLocation, Integer> SLOT_OF = new LinkedHashMap<>(16, 0.75F, true);
    /** Textures that failed to load, so they are not retried every frame. */
    private static final Set<ResourceLocation> FAILED = new HashSet<>();

    private PlanetTextureAtlas() {
    }

    /** The slot holding {@code texture}, loading it first if needed, or -1 if it can't be loaded. */
    public static int slotFor(ResourceLocation texture) {
        Integer slot = SLOT_OF.get(texture);
        if (slot != null) {
            return slot;
        }
        if (FAILED.contains(texture)) {
            return -1;
        }
        NativeImage source = load(texture);
        if (source == null) {
            FAILED.add(texture);
            return -1;
        }
        try (source) {
            if (atlas == null) {
                atlas = new DynamicTexture(SLOT_WIDTH * COLUMNS, SLOT_HEIGHT * (SLOTS / COLUMNS), true);
                atlas.setFilter(true, false);
                Minecraft.getInstance().getTextureManager().register(ATLAS_TEXTURE, atlas);
            }
            int free = freeSlot();
            NativeImage pixels = atlas.getPixels();
            if (pixels == null) {
                return -1;
            }
            try (NativeImage scaled = new NativeImage(SLOT_WIDTH, SLOT_HEIGHT, false)) {
                CubemapProjection.Layout cubemap = CubemapProjection.Layout.of(source);
                if (cubemap != null) {
                    CubemapProjection.toEquirectangular(source, cubemap, scaled);
                } else {
                    if (source.getWidth() != 2 * source.getHeight()) {
                        ReconstructingScience.LOGGER.warn("Planet texture {} is {} x {}: expected a 2:1 equirectangular "
                                + "map, a 4:3 cubemap cross or a 6:1 cubemap strip", texture, source.getWidth(),
                                source.getHeight());
                    }
                    source.resizeSubRectTo(0, 0, source.getWidth(), source.getHeight(), scaled);
                }
                scaled.copyRect(pixels, 0, 0, (free % COLUMNS) * SLOT_WIDTH, (free / COLUMNS) * SLOT_HEIGHT,
                        SLOT_WIDTH, SLOT_HEIGHT, false, false);
            }
            SLOT_OF.put(texture, free);
            dirty = true;
            return free;
        }
    }

    /**
     * Registers a 1 x 1 texture under the atlas id until a planet needs the real atlas, so Iris has something to bind
     * (otherwise it logs a missing-texture error).
     */
    public static void registerPlaceholder() {
        if (atlas == null) {
            Minecraft.getInstance().getTextureManager().register(ATLAS_TEXTURE, new DynamicTexture(1, 1, true));
        }
    }

    /** Uploads the atlas if a slot changed since the last call. */
    public static void uploadIfChanged() {
        if (dirty && atlas != null) {
            atlas.upload();
            dirty = false;
        }
    }

    /** Forgets every slot, so textures are read again after a resource reload. */
    public static void clear() {
        SLOT_OF.clear();
        FAILED.clear();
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
        Map.Entry<ResourceLocation, Integer> oldest = SLOT_OF.entrySet().iterator().next();
        SLOT_OF.remove(oldest.getKey());
        return oldest.getValue();
    }

    private static NativeImage load(ResourceLocation texture) {
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(texture);
        if (resource.isEmpty()) {
            ReconstructingScience.LOGGER.warn("Planet texture {} not found", texture);
            return null;
        }
        try (InputStream stream = resource.get().open()) {
            return NativeImage.read(stream);
        } catch (IOException e) {
            ReconstructingScience.LOGGER.warn("Couldn't read planet texture {}", texture, e);
            return null;
        }
    }
}

package com.eithriela.reconstructingscience.client.sky;

import com.eithriela.reconstructingscience.client.HyperspaceClient;
import com.eithriela.reconstructingscience.space.BodyAppearance;
import com.eithriela.reconstructingscience.space.CelestialBody;
import com.eithriela.reconstructingscience.space.GravityField;
import com.eithriela.reconstructingscience.space.ModSpace;
import com.mojang.blaze3d.platform.NativeImage;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Hands the celestial bodies of the current space dimension to the shader pack. The shader pack reads them from a
 * small texture, {@value #DATA_TEXTURE_ID}, that it binds with {@code customTexture.rsCelestialData}, because Iris
 * offers no way for a mod to set uniforms.
 *
 * <p>Layout (must match {@code shaders/lib/rs/celestialData.glsl}): row 0 is a header, rows 1 to {@link #MAX_BODIES}
 * hold one body each, farthest first so the shader can draw them back to front. A planet with rings also gives their
 * size, orientation and row in {@link RingProfiles}, which holds how they look. Row {@link #HYPERSPACE_ROW} holds the
 * hyperspace jump of a warping ship ({@link HyperspaceClient}, read by {@code shaders/lib/rs/hyperspace.glsl}), in
 * every dimension. The two rows from {@link #NEBULA_ROW} hold the nebula of the star system ({@link StarNebula}, read
 * by {@code shaders/lib/rs/nebula.glsl}): where it is, how it looks, and how its {@link NebulaVolume} is laid out in
 * {@link NebulaTexture}. Every texel holds one number as 32-bit fixed point with 8 fractional bits:
 * {@code round(value * 256) + 2^31}, little-endian in R, G, B, A. That keeps world positions exact to 1/256 block up to 8 million blocks out. Positions are absolute; the shader subtracts the
 * camera position itself, so the texture only has to change when the time does.
 */
public final class CelestialShaderData {
    public static final String DATA_TEXTURE_ID = "reconstructingscience:dynamic/celestial_data";
    public static final ResourceLocation DATA_TEXTURE = ResourceLocation.parse(DATA_TEXTURE_ID);

    /** Most bodies drawn at once. The nearest and largest win. */
    public static final int MAX_BODIES = 8;
    private static final int HYPERSPACE_ROW = MAX_BODIES + 1;
    private static final int WIDTH = 32;
    private static final int NEBULA_ROW = HYPERSPACE_ROW + 1;
    private static final int HEIGHT = NEBULA_ROW + 2;

    /** Lets the shader tell real data from Iris's missing-texture fallback. */
    private static final double MAGIC = 1234.5;

    // Header columns.
    private static final int H_COUNT = 0;
    private static final int H_PRIMARY_STAR = 1;
    private static final int H_TIME = 2;
    private static final int H_MAGIC = 3;

    // Body columns.
    private static final int POS_X = 0;
    private static final int RADIUS = 3;
    private static final int KIND = 4;
    private static final int COLOR_R = 5;
    private static final int BRIGHTNESS = 8;
    private static final int TEXTURE_SLOT = 9;
    private static final int LIGHT_STAR = 10;
    private static final int ATM_HEIGHT = 11;
    private static final int ATM_DENSITY = 12;
    private static final int ATM_COLOR_R = 13;
    private static final int CLOUD_ALTITUDE = 16;
    private static final int CLOUD_THICKNESS = 17;
    private static final int CLOUD_COVERAGE = 18;
    private static final int CLOUD_SCALE = 19;
    private static final int CLOUD_SPEED = 20;
    private static final int RING_INNER = 21;
    private static final int RING_OUTER = 22;
    private static final int RING_INCLINATION = 23;
    private static final int RING_TILT_DIRECTION = 24;
    private static final int RING_SLOT = 25;
    private static final int RING_DUST = 26;

    // Hyperspace columns: the values of HyperspaceClient.Frame, then the ship's boxes, 6 columns each (min x, y, z,
    // max x, y, z, in world coordinates).
    private static final int HS_COVER = 0;
    private static final int HS_STRETCH = 1;
    private static final int HS_TUNNEL = 2;
    private static final int HS_FLASH = 3;
    private static final int HS_CLOCK = 4;
    private static final int HS_BOX_COUNT = 5;
    private static final int HS_BOXES = 6;
    /** After the 4 boxes: the direction the jump heads, as azimuth (from +x towards +z) and elevation, in degrees. */
    private static final int HS_AXIS = HS_BOXES + 6 * HyperspaceClient.MAX_SHIP_BOXES;

    // Nebula columns. All 0 without a nebula.
    private static final int NB_STRENGTH = 0;
    private static final int NB_STAR = 1;
    private static final int NB_POS_X = 2;
    private static final int NB_STAR_RADIUS = 5;
    private static final int NB_STAR_LIGHT_R = 6;
    private static final int NB_RADIUS = 9;
    private static final int NB_EXTENT_ACROSS = 10;
    private static final int NB_EXTENT_ALONG = 11;
    private static final int NB_OPTICAL_DEPTH = 12;
    private static final int NB_GLOW = 13;
    /** The matrix from world axes to the nebula's own, row by row, times {@link #MATRIX_SCALE}. */
    private static final int NB_MATRIX = 14;
    private static final int NB_VOXELS_ACROSS = 23;
    private static final int NB_VOXELS_ALONG = 24;
    private static final int NB_COLUMNS = 25;
    private static final int NB_DETAIL_Y = 26;
    private static final int NB_TEXTURE_WIDTH = 27;
    private static final int NB_TEXTURE_HEIGHT = 28;
    private static final int NB_DETAIL = 29;
    private static final int NB_DETAIL_SCALE = 30;
    private static final int NB_CAMERA_LIGHT = 31;
    // In its second row.
    private static final int NB2_COLORS = 0;
    private static final int NB2_CAMERA_GAS = 3 * BodyAppearance.Nebula.MAX_COLORS;
    /** Keeps 8 decimals of a matrix entry. */
    private static final double MATRIX_SCALE = 1.0e6;

    private static final int KIND_STAR = 1;
    private static final int KIND_PLANET = 2;

    /** Cloud time wraps after this many ticks (about 14.5 hours), keeping it precise in a float. */
    private static final long TIME_WRAP_TICKS = 1L << 20;

    private static final int ENCODED_ZERO = 0x80000000;

    private static DynamicTexture texture;

    /** Position of the star that lights the camera's surroundings, for the shadow map; null outside space. */
    private static volatile Vec3 primaryStar;

    /** The nebula of the star system {@link #nebulaBodies}, or null if it has none. */
    @Nullable
    private static StarNebula nebula;
    @Nullable
    private static GravityField.Bodies nebulaBodies;

    private CelestialShaderData() {
    }

    /**
     * Direction from the camera to the star that should cast shadows, or null when Iris's own sun should be used.
     * Called by {@code IrisShadowMatricesMixin} while Iris builds its shadow matrices.
     */
    @Nullable
    public static Vector3f shadowLightDirection() {
        Vec3 star = primaryStar;
        Minecraft minecraft = Minecraft.getInstance();
        if (star == null || minecraft.level == null) {
            return null;
        }
        Vec3 direction = star.subtract(minecraft.gameRenderer.getMainCamera().getPosition());
        double length = direction.length();
        if (length < 1.0e-3) {
            return null;
        }
        return new Vector3f((float) (direction.x / length), (float) (direction.y / length), (float) (direction.z / length));
    }

    /** Rewrites and uploads the texture. Called on the render thread at the start of every frame. */
    public static void update(float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (texture == null) {
            texture = new DynamicTexture(WIDTH, HEIGHT, true);
            minecraft.getTextureManager().register(DATA_TEXTURE, texture);
            PlanetTextureAtlas.registerPlaceholder();
            RingProfiles.register();
            NebulaTexture.register();
        }
        NativeImage image = texture.getPixels();
        if (image == null) {
            return;
        }
        ClientLevel level = minecraft.level;
        List<CelestialBody> bodies = level != null && ModSpace.isSpace(level) ? GravityField.bodiesIn(level) : List.of();
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();

        List<CelestialBody> drawn = selectBodies(bodies, camera);
        CelestialBody primary = brightestStar(drawn, camera);
        primaryStar = primary == null ? null : primary.position();

        // Every field a body leaves out (no atmosphere, no clouds) reads as 0.
        image.fillRect(0, 0, WIDTH, HEIGHT, ENCODED_ZERO);
        double time = level == null ? 0.0 : ((level.getGameTime() % TIME_WRAP_TICKS) + partialTick) / 20.0;
        write(image, 0, H_COUNT, drawn.size());
        write(image, 0, H_PRIMARY_STAR, primary == null ? -1 : drawn.indexOf(primary));
        write(image, 0, H_TIME, time);
        write(image, 0, H_MAGIC, MAGIC);

        for (int i = 0; i < drawn.size(); i++) {
            writeBody(image, i + 1, drawn.get(i), drawn, level);
        }
        writeHyperspace(image, level, partialTick);
        updateNebula(image, level, bodies.isEmpty() ? null : GravityField.fieldIn(level), drawn, primary, camera,
                partialTick);
        texture.upload();
        PlanetTextureAtlas.uploadIfChanged();
        RingProfiles.uploadIfChanged();
    }

    /**
     * Up to {@link #MAX_BODIES} bodies: every star first (they light the others), then the planets that look biggest
     * from the camera, rings included. Sorted farthest first.
     */
    private static List<CelestialBody> selectBodies(List<CelestialBody> bodies, Vec3 camera) {
        List<CelestialBody> sorted = new ArrayList<>(bodies);
        sorted.sort(Comparator.<CelestialBody>comparingInt(body -> body.kind() == CelestialBody.Kind.STAR ? 0 : 1)
                .thenComparingDouble(body -> -outerRadius(body) / Math.max(1.0, body.position().distanceTo(camera))));
        List<CelestialBody> drawn = new ArrayList<>(sorted.subList(0, Math.min(MAX_BODIES, sorted.size())));
        drawn.sort(Comparator.comparingDouble(body -> -body.position().distanceToSqr(camera)));
        return drawn;
    }

    /** How far out from its centre a body is drawn: its radius, or the outer edge of its rings if that is further. */
    private static double outerRadius(CelestialBody body) {
        return Math.max(body.radius(), body.resolvedAppearance().rings()
                .map(BodyAppearance.Rings::outerRadius).orElse(0.0));
    }

    /** The star that shines brightest at {@code point}, by brightness over distance squared. */
    @Nullable
    private static CelestialBody brightestStar(List<CelestialBody> bodies, Vec3 point) {
        CelestialBody best = null;
        double bestFlux = 0.0;
        for (CelestialBody body : bodies) {
            if (body.kind() != CelestialBody.Kind.STAR) {
                continue;
            }
            double flux = body.resolvedAppearance().brightness() / Math.max(1.0, body.position().distanceToSqr(point));
            if (best == null || flux > bestFlux) {
                best = body;
                bestFlux = flux;
            }
        }
        return best;
    }

    private static void writeBody(NativeImage image, int row, CelestialBody body, List<CelestialBody> drawn,
                                  ClientLevel level) {
        BodyAppearance appearance = body.resolvedAppearance();
        boolean star = body.kind() == CelestialBody.Kind.STAR;
        write(image, row, POS_X, body.position().x);
        write(image, row, POS_X + 1, body.position().y);
        write(image, row, POS_X + 2, body.position().z);
        write(image, row, RADIUS, body.radius());
        write(image, row, KIND, star ? KIND_STAR : KIND_PLANET);
        write(image, row, COLOR_R, appearance.color().x);
        write(image, row, COLOR_R + 1, appearance.color().y);
        write(image, row, COLOR_R + 2, appearance.color().z);
        write(image, row, BRIGHTNESS, appearance.brightness());

        int slot = star ? -1 : appearance.texture().map(PlanetTextureAtlas::slotFor).orElse(-1);
        write(image, row, TEXTURE_SLOT, slot);
        CelestialBody light = star ? null : brightestStar(drawn, body.position());
        write(image, row, LIGHT_STAR, light == null ? -1 : drawn.indexOf(light));

        appearance.atmosphere().ifPresent(atmosphere -> {
            write(image, row, ATM_HEIGHT, atmosphere.height());
            write(image, row, ATM_DENSITY, atmosphere.density());
            write(image, row, ATM_COLOR_R, atmosphere.color().x);
            write(image, row, ATM_COLOR_R + 1, atmosphere.color().y);
            write(image, row, ATM_COLOR_R + 2, atmosphere.color().z);
        });
        appearance.clouds().ifPresent(clouds -> {
            write(image, row, CLOUD_ALTITUDE, clouds.altitude());
            write(image, row, CLOUD_THICKNESS, clouds.thickness());
            write(image, row, CLOUD_COVERAGE, clouds.coverage());
            write(image, row, CLOUD_SCALE, clouds.scale());
            write(image, row, CLOUD_SPEED, clouds.speed());
        });
        if (!star) {
            appearance.rings().ifPresent(rings -> {
                long seed = rings.seed().map(Integer::longValue).orElseGet(() -> defaultRingSeed(body, level));
                int ringSlot = RingProfiles.slotFor(rings, seed);
                if (ringSlot < 0) {
                    return;
                }
                write(image, row, RING_INNER, rings.innerRadius());
                write(image, row, RING_OUTER, rings.outerRadius());
                write(image, row, RING_INCLINATION, rings.inclination());
                write(image, row, RING_TILT_DIRECTION, rings.tiltDirection());
                write(image, row, RING_SLOT, ringSlot);
                write(image, row, RING_DUST, rings.resolvedDust());
            });
        }
    }

    /** The seed of a ring pattern the body file gives none for: from the body's id, so it stays when settings change. */
    private static long defaultRingSeed(CelestialBody body, ClientLevel level) {
        ResourceLocation id = level.registryAccess().registry(ModSpace.CELESTIAL_BODY)
                .map(registry -> registry.getKey(body)).orElse(null);
        return id == null ? body.position().hashCode() : id.toString().hashCode();
    }

    /** The hyperspace row: what to draw this frame, and where the player's ship is, which stays in front of it. */
    private static void writeHyperspace(NativeImage image, @Nullable ClientLevel level, float partialTick) {
        HyperspaceClient.Frame frame = HyperspaceClient.frame(partialTick);
        write(image, HYPERSPACE_ROW, HS_COVER, frame.cover());
        write(image, HYPERSPACE_ROW, HS_STRETCH, frame.stretch());
        write(image, HYPERSPACE_ROW, HS_TUNNEL, frame.tunnel());
        write(image, HYPERSPACE_ROW, HS_FLASH, frame.flash());
        write(image, HYPERSPACE_ROW, HS_CLOCK, frame.clock());
        Vector3fc axis = HyperspaceClient.axis();
        write(image, HYPERSPACE_ROW, HS_AXIS, Math.toDegrees(Math.atan2(axis.z(), axis.x())));
        write(image, HYPERSPACE_ROW, HS_AXIS + 1, Math.toDegrees(Math.asin(Mth.clamp(axis.y(), -1f, 1f))));
        List<BoundingBox3d> boxes = frame.cover() > 0 && level != null
                ? HyperspaceClient.shipBoxes(level, partialTick) : List.of();
        write(image, HYPERSPACE_ROW, HS_BOX_COUNT, boxes.size());
        for (int i = 0; i < boxes.size(); i++) {
            BoundingBox3d box = boxes.get(i);
            int column = HS_BOXES + i * 6;
            write(image, HYPERSPACE_ROW, column, box.minX);
            write(image, HYPERSPACE_ROW, column + 1, box.minY);
            write(image, HYPERSPACE_ROW, column + 2, box.minZ);
            write(image, HYPERSPACE_ROW, column + 3, box.maxX);
            write(image, HYPERSPACE_ROW, column + 4, box.maxY);
            write(image, HYPERSPACE_ROW, column + 5, box.maxZ);
        }
    }

    /** Gets the nebula of the star system the player is in ready, and writes it into its rows once it is. */
    private static void updateNebula(NativeImage image, @Nullable ClientLevel level, @Nullable GravityField.Bodies bodies,
                                     List<CelestialBody> drawn, @Nullable CelestialBody primary, Vec3 camera,
                                     float partialTick) {
        if (bodies != nebulaBodies) {
            nebulaBodies = bodies;
            nebula = bodies == null ? null : StarNebula.of(bodies, GravityField.registry(level));
        }
        boolean hidden = HyperspaceClient.frame(partialTick).cover() >= 1;
        float strength = NebulaTexture.update(nebula == null ? null : nebula.source(), hidden);
        if (strength > 0) {
            writeNebula(image, nebula, NebulaTexture.volume(nebula.source()), strength, drawn.indexOf(nebula.star()),
                    nebula.star() == primary, camera, level.getGameTime() + (double) partialTick);
        }
    }

    /**
     * The nebula rows.
     *
     * @param strength     how far it has faded in, 0 to 1
     * @param starIndex    the star at its centre, as an index into the bodies drawn
     * @param lightsCamera whether that star is the one that lights the camera's surroundings
     * @param time         game time in ticks, for how far the nebula has turned
     */
    static void writeNebula(NativeImage image, StarNebula nebula, NebulaVolume volume, float strength, int starIndex,
                            boolean lightsCamera, Vec3 camera, double time) {
        CelestialBody star = nebula.star();
        BodyAppearance.Nebula settings = nebula.source().nebula();
        BodyAppearance look = star.resolvedAppearance();
        double radius = settings.radius();
        double opticalDepth = NebulaField.opticalDepth(settings.style()) * settings.density();
        write(image, NEBULA_ROW, NB_STRENGTH, strength);
        write(image, NEBULA_ROW, NB_STAR, starIndex);
        write(image, NEBULA_ROW, NB_POS_X, star.position().x);
        write(image, NEBULA_ROW, NB_POS_X + 1, star.position().y);
        write(image, NEBULA_ROW, NB_POS_X + 2, star.position().z);
        write(image, NEBULA_ROW, NB_STAR_RADIUS, star.radius());
        write(image, NEBULA_ROW, NB_STAR_LIGHT_R, look.color().x * look.brightness());
        write(image, NEBULA_ROW, NB_STAR_LIGHT_R + 1, look.color().y * look.brightness());
        write(image, NEBULA_ROW, NB_STAR_LIGHT_R + 2, look.color().z * look.brightness());
        write(image, NEBULA_ROW, NB_RADIUS, radius);
        write(image, NEBULA_ROW, NB_EXTENT_ACROSS, volume.extentAcross * radius);
        write(image, NEBULA_ROW, NB_EXTENT_ALONG, volume.extentAlong * radius);
        write(image, NEBULA_ROW, NB_OPTICAL_DEPTH, opticalDepth);
        write(image, NEBULA_ROW, NB_GLOW, settings.resolvedGlow());
        Matrix3d toLocal = nebula.toLocal(time);
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                write(image, NEBULA_ROW, NB_MATRIX + row * 3 + column, toLocal.get(column, row) * MATRIX_SCALE);
            }
        }
        write(image, NEBULA_ROW, NB_VOXELS_ACROSS, volume.across);
        write(image, NEBULA_ROW, NB_VOXELS_ALONG, volume.along);
        write(image, NEBULA_ROW, NB_COLUMNS, volume.columns);
        write(image, NEBULA_ROW, NB_DETAIL_Y, volume.detailY);
        write(image, NEBULA_ROW, NB_TEXTURE_WIDTH, volume.width);
        write(image, NEBULA_ROW, NB_TEXTURE_HEIGHT, volume.height);
        write(image, NEBULA_ROW, NB_DETAIL, 0.35 + 0.65 * settings.resolvedTurbulence());
        write(image, NEBULA_ROW, NB_DETAIL_SCALE, settings.structureScale());

        // Ships and blocks take the starlight at the camera, if the nebula's star is the one that lights them.
        Vector3d point = toLocal.transform(new Vector3d(camera.x - star.position().x, camera.y - star.position().y,
                camera.z - star.position().z)).div(radius);
        double light = lightsCamera ? Math.pow(volume.lightAt(point.x, point.y, point.z), strength) : 1.0;
        write(image, NEBULA_ROW, NB_CAMERA_LIGHT, light);
        List<Vec3> colors = settings.resolvedColors();
        for (int i = 0; i < BodyAppearance.Nebula.MAX_COLORS; i++) {
            // The palette spread evenly over the shader's four colours.
            double at = (double) i / (BodyAppearance.Nebula.MAX_COLORS - 1) * (colors.size() - 1);
            Vec3 color = colors.get((int) at).lerp(colors.get(Math.min((int) at + 1, colors.size() - 1)), at - (int) at);
            write(image, NEBULA_ROW + 1, NB2_COLORS + i * 3, color.x);
            write(image, NEBULA_ROW + 1, NB2_COLORS + i * 3 + 1, color.y);
            write(image, NEBULA_ROW + 1, NB2_COLORS + i * 3 + 2, color.z);
        }
        double gas = volume.densityAt(point.x, point.y, point.z) * opticalDepth / radius * strength;
        write(image, NEBULA_ROW + 1, NB2_CAMERA_GAS, gas * 1000.0);
    }

    /** Starts generating the nebula of the star system that the player's ship is warping to, so it is there on arrival. */
    public static void prepareNebula(ResourceKey<Level> dimension) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        StarNebula destination = StarNebula.of(GravityField.fieldIn(level, dimension), GravityField.registry(level));
        if (destination != null) {
            NebulaTexture.prepare(destination.source());
        }
    }

    /** Stores {@code value} in one texel; see the class comment for the encoding. */
    private static void write(NativeImage image, int row, int column, double value) {
        long fixed = Math.round(value * 256.0) + (1L << 31);
        int bits = (int) Math.max(0L, Math.min(0xFFFFFFFFL, fixed));
        // NativeImage packs pixels as ABGR, so the int's low byte lands in the red channel.
        image.setPixelRGBA(column, row, bits);
    }
}

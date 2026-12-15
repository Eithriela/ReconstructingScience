package com.eithriela.reconstructingscience.client.sky;

import com.mojang.blaze3d.platform.NativeImage;
import org.jetbrains.annotations.Nullable;

/**
 * Turns a planet's cubemap texture into the equirectangular map the shader pack reads (see {@link PlanetTextureAtlas}).
 *
 * <p>A cubemap is one image holding the six square faces of a cube wrapped around the planet. Every face is drawn as
 * seen from <em>outside</em> the planet, with north (+y) up on the four side faces. The top face is a map view: north
 * (-z) up and east (+x) right. The bottom face is seen from below, with south (+z) up and east (+x) right. Two layouts
 * are accepted, told apart by their aspect ratio:
 *
 * <pre>
 * 4:3 cross                     6:1 strip
 *       +Y
 *   -X  +Z  +X  -Z              +X  -X  +Y  -Y  +Z  -Z
 *       -Y
 * </pre>
 *
 * In the cross, the four side faces read west, south, east, north from left to right, so the equator runs on unbroken
 * across the middle row, and the top and bottom faces fold onto the edges of the +Z (south) face. Empty cells of the
 * cross are ignored.
 */
public final class CubemapProjection {
    /**
     * The six faces: outward normal, then the world directions of the face image's right and up. Order: +X, -X, +Y,
     * -Y, +Z, -Z.
     */
    private static final int[][][] FACES = {
            {{1, 0, 0}, {0, 0, -1}, {0, 1, 0}},
            {{-1, 0, 0}, {0, 0, 1}, {0, 1, 0}},
            {{0, 1, 0}, {1, 0, 0}, {0, 0, -1}},
            {{0, -1, 0}, {1, 0, 0}, {0, 0, 1}},
            {{0, 0, 1}, {1, 0, 0}, {0, 1, 0}},
            {{0, 0, -1}, {-1, 0, 0}, {0, 1, 0}},
    };

    private static final int POS_X = 0;
    private static final int NEG_X = 1;
    private static final int POS_Y = 2;
    private static final int NEG_Y = 3;
    private static final int POS_Z = 4;
    private static final int NEG_Z = 5;

    /** Where each face sits in a layout, as (column, row) in face-sized cells. */
    public enum Layout {
        CROSS(4, 3, new int[][]{{2, 1}, {0, 1}, {1, 0}, {1, 2}, {1, 1}, {3, 1}}),
        STRIP(6, 1, new int[][]{{0, 0}, {1, 0}, {2, 0}, {3, 0}, {4, 0}, {5, 0}});

        private final int columns;
        private final int rows;
        private final int[][] cells;

        Layout(int columns, int rows, int[][] cells) {
            this.columns = columns;
            this.rows = rows;
            this.cells = cells;
        }

        /** The cubemap layout of {@code image}, or null if its shape isn't one (an equirectangular map, say). */
        @Nullable
        public static Layout of(NativeImage image) {
            for (Layout layout : values()) {
                if (image.getWidth() % layout.columns == 0 && image.getHeight() % layout.rows == 0
                        && image.getWidth() / layout.columns == image.getHeight() / layout.rows) {
                    return layout;
                }
            }
            return null;
        }
    }

    private CubemapProjection() {
    }

    /**
     * Fills {@code target} with an equirectangular map of {@code cubemap}: longitude across, with u = 0 at -x and
     * u = 0.5 at +x (u = atan2(z, x) / 2pi + 0.5, as the shader reads it), and the north pole at the top.
     */
    public static void toEquirectangular(NativeImage cubemap, Layout layout, NativeImage target) {
        int face = cubemap.getWidth() / layout.columns;
        int width = target.getWidth();
        int height = target.getHeight();
        for (int j = 0; j < height; j++) {
            double polar = (j + 0.5) / height * Math.PI;
            double y = Math.cos(polar);
            double ring = Math.sin(polar);
            for (int i = 0; i < width; i++) {
                double longitude = ((i + 0.5) / width - 0.5) * 2.0 * Math.PI;
                double x = Math.cos(longitude) * ring;
                double z = Math.sin(longitude) * ring;
                target.setPixelRGBA(i, j, sample(cubemap, layout, face, x, y, z));
            }
        }
    }

    /** Bilinearly filtered colour of the cubemap in direction (x, y, z). */
    private static int sample(NativeImage cubemap, Layout layout, int faceSize, double x, double y, double z) {
        double ax = Math.abs(x);
        double ay = Math.abs(y);
        double az = Math.abs(z);
        int face;
        if (ax >= ay && ax >= az) {
            face = x > 0 ? POS_X : NEG_X;
        } else if (ay >= az) {
            face = y > 0 ? POS_Y : NEG_Y;
        } else {
            face = z > 0 ? POS_Z : NEG_Z;
        }
        int[][] axes = FACES[face];
        double depth = dot(axes[0], x, y, z);
        // Face coordinates in [-1, 1]: s to the right, t up.
        double s = dot(axes[1], x, y, z) / depth;
        double t = dot(axes[2], x, y, z) / depth;

        // Pixel coordinates inside the face, with row 0 at its top. Clamped to the face so filtering never reads the
        // neighbouring cell.
        double px = Math.clamp((s + 1.0) * 0.5 * faceSize - 0.5, 0.0, faceSize - 1.0);
        double py = Math.clamp((1.0 - t) * 0.5 * faceSize - 0.5, 0.0, faceSize - 1.0);
        int x0 = (int) px;
        int y0 = (int) py;
        int x1 = Math.min(x0 + 1, faceSize - 1);
        int y1 = Math.min(y0 + 1, faceSize - 1);
        double fx = px - x0;
        double fy = py - y0;

        int originX = layout.cells[face][0] * faceSize;
        int originY = layout.cells[face][1] * faceSize;
        int c00 = cubemap.getPixelRGBA(originX + x0, originY + y0);
        int c10 = cubemap.getPixelRGBA(originX + x1, originY + y0);
        int c01 = cubemap.getPixelRGBA(originX + x0, originY + y1);
        int c11 = cubemap.getPixelRGBA(originX + x1, originY + y1);

        int result = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            double top = channel(c00, shift) * (1.0 - fx) + channel(c10, shift) * fx;
            double bottom = channel(c01, shift) * (1.0 - fx) + channel(c11, shift) * fx;
            int value = (int) Math.round(top * (1.0 - fy) + bottom * fy);
            result |= (value & 0xFF) << shift;
        }
        return result;
    }

    private static double dot(int[] axis, double x, double y, double z) {
        return axis[0] * x + axis[1] * y + axis[2] * z;
    }

    private static int channel(int color, int shift) {
        return (color >>> shift) & 0xFF;
    }
}

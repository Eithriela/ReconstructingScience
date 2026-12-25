package com.eithriela.reconstructingscience.client.weapon;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Draws {@link EnergySprite}s for {@link EnergyRenderType}: their glow, or the shade under it. Positions are in the
 * world; sizes are half the width of the shape, in blocks.
 */
final class EnergyPainter {
    /** About the size of a pixel, in blocks, at a distance of one block. */
    static final double PIXEL = 0.0013;

    /** How much of the background the shade of pure red hides where it is brightest. */
    private static final double MAX_SHADE = 0.75;

    private final VertexConsumer out;
    private final Vec3 camera;
    private final Vector3f right;
    private final Vector3f up;
    private final boolean shade;
    private int colour;
    /** A factor on the alpha of everything. */
    private double strength = 1;

    EnergyPainter(VertexConsumer out, Camera camera, boolean shade) {
        this.out = out;
        this.shade = shade;
        this.camera = camera.getPosition();
        right = new Vector3f(camera.getLeftVector()).negate();
        up = camera.getUpVector();
    }

    Vec3 camera() {
        return camera;
    }

    /**
     * The colour of what is drawn next. Its shade is the darker the more red it is. White has none: a core of several
     * layers only adds light, and gets very bright. Dark colours have little: they would leave only the shade to see.
     */
    EnergyPainter colour(int rgb) {
        if (shade) {
            int red = rgb >> 16 & 255;
            double saturation = 1 - (double) (rgb & 255) / Math.max(1, red);
            strength = MAX_SHADE * saturation * saturation * red * red / (255 * 255);
        } else {
            colour = rgb;
        }
        return this;
    }

    /** The current colour, with a brightness from 0 to 1 as its alpha. 0 if that is too dark to see. */
    private int light(double brightness) {
        int alpha = (int) Math.round(255 * strength * Math.clamp(brightness, 0, 1));
        return alpha == 0 ? 0 : alpha << 24 | colour;
    }

    private void vertex(double x, double y, double z, float u, float v, int light) {
        out.addVertex((float) x, (float) y, (float) z).setColor(light).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
    }

    /** A shape that faces the camera. */
    void sprite(EnergySprite sprite, Vec3 centre, double size, double roll, double brightness) {
        int a = light(brightness);
        if (a == 0 || size <= 0) return;
        double cos = Math.cos(roll) * size, sin = Math.sin(roll) * size;
        double ux = right.x * cos + up.x * sin, uy = right.y * cos + up.y * sin, uz = right.z * cos + up.z * sin;
        double vx = up.x * cos - right.x * sin, vy = up.y * cos - right.y * sin, vz = up.z * cos - right.z * sin;
        double x = centre.x - camera.x, y = centre.y - camera.y, z = centre.z - camera.z;
        vertex(x + ux - vx, y + uy - vy, z + uz - vz, sprite.u1, sprite.v1, a);
        vertex(x + ux + vx, y + uy + vy, z + uz + vz, sprite.u1, sprite.v0, a);
        vertex(x - ux + vx, y - uy + vy, z - uz + vz, sprite.u0, sprite.v0, a);
        vertex(x - ux - vx, y - uy - vy, z - uz - vz, sprite.u0, sprite.v1, a);
    }

    /** A flat shape at a right angle to {@code normal}, visible from both sides. */
    void disc(EnergySprite sprite, Vec3 centre, Vec3 normal, double size, double roll, double brightness) {
        int a = light(brightness);
        if (a == 0 || size <= 0) return;
        Vector3d n = new Vector3d(normal.x, normal.y, normal.z);
        Vector3d p = perpendicular(n);
        Vector3d q = new Vector3d(n).cross(p);
        double cos = Math.cos(roll) * size, sin = Math.sin(roll) * size;
        double ux = p.x * cos + q.x * sin, uy = p.y * cos + q.y * sin, uz = p.z * cos + q.z * sin;
        double vx = q.x * cos - p.x * sin, vy = q.y * cos - p.y * sin, vz = q.z * cos - p.z * sin;
        double x = centre.x - camera.x, y = centre.y - camera.y, z = centre.z - camera.z;
        // Back faces are not drawn, so exactly one of these two shows.
        vertex(x + ux - vx, y + uy - vy, z + uz - vz, sprite.u1, sprite.v1, a);
        vertex(x + ux + vx, y + uy + vy, z + uz + vz, sprite.u1, sprite.v0, a);
        vertex(x - ux + vx, y - uy + vy, z - uz + vz, sprite.u0, sprite.v0, a);
        vertex(x - ux - vx, y - uy - vy, z - uz - vz, sprite.u0, sprite.v1, a);

        vertex(x - ux - vx, y - uy - vy, z - uz - vz, sprite.u0, sprite.v1, a);
        vertex(x - ux + vx, y - uy + vy, z - uz + vz, sprite.u0, sprite.v0, a);
        vertex(x + ux + vx, y + uy + vy, z + uz + vz, sprite.u1, sprite.v0, a);
        vertex(x + ux - vx, y + uy - vy, z + uz - vz, sprite.u1, sprite.v1, a);
    }

    /** Any unit vector at a right angle to {@code n}. */
    static Vector3d perpendicular(Vector3d n) {
        Vector3d other = Math.abs(n.y) < 0.9 ? new Vector3d(0, 1, 0) : new Vector3d(1, 0, 0);
        return other.cross(n).normalize();
    }

    /**
     * A strip between two points that turns around its own axis to face the camera. {@code v0} and {@code v1} are the
     * parts of the sprite's height at the two ends, from 0 to 1.
     */
    void strip(EnergySprite sprite, Vec3 from, Vec3 to, double sizeFrom, double sizeTo, float v0, float v1,
               double brightnessFrom, double brightnessTo) {
        int a = light(brightnessFrom), b = light(brightnessTo);
        if (a == 0 && b == 0) return;
        double ax = from.x - camera.x, ay = from.y - camera.y, az = from.z - camera.z;
        double bx = to.x - camera.x, by = to.y - camera.y, bz = to.z - camera.z;
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        // The direction at a right angle to both the strip and the line to the camera, the same all along the strip.
        double wx = ay * dz - az * dy, wy = az * dx - ax * dz, wz = ax * dy - ay * dx;
        double length = Math.sqrt(wx * wx + wy * wy + wz * wz);
        if (length < 1e-9) return;
        wx /= length;
        wy /= length;
        wz /= length;
        float va = sprite.v(v0), vb = sprite.v(v1);
        vertex(ax + wx * sizeFrom, ay + wy * sizeFrom, az + wz * sizeFrom, sprite.u1, va, a);
        vertex(bx + wx * sizeTo, by + wy * sizeTo, bz + wz * sizeTo, sprite.u1, vb, b);
        vertex(bx - wx * sizeTo, by - wy * sizeTo, bz - wz * sizeTo, sprite.u0, vb, b);
        vertex(ax - wx * sizeFrom, ay - wy * sizeFrom, az - wz * sizeFrom, sprite.u0, va, a);
    }

    /**
     * A strand wound around a line, from {@code start} to {@code end} blocks along it.
     *
     * @param phase      the angle at 0 blocks
     * @param pitch      blocks per turn; negative winds the other way
     * @param radius     distance from the line, for each position along it
     * @param brightness for each position along the line
     */
    void helix(Vec3 origin, Vec3 direction, double start, double end, double phase, double pitch, Curve radius,
               double size, Curve brightness) {
        if (end <= start) return;
        Vector3d p = perpendicular(new Vector3d(direction.x, direction.y, direction.z));
        Vector3d q = new Vector3d(direction.x, direction.y, direction.z).cross(p);
        // Steps are fixed to the line, so that the strand does not shimmer as its ends move.
        double step = Math.abs(pitch) / 14;
        Vec3 last = null;
        double lastBrightness = 0;
        for (double t = start; ; t = Math.min(end, (Math.floor(t / step + 1e-6) + 1) * step)) {
            double angle = phase + 2 * Math.PI * t / pitch;
            double r = radius.at(t), cos = Math.cos(angle) * r, sin = Math.sin(angle) * r;
            Vec3 point = new Vec3(origin.x + direction.x * t + p.x * cos + q.x * sin,
                    origin.y + direction.y * t + p.y * cos + q.y * sin,
                    origin.z + direction.z * t + p.z * cos + q.z * sin);
            double b = brightness.at(t);
            if (last != null) strip(EnergySprite.THREAD, last, point, size, size, 0, 1, lastBrightness, b);
            if (t >= end) return;
            last = point;
            lastBrightness = b;
        }
    }

    @FunctionalInterface
    interface Curve {
        double at(double t);
    }

    static double smooth(double from, double to, double x) {
        double t = Math.clamp((x - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }
}

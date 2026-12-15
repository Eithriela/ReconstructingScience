package com.eithriela.reconstructingscience.block.holo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Where a holo-projector's hologram is in the world.
 * <p>
 * The hologram fills the 3x3x3 blocks above the projector, centred on it. Its front faces the same way as the
 * projector's front. Seen by a viewer standing in front of it, the volume's coordinates run like a monitor's, plus
 * depth: columns (x) to the viewer's right, rows (y) downwards, and layers (z) away from the viewer. Cell 1,1,1 is in
 * the top left front corner.
 */
public final class HoloGeometry {
    /** Edge length of the hologram volume, in blocks. */
    public static final int SIZE = 3;
    private static final Vec3 ROW_AXIS = new Vec3(0, -1, 0);

    private HoloGeometry() {
    }

    /** Unit vector along which layers (z) increase: from the front of the volume to its back. */
    public static Vec3 depthAxis(Direction facing) {
        return new Vec3(-facing.getStepX(), 0, -facing.getStepZ());
    }

    /** Unit vector along which columns (x) increase: the viewer's right. */
    public static Vec3 columnAxis(Direction facing) {
        Vec3 depth = depthAxis(facing);
        // depth x up
        return new Vec3(-depth.z, 0, depth.x);
    }

    /** Unit vector along which rows (y) increase: down. */
    public static Vec3 rowAxis() {
        return ROW_AXIS;
    }

    /** The top left front corner of the volume, in world coordinates. */
    public static Vec3 corner(BlockPos pos, Direction facing) {
        Vec3 column = columnAxis(facing), depth = depthAxis(facing);
        double half = SIZE / 2.0;
        return new Vec3(
                pos.getX() + 0.5 - half * (column.x + depth.x),
                pos.getY() + 1 + SIZE,
                pos.getZ() + 0.5 - half * (column.z + depth.z));
    }

    /** The projector block and its hologram. */
    public static AABB bounds(BlockPos pos) {
        return new AABB(pos.getX() - 1, pos.getY(), pos.getZ() - 1,
                pos.getX() + 2, pos.getY() + 1 + SIZE, pos.getZ() + 2);
    }

    /** A cell hit by a ray, zero-based, and the distance along the ray to it. */
    public record Hit(int x, int y, int z, double distance) {
    }

    /**
     * Casts a ray through the hologram. Each layer is a flat sheet through the middle of its cells, as it is drawn,
     * so the ray hits the first visible cell on the first sheet it crosses.
     *
     * @param direction   unit vector
     * @param maxDistance the furthest hit to accept, in blocks
     */
    @Nullable
    public static Hit raycast(BlockPos pos, Direction facing, HoloVolume volume, Vec3 origin, Vec3 direction,
                              double maxDistance) {
        Vec3 column = columnAxis(facing), depth = depthAxis(facing);
        Vec3 relative = origin.subtract(corner(pos, facing));
        double u = relative.dot(column), v = relative.dot(ROW_AXIS), w = relative.dot(depth);
        double du = direction.dot(column), dv = direction.dot(ROW_AXIS), dw = direction.dot(depth);
        if (Math.abs(dw) < 1e-9) return null;

        int width = volume.getWidth(), height = volume.getHeight(), layers = volume.getDepth();
        double cellWidth = (double) SIZE / width, cellHeight = (double) SIZE / height, cellDepth = (double) SIZE / layers;

        // Visit the sheets in the order the ray crosses them.
        int first = dw > 0 ? 0 : layers - 1, step = dw > 0 ? 1 : -1;
        for (int z = first; z >= 0 && z < layers; z += step) {
            double t = ((z + 0.5) * cellDepth - w) / dw;
            if (t < 0) continue;
            if (t > maxDistance) break;
            int x = (int) Math.floor((u + t * du) / cellWidth);
            int y = (int) Math.floor((v + t * dv) / cellHeight);
            if (volume.isVisible(x, y, z)) return new Hit(x, y, z, t);
        }
        return null;
    }
}

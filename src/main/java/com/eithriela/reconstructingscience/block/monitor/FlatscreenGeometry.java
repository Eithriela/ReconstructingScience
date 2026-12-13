package com.eithriela.reconstructingscience.block.monitor;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Geometry of the flatscreen monitor in its unrotated model space, and the rotation that tilts it.
 * <p>
 * In model space (pixels, 0 to 16) the screen is the box [0, 16] x [0, 16] x [7, 9]. Its display faces north (-Z):
 * the front face is the plane z = 7, and the display is the 14x14 square inside the 1 pixel border. The block is
 * rotated about its centre, first by the pitch around X (tilting the display upwards), then by the yaw around Y
 * (turning it clockwise seen from above).
 */
public final class FlatscreenGeometry {
    public static final float DEGREES_PER_STEP = 15f;

    /** Front face of the screen, in pixels. */
    public static final float FRONT_Z = 7f;
    public static final float BACK_Z = 9f;
    /** Edges of the display area (inside the border), in pixels. */
    public static final float DISPLAY_MIN = 1f;
    public static final float DISPLAY_MAX = 15f;
    public static final float DISPLAY_SIZE = DISPLAY_MAX - DISPLAY_MIN;

    private static final VoxelShape[] SHAPES =
            new VoxelShape[FlatscreenMonitorBlock.YAW_STEPS * FlatscreenMonitorBlock.PITCH_VALUES];

    private FlatscreenGeometry() {
    }

    public static float yawDegrees(BlockState state) {
        return state.getValue(FlatscreenMonitorBlock.YAW) * DEGREES_PER_STEP;
    }

    public static float pitchDegrees(BlockState state) {
        return (state.getValue(FlatscreenMonitorBlock.PITCH) - FlatscreenMonitorBlock.PITCH_LEVEL) * DEGREES_PER_STEP;
    }

    /** Rotation from model space to world space, about the block centre. */
    public static Quaternionf rotation(BlockState state) {
        return new Quaternionf()
                .rotateY((float) Math.toRadians(-yawDegrees(state)))
                .rotateX((float) Math.toRadians(pitchDegrees(state)));
    }

    /**
     * The outline and collision shape: the rotated screen, voxelised at 1 pixel resolution and clipped to the block.
     * Shapes are computed on first use and cached per state.
     */
    public static VoxelShape shape(BlockState state) {
        int index = state.getValue(FlatscreenMonitorBlock.YAW) * FlatscreenMonitorBlock.PITCH_VALUES
                + state.getValue(FlatscreenMonitorBlock.PITCH);
        VoxelShape shape = SHAPES[index];
        if (shape == null) {
            shape = SHAPES[index] = computeShape(state);
        }
        return shape;
    }

    private static VoxelShape computeShape(BlockState state) {
        Quaternionf toModel = rotation(state).conjugate();
        Vector3f point = new Vector3f();
        VoxelShape result = Shapes.empty();

        // Test the centre of every pixel-sized cell. Runs of filled cells along Z become one box each.
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                int runStart = -1;
                for (int z = 0; z <= 16; z++) {
                    boolean filled = z < 16 && insideScreen(toModel, point.set(x + 0.5f, y + 0.5f, z + 0.5f));
                    if (filled && runStart < 0) {
                        runStart = z;
                    } else if (!filled && runStart >= 0) {
                        result = Shapes.joinUnoptimized(result,
                                Shapes.box(x / 16.0, y / 16.0, runStart / 16.0, (x + 1) / 16.0, (y + 1) / 16.0, z / 16.0),
                                BooleanOp.OR);
                        runStart = -1;
                    }
                }
            }
        }
        return result.optimize();
    }

    private static boolean insideScreen(Quaternionf toModel, Vector3f pixel) {
        toModel.transform(pixel.sub(8f, 8f, 8f)).add(8f, 8f, 8f);
        return pixel.x >= 0f && pixel.x <= 16f
                && pixel.y >= 0f && pixel.y <= 16f
                && pixel.z >= FRONT_Z && pixel.z <= BACK_Z;
    }

    /**
     * Casts a ray against the front of the display.
     *
     * @return where the ray hits the display, as (column, row) fractions from 0 to 1 measured from the top left
     * corner as the viewer sees it, or null if it misses the display or hits the screen from behind.
     */
    @Nullable
    public static Vec2 hitDisplay(BlockState state, BlockPos pos, Vec3 origin, Vec3 direction) {
        Quaternionf toModel = rotation(state).conjugate();
        Vector3f o = toModel.transform(new Vector3f(
                (float) ((origin.x - pos.getX()) * 16 - 8),
                (float) ((origin.y - pos.getY()) * 16 - 8),
                (float) ((origin.z - pos.getZ()) * 16 - 8)));
        Vector3f d = toModel.transform(new Vector3f((float) direction.x, (float) direction.y, (float) direction.z));

        // The display faces -Z, so a ray that hits it from the front travels towards +Z.
        if (d.z <= 1e-6f) return null;
        float t = (FRONT_Z - 8f - o.z) / d.z;
        if (t < 0) return null;

        float x = o.x + t * d.x + 8f;
        float y = o.y + t * d.y + 8f;
        // Seen from the front, the viewer's right is -X and up is +Y.
        float u = (DISPLAY_MAX - x) / DISPLAY_SIZE;
        float v = (DISPLAY_MAX - y) / DISPLAY_SIZE;
        if (u < 0f || u >= 1f || v < 0f || v >= 1f) return null;
        return new Vec2(u, v);
    }
}

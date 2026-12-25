package com.eithriela.reconstructingscience.planet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Somewhere blocks can be put, with the round and slanted shapes plants, rocks and buildings are made of. */
public abstract class Voxels {
    public abstract void set(int x, int y, int z, BlockState state);

    /** A solid ellipsoid; {@code rough} (0 to 1) eats away at its surface. */
    public void ellipsoid(double cx, double cy, double cz, double rx, double ry, double rz, double rough,
                          PlanetRandom random, BlockState state) {
        for (int y = Mth.floor(cy - ry); y <= Mth.ceil(cy + ry); y++) {
            for (int x = Mth.floor(cx - rx); x <= Mth.ceil(cx + rx); x++) {
                for (int z = Mth.floor(cz - rz); z <= Mth.ceil(cz + rz); z++) {
                    double d = Mth.square((x - cx) / rx) + Mth.square((y - cy) / ry) + Mth.square((z - cz) / rz);
                    if (d <= 1.0 - (rough > 0.0 && d > 0.45 ? random.next() * rough : 0.0)) set(x, y, z, state);
                }
            }
        }
    }

    /** A line with a round cross-section whose radius goes from {@code r1} to {@code r2}. Logs follow its direction. */
    public void limb(double x1, double y1, double z1, double x2, double y2, double z2, double r1, double r2,
                     BlockState state) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double dz = z2 - z1;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        int steps = Math.max(1, (int) Math.ceil(length * 1.5));
        BlockState along = turned(state, Math.abs(dy) >= Math.max(Math.abs(dx), Math.abs(dz)) ? Direction.Axis.Y
                : Math.abs(dx) > Math.abs(dz) ? Direction.Axis.X : Direction.Axis.Z);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double r = Mth.lerp(t, r1, r2);
            double x = x1 + dx * t;
            double y = y1 + dy * t;
            double z = z1 + dz * t;
            if (r <= 0.75) {
                set(Mth.floor(x + 0.5), Mth.floor(y + 0.5), Mth.floor(z + 0.5), along);
                continue;
            }
            for (int bx = Mth.floor(x - r + 0.5); bx <= x + r; bx++) {
                for (int by = Mth.floor(y - r + 0.5); by <= y + r; by++) {
                    for (int bz = Mth.floor(z - r + 0.5); bz <= z + r; bz++) {
                        if (Mth.square(bx - x) + Mth.square(by - y) + Mth.square(bz - z) <= r * r) set(bx, by, bz, along);
                    }
                }
            }
        }
    }

    public void disc(double cx, int y, double cz, double radius, BlockState state) {
        for (int x = Mth.floor(cx - radius); x <= Mth.ceil(cx + radius); x++) {
            for (int z = Mth.floor(cz - radius); z <= Mth.ceil(cz + radius); z++) {
                if (Mth.square(x - cx) + Mth.square(z - cz) <= radius * radius) set(x, y, z, state);
            }
        }
    }

    public static BlockState turned(BlockState state, Direction.Axis axis) {
        return state.hasProperty(RotatedPillarBlock.AXIS) ? state.setValue(RotatedPillarBlock.AXIS, axis) : state;
    }

    /** Leaves that do not decay, however far they are from a log. */
    public static BlockState persistent(BlockState state) {
        return state.hasProperty(LeavesBlock.PERSISTENT) ? state.setValue(LeavesBlock.PERSISTENT, true) : state;
    }

    /** Writes into the chunks being generated. Only fills air and plants, and never reaches into unloaded chunks. */
    static final class World extends Voxels {
        private final WorldGenLevel level;
        private final int minX;
        private final int minZ;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        /** Also replaces solid blocks other than bedrock, for things that are embedded in the ground. */
        boolean force;

        World(WorldGenLevel level, int chunkX, int chunkZ) {
            this.level = level;
            this.minX = (chunkX - 1) << 4;
            this.minZ = (chunkZ - 1) << 4;
        }

        @Override
        public void set(int x, int y, int z, BlockState state) {
            if (x < minX || z < minZ || x >= minX + 48 || z >= minZ + 48 || level.isOutsideBuildHeight(y)) return;
            BlockState old = level.getBlockState(pos.set(x, y, z));
            boolean free = old.isAir() || old.canBeReplaced() && old.getFluidState().isEmpty()
                    || old.getBlock() instanceof LeavesBlock;
            if (!free && !(force && old.getDestroySpeed(level, pos) >= 0.0F && !old.hasBlockEntity())) return;
            if (state.hasProperty(BlockStateProperties.WATERLOGGED)) state = state.setValue(BlockStateProperties.WATERLOGGED, false);
            level.setBlock(pos, state, 2);
        }
    }
}

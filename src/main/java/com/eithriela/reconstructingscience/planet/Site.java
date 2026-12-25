package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.planet.site.Canvas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** One chunk while it is being decorated: where its ground is, its biomes, and the sites with a part in it. */
record Site(WorldGenLevel level, ChunkAccess chunk, PlanetTerrain terrain, Voxels.World voxels, List<Canvas> sites) {
    int x(int dx) {
        return chunk.getPos().getMinBlockX() + dx;
    }

    int z(int dz) {
        return chunk.getPos().getMinBlockZ() + dz;
    }

    Holder<Biome> biomeAt(int dx, int dz) {
        int y = Math.max(PlanetTerrain.SEA_LEVEL, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, dx, dz));
        return level.getBiome(new BlockPos(x(dx), y, z(dz)));
    }

    /** The top solid block of a column of this chunk, or {@code null} if it is under water, a plant or a building. */
    @Nullable
    BlockPos ground(int dx, int dz) {
        int x = x(dx);
        int z = z(dz);
        for (Canvas canvas : sites) {
            if (canvas.taken(x, z) || canvas.taken(x + 1, z) || canvas.taken(x - 1, z) || canvas.taken(x, z + 1) || canvas.taken(x, z - 1)) return null;
        }
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
        BlockPos pos = new BlockPos(x, y, z);
        return PlanetFlora.isGround(level.getBlockState(pos)) ? pos : null;
    }

    /** Whether someone levelled the ground here to build on it. */
    boolean levelled(int dx, int dz) {
        return terrain.column(x(dx), z(dz)).site > 0.4;
    }

    /** Whether the ground around a column rises or falls by at most {@code limit} blocks. */
    boolean steady(int dx, int dz, int limit) {
        int x = x(dx);
        int z = z(dz);
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        return Math.abs(level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x + 2, z) - y) <= limit
                && Math.abs(level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x - 2, z) - y) <= limit
                && Math.abs(level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z + 2) - y) <= limit
                && Math.abs(level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z - 2) - y) <= limit;
    }
}

package com.eithriela.reconstructingscience.space.asteroid;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * One asteroid: where it is, its shape and which block it has where. Everything about it is worked out from the world
 * seed, so each chunk it touches can generate its own part, in any order. Immutable.
 *
 * <p>Its ore runs through the whole volume in winding veins, like vanilla's large ore veins: a vein is where two noise
 * fields are both close to zero. In a vein, ore is mixed with the asteroid's second rock.
 */
public final class Asteroid {
    /** Size of the patches of the second rock, in blocks. */
    private static final double PATCH_SIZE = 5.0;
    private static final double PATCH_DETAIL_SIZE = 2.5;
    /** How high the patch noise has to be for the second rock. Lower means more of it. */
    private static final double PATCH_THRESHOLD = 0.12;
    /** Distance between neighbouring veins, roughly, in blocks. */
    private static final double VEIN_SPACING = 10.0;
    /** How far from zero the vein noise may be inside a vein. Higher means thicker veins. */
    private static final double VEIN_THICKNESS = 0.085;
    /** Share of a vein's blocks that are ore. */
    private static final float ORE_DENSITY = 0.4F;
    /** Share of the ore that comes as raw ore blocks. */
    private static final float RAW_BLOCK_SHARE = 0.9F;

    /** The noise fields that place the blocks. One set serves every asteroid in a dimension. */
    record Noises(long seed, ImprovedNoise patches, ImprovedNoise patchDetail, ImprovedNoise veinA, ImprovedNoise veinB) {
        static Noises create(long seed, RandomSource random) {
            return new Noises(seed, new ImprovedNoise(random), new ImprovedNoise(random), new ImprovedNoise(random),
                    new ImprovedNoise(random));
        }
    }

    private final AsteroidType type;
    @Nullable
    private final AsteroidOre ore;
    private final AsteroidShape shape;
    private final Vec3 centre;
    private final Noises noises;
    @Nullable
    private final ChunkPos veinChunk;

    private final int minX;
    private final int minY;
    private final int minZ;
    private final int maxX;
    private final int maxY;
    private final int maxZ;

    /** @param centre centre of the asteroid's bounding box */
    Asteroid(AsteroidType type, AsteroidShape shape, Vec3 centre, Noises noises, RandomSource random) {
        this.type = type;
        this.shape = shape;
        this.centre = centre;
        this.noises = noises;
        this.ore = type.pickOre(random);

        Vector3d half = shape.halfSize();
        minX = Mth.floor(centre.x - half.x);
        minY = Mth.floor(centre.y - half.y);
        minZ = Mth.floor(centre.z - half.z);
        maxX = Mth.ceil(centre.x + half.x);
        maxY = Mth.ceil(centre.y + half.y);
        maxZ = Mth.ceil(centre.z + half.z);

        veinChunk = type == AsteroidType.ICE ? pickVeinChunk(random) : null;
    }

    /**
     * Ice asteroids: the chunk with the Create: Ore Excavation vein of metallic hydrogen, one of those the asteroid is
     * in. {@code null} for every other type.
     */
    @Nullable
    public ChunkPos veinChunk() {
        return veinChunk;
    }

    /** A random chunk that has some of the asteroid at its centre, so there is ground to put a drill on. */
    private ChunkPos pickVeinChunk(RandomSource random) {
        List<ChunkPos> candidates = new ArrayList<>();
        for (int x = SectionPos.blockToSectionCoord(minX); x <= SectionPos.blockToSectionCoord(maxX); x++) {
            for (int z = SectionPos.blockToSectionCoord(minZ); z <= SectionPos.blockToSectionCoord(maxZ); z++) {
                ChunkPos chunk = new ChunkPos(x, z);
                for (int y = minY; y <= maxY; y += 4) {
                    if (contains(chunk.getMiddleBlockX(), y, chunk.getMiddleBlockZ())) {
                        candidates.add(chunk);
                        break;
                    }
                }
            }
        }
        return candidates.isEmpty()
                ? new ChunkPos(SectionPos.blockToSectionCoord(centre.x), SectionPos.blockToSectionCoord(centre.z))
                : candidates.get(random.nextInt(candidates.size()));
    }

    private boolean contains(int x, int y, int z) {
        return shape.contains(x + 0.5 - centre.x, y + 0.5 - centre.y, z + 0.5 - centre.z);
    }

    /** The asteroid's block at a position, or {@code null} where it has none. */
    @Nullable
    public BlockState blockAt(int x, int y, int z) {
        if (x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ || !contains(x, y, z)) {
            return null;
        }
        if (ore != null
                && Math.abs(sample(noises.veinA, x, y, z, VEIN_SPACING)) < VEIN_THICKNESS
                && Math.abs(sample(noises.veinB, x, y, z, VEIN_SPACING)) < VEIN_THICKNESS) {
            long bits = RandomSupport.mixStafford13(BlockPos.asLong(x, y, z) ^ noises.seed);
            if (fraction(bits >>> 40) < ORE_DENSITY) {
                return fraction(bits >>> 16) < RAW_BLOCK_SHARE ? ore.rawBlock() : ore.ore();
            }
            return type.patches();
        }
        double patch = sample(noises.patches, x, y, z, PATCH_SIZE)
                + 0.5 * sample(noises.patchDetail, x, y, z, PATCH_DETAIL_SIZE);
        return patch > PATCH_THRESHOLD ? type.patches() : type.rock();
    }

    private static double sample(ImprovedNoise noise, int x, int y, int z, double size) {
        return noise.noise(x / size, y / size, z / size);
    }

    /** The lowest 24 bits as a number from 0 to 1. */
    private static float fraction(long bits) {
        return (bits & 0xFFFFFF) * 0x1.0p-24F;
    }

    int minY() {
        return minY;
    }

    int maxY() {
        return maxY;
    }

    /** Height of the topmost block in a column that {@code type} counts, plus one, or {@code fallback} without any. */
    int topOfColumn(int x, int z, Heightmap.Types type, int fallback) {
        for (int y = maxY; y >= minY; y--) {
            BlockState state = blockAt(x, y, z);
            if (state != null && type.isOpaque().test(state)) {
                return y + 1;
            }
        }
        return fallback;
    }

    /** Places the part of the asteroid that is in {@code chunk}. */
    void fill(ChunkAccess chunk) {
        ChunkPos pos = chunk.getPos();
        int fromX = Math.max(minX, pos.getMinBlockX());
        int toX = Math.min(maxX, pos.getMaxBlockX());
        int fromZ = Math.max(minZ, pos.getMinBlockZ());
        int toZ = Math.min(maxZ, pos.getMaxBlockZ());
        int fromY = Math.max(minY, chunk.getMinBuildHeight());
        int toY = Math.min(maxY, chunk.getMaxBuildHeight() - 1);
        if (fromX > toX || fromZ > toZ || fromY > toY) {
            return;
        }
        Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        for (int index = chunk.getSectionIndex(fromY); index <= chunk.getSectionIndex(toY); index++) {
            LevelChunkSection section = chunk.getSection(index);
            int sectionY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
            section.acquire();
            try {
                for (int y = Math.max(fromY, sectionY); y <= Math.min(toY, sectionY + 15); y++) {
                    for (int z = fromZ; z <= toZ; z++) {
                        for (int x = fromX; x <= toX; x++) {
                            BlockState state = blockAt(x, y, z);
                            if (state != null) {
                                section.setBlockState(x & 15, y & 15, z & 15, state, false);
                                oceanFloor.update(x & 15, y, z & 15, state);
                                surface.update(x & 15, y, z & 15, state);
                            }
                        }
                    }
                }
            } finally {
                section.release();
            }
        }
    }
}

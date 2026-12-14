package com.eithriela.reconstructingscience.space;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Generates a space dimension: empty void, plus every celestial body of the dimension as a solid sphere of its block.
 *
 * <p>Bodies come from the {@code celestial_body} registry, which is only reachable through the level, so the spheres
 * are placed in {@link #buildSurface} (the first step that gets a {@link WorldGenRegion}) rather than in
 * {@link #fillFromNoise}. A 16^3 section that lies entirely inside a body is filled in one step, so chunks deep inside
 * a planet cost almost nothing to generate.
 */
public class SpaceChunkGenerator extends ChunkGenerator {
    public static final MapCodec<SpaceChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Biome.CODEC.fieldOf("biome").forGetter(generator -> generator.biome)
    ).apply(instance, SpaceChunkGenerator::new));

    private final Holder<Biome> biome;

    public SpaceChunkGenerator(Holder<Biome> biome) {
        super(new FixedBiomeSource(biome));
        this.biome = biome;
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structureManager, RandomState random, ChunkAccess chunk) {
        List<CelestialBody> bodies = GravityField.bodiesIn(region.getLevel());
        if (bodies.isEmpty()) {
            return;
        }
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        LevelChunkSection[] sections = chunk.getSections();
        for (int index = 0; index < sections.length; index++) {
            int minY = chunk.getSectionYFromSectionIndex(index) << 4;
            for (CelestialBody body : bodies) {
                fillSection(chunk, index, body, minX, minY, minZ);
            }
        }
        Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.OCEAN_FLOOR_WG));
    }

    /** Places the part of {@code body} that falls in one 16^3 section. */
    private static void fillSection(ChunkAccess chunk, int index, CelestialBody body, int minX, int minY, int minZ) {
        Vec3 centre = body.position();
        double radius = body.radius();
        double radiusSquared = radius * radius;
        // Distances from the centre to the nearest and farthest points of the section's 16^3 box.
        double nearest = squared(clampedOffset(centre.x, minX)) + squared(clampedOffset(centre.y, minY)) + squared(clampedOffset(centre.z, minZ));
        if (nearest > radiusSquared) {
            return;
        }
        double farthest = squared(farthestOffset(centre.x, minX)) + squared(farthestOffset(centre.y, minY)) + squared(farthestOffset(centre.z, minZ));
        BlockState state = body.block().defaultBlockState();
        LevelChunkSection[] sections = chunk.getSections();

        if (farthest <= radiusSquared) {
            // The whole section is inside the body: one palette entry, no per-block work.
            LevelChunkSection old = sections[index];
            sections[index] = new LevelChunkSection(
                    new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, state, PalettedContainer.Strategy.SECTION_STATES),
                    old.getBiomes());
            sections[index].recalcBlockCounts();
            return;
        }

        LevelChunkSection section = sections[index];
        for (int y = 0; y < 16; y++) {
            double dy = minY + y + 0.5 - centre.y;
            for (int z = 0; z < 16; z++) {
                double dz = minZ + z + 0.5 - centre.z;
                double rowRemaining = radiusSquared - dy * dy - dz * dz;
                if (rowRemaining < 0) {
                    continue;
                }
                for (int x = 0; x < 16; x++) {
                    double dx = minX + x + 0.5 - centre.x;
                    if (dx * dx <= rowRemaining) {
                        section.setBlockState(x, y, z, state, false);
                    }
                }
            }
        }
    }

    /** Offset from {@code centre} to the nearest block-centre coordinate of the span [min, min + 16). */
    private static double clampedOffset(double centre, int min) {
        double nearest = Math.max(min + 0.5, Math.min(centre, min + 15.5));
        return nearest - centre;
    }

    /** Offset from {@code centre} to the farthest block-centre coordinate of the span [min, min + 16). */
    private static double farthestOffset(double centre, int min) {
        return Math.max(Math.abs(min + 0.5 - centre), Math.abs(min + 15.5 - centre));
    }

    private static double squared(double value) {
        return value * value;
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState randomState, StructureManager structureManager, ChunkAccess chunk) {
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public void applyCarvers(WorldGenRegion level, long seed, RandomState random, BiomeManager biomeManager,
                             StructureManager structureManager, ChunkAccess chunk, GenerationStep.Carving step) {
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion level) {
    }

    @Override
    public int getGenDepth() {
        return 4064;
    }

    @Override
    public int getSeaLevel() {
        return -2032;
    }

    @Override
    public int getMinY() {
        return -2032;
    }

    /**
     * Used for structure placement and spawn search, neither of which happens in space. The bodies are not reachable
     * from here, so report empty columns.
     */
    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        return level.getMinBuildHeight();
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        BlockState[] column = new BlockState[level.getHeight()];
        Arrays.fill(column, Blocks.AIR.defaultBlockState());
        return new NoiseColumn(level.getMinBuildHeight(), column);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
    }
}

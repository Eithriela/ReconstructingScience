package com.eithriela.reconstructingscience.space;

import com.eithriela.reconstructingscience.space.asteroid.AsteroidField;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Generates a space dimension: empty void with asteroids in it (see {@link AsteroidField}). Celestial bodies have no
 * blocks of their own; the shader pack draws them.
 */
public class SpaceChunkGenerator extends ChunkGenerator {
    public static final MapCodec<SpaceChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Biome.CODEC.fieldOf("biome").forGetter(generator -> generator.biome)
    ).apply(instance, SpaceChunkGenerator::new));

    private final Holder<Biome> biome;
    /**
     * Set when the level loads, because a generator does not know its dimension and so not its bodies either.
     * {@code null} without a star.
     */
    @Nullable
    private volatile AsteroidField asteroids;

    public SpaceChunkGenerator(Holder<Biome> biome) {
        // Only the features in the biome's own file. Mods that add their ores to every biome would otherwise put them in
        // the asteroids.
        super(new FixedBiomeSource(biome),
                holder -> holder.value().modifiableBiomeInfo().getOriginalBiomeInfo().generationSettings());
        this.biome = biome;
    }

    /** The dimension's asteroids, or {@code null} if it has none. */
    @Nullable
    public AsteroidField asteroids() {
        return asteroids;
    }

    public void setAsteroids(@Nullable AsteroidField asteroids) {
        this.asteroids = asteroids;
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structureManager, RandomState random, ChunkAccess chunk) {
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState randomState, StructureManager structureManager, ChunkAccess chunk) {
        AsteroidField field = asteroids;
        if (field == null || !field.mayHaveAsteroid(chunk.getPos())) {
            return CompletableFuture.completedFuture(chunk);
        }
        return CompletableFuture.supplyAsync(Util.wrapThreadWithTaskName("asteroid_fill", () -> {
            field.fill(chunk);
            return chunk;
        }), Util.backgroundExecutor());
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

    /** Used for structure placement and spawn search, neither of which happens in space. */
    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        AsteroidField field = asteroids;
        return field == null ? level.getMinBuildHeight() : field.topOfColumn(x, z, type, level.getMinBuildHeight());
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        BlockState[] column = new BlockState[level.getHeight()];
        Arrays.fill(column, Blocks.AIR.defaultBlockState());
        AsteroidField field = asteroids;
        if (field != null) {
            field.fillColumn(x, z, level.getMinBuildHeight(), column);
        }
        return new NoiseColumn(level.getMinBuildHeight(), column);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
    }
}

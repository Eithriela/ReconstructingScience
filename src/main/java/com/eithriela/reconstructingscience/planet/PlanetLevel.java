package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.mixin.MinecraftServerAccessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.level.storage.WorldData;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The surface of a generated planet. Has a seed of its own, so no two planets share caves, structures or features. */
public final class PlanetLevel extends ServerLevel {
    private static final ChunkProgressListener NO_PROGRESS = new ChunkProgressListener() {
        @Override
        public void updateSpawnPos(ChunkPos center) {
        }

        @Override
        public void onStatusChange(ChunkPos pos, @Nullable ChunkStatus status) {
        }

        @Override
        public void start() {
        }

        @Override
        public void stop() {
        }
    };

    /** The planet being created: vanilla's constructor already asks for the seed, before any field here is set. */
    private static PlanetProfile creating;

    private final PlanetProfile profile;

    private PlanetLevel(MinecraftServer server, PlanetProfile profile, LevelStem stem, ServerLevelData data) {
        super(server, ((MinecraftServerAccessor) server).reconstructingscience$executor(),
                ((MinecraftServerAccessor) server).reconstructingscience$storageSource(), data, profile.dimension(), stem,
                NO_PROGRESS, false, BiomeManager.obfuscateSeed(profile.levelSeed()), List.of(), false,
                server.overworld().getRandomSequences());
        this.profile = profile;
    }

    static PlanetLevel create(MinecraftServer server, PlanetProfile profile) {
        LevelStem stem = new LevelStem(server.registryAccess().lookupOrThrow(Registries.DIMENSION_TYPE)
                .getOrThrow(profile.dimensionType()), profile.generator());
        WorldData world = server.getWorldData();
        boolean weather = profile.climate().type().habitable();
        ServerLevelData data = weather ? new DerivedLevelData(world, world.overworldData())
                : new Weatherless(world, world.overworldData());
        creating = profile;
        try {
            return new PlanetLevel(server, profile, stem, data);
        } finally {
            creating = null;
        }
    }

    public PlanetProfile profile() {
        return profile;
    }

    @Override
    public long getSeed() {
        PlanetProfile current = profile != null ? profile : creating;
        return current.levelSeed();
    }

    /** The planet whose surface {@code level} is, or {@code null}. */
    @Nullable
    public static PlanetProfile profileOf(Level level) {
        return level instanceof PlanetLevel planet ? planet.profile : null;
    }

    static ResourceKey<Level> key(PlanetProfile profile) {
        return profile.dimension();
    }

    /** Shares the overworld's time but not its rain and thunder. */
    private static final class Weatherless extends DerivedLevelData {
        Weatherless(WorldData world, ServerLevelData overworld) {
            super(world, overworld);
        }

        @Override
        public boolean isRaining() {
            return false;
        }

        @Override
        public boolean isThundering() {
            return false;
        }
    }
}

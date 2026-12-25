package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registers the planet generator. */
public final class ModPlanets {
    private static final DeferredRegister<MapCodec<? extends ChunkGenerator>> CHUNK_GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, ReconstructingScience.MODID);
    private static final DeferredRegister<MapCodec<? extends BiomeSource>> BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, ReconstructingScience.MODID);

    static {
        CHUNK_GENERATORS.register("planet", () -> PlanetChunkGenerator.CODEC);
        BIOME_SOURCES.register("planet", () -> PlanetBiomeSource.CODEC);
    }

    private ModPlanets() {
    }

    public static void register(IEventBus modEventBus) {
        CHUNK_GENERATORS.register(modEventBus);
        BIOME_SOURCES.register(modEventBus);
        NeoForge.EVENT_BUS.register(PlanetLevels.class);
        NeoForge.EVENT_BUS.register(PlanetPreloader.class);
        NeoForge.EVENT_BUS.register(PlanetCommand.class);
    }
}

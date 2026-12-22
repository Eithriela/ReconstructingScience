package com.eithriela.reconstructingscience.space;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.space.asteroid.AsteroidField;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registers the space dimension's pieces: the celestial body registry, the chunk generator and the event handlers. */
public final class ModSpace {
    /** Datapack registry of celestial bodies. Synced to clients, which need it to apply gravity to the local player. */
    public static final ResourceKey<Registry<CelestialBody>> CELESTIAL_BODY =
            ResourceKey.createRegistryKey(ReconstructingScience.id("celestial_body"));

    /**
     * Dimension types tagged with this are space: no vanilla gravity, no drag on floating entities, no void death, and
     * the gravity of the dimension's celestial bodies. A third-party star system in its own dimension adds its
     * dimension type to this tag.
     */
    public static final TagKey<DimensionType> SPACE_TAG =
            TagKey.create(Registries.DIMENSION_TYPE, ReconstructingScience.id("space"));

    /**
     * Create: Ore Excavation veins whose biome whitelist is exactly this biome tag are the only ones that generate in
     * space dimensions (see {@code compat.oreexcavation.VeinRecipeMixin}). The tag holds the space biome.
     */
    public static final TagKey<Biome> SPACE_ORE_VEINS =
            TagKey.create(Registries.BIOME, ReconstructingScience.id("space_ore_veins"));

    /** The space dimension shipped with the mod. */
    public static final ResourceKey<Level> SPACE = ResourceKey.create(Registries.DIMENSION, ReconstructingScience.id("space"));

    private static final DeferredRegister<MapCodec<? extends ChunkGenerator>> CHUNK_GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, ReconstructingScience.MODID);

    public static final DeferredHolder<MapCodec<? extends ChunkGenerator>, MapCodec<SpaceChunkGenerator>> SPACE_GENERATOR =
            CHUNK_GENERATORS.register("space", () -> SpaceChunkGenerator.CODEC);

    private ModSpace() {
    }

    public static void register(IEventBus modEventBus) {
        CHUNK_GENERATORS.register(modEventBus);
        modEventBus.addListener(ModSpace::registerDatapackRegistries);
        modEventBus.addListener(SpaceChunkLoader::registerTicketController);

        NeoForge.EVENT_BUS.register(SubLevelGravity.class);
        NeoForge.EVENT_BUS.register(EntityGravity.class);
        NeoForge.EVENT_BUS.register(SpaceTransfers.class);
        NeoForge.EVENT_BUS.register(WarpDrive.class);
        NeoForge.EVENT_BUS.register(SpaceChunkLoader.class);
        NeoForge.EVENT_BUS.register(AsteroidField.class);
    }

    private static void registerDatapackRegistries(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(CELESTIAL_BODY, CelestialBody.CODEC, CelestialBody.CODEC);
    }

    /** Whether {@code level} is a space dimension (its dimension type is in {@link #SPACE_TAG}). */
    public static boolean isSpace(Level level) {
        return level.dimensionTypeRegistration().is(SPACE_TAG);
    }
}

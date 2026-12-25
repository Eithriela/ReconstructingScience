package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.mixin.MinecraftServerAccessor;
import com.eithriela.reconstructingscience.mixin.SubLevelTrackingSystemAccessor;
import com.eithriela.reconstructingscience.space.CelestialBody;
import com.eithriela.reconstructingscience.space.ModSpace;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.Util;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.BorderChangeListener;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.ForcedChunkManager;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Creates the dimensions of planets while the server runs. There are far too many planets to have all their dimensions
 * from the start, as datapack dimensions do, so each one is created when something first needs it: a ship on its way
 * down ({@link PlanetPreloader}), a player who logs in there, or a command. The slow part, deciding what the planet is
 * like ({@link PlanetProfile}), runs on another thread.
 *
 * <p>A planet's chunks are saved like those of any other dimension. The dimension itself is not: next time it is
 * created again from the planet's JSON file, with the same result.
 */
public final class PlanetLevels {
    /** What is known while a server runs. */
    private record State(MinecraftServer server, RegistryAccess registries, PlanetBlocks blocks, long worldSeed,
                         Map<ResourceKey<Level>, ResourceKey<CelestialBody>> planets,
                         Map<ResourceKey<Level>, CompletableFuture<PlanetProfile>> profiles) {
    }

    @Nullable
    private static volatile State state;
    /** The dimension being created, to keep event handlers that ask for it from creating it again. */
    @Nullable
    private static ResourceKey<Level> creating;

    private PlanetLevels() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        MinecraftServer server = event.getServer();
        Registry<CelestialBody> bodies = server.registryAccess().registry(ModSpace.CELESTIAL_BODY).orElse(null);
        if (bodies == null) return;
        Map<ResourceKey<Level>, ResourceKey<CelestialBody>> planets = new HashMap<>();
        bodies.entrySet().forEach(entry -> {
            Optional<CelestialBody.Surface> surface = entry.getValue().surface();
            if (surface.isEmpty() || surface.get().worldgen().isEmpty()) return;
            ResourceKey<CelestialBody> other = planets.putIfAbsent(surface.get().dimension(), entry.getKey());
            if (other != null) {
                ReconstructingScience.LOGGER.error("Planets {} and {} both generate {}; the first one gets it",
                        other.location(), entry.getKey().location(), surface.get().dimension().location());
            }
        });
        state = new State(server, server.registryAccess(), PlanetBlocks.load(server.getResourceManager()),
                server.getWorldData().worldGenOptions().seed(), Map.copyOf(planets), new ConcurrentHashMap<>());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        state = null;
    }

    /** Creates the planets on which something keeps chunks loaded (a chunk loader, {@code /forceload}). */
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        State current = state;
        if (current == null) return;
        MinecraftServer server = event.getServer();
        for (ResourceKey<Level> dimension : current.planets.keySet()) {
            Path file = ((MinecraftServerAccessor) server).reconstructingscience$storageSource()
                    .getDimensionPath(dimension).resolve("data").resolve("chunks.dat");
            if (Files.exists(file) && hasForcedChunks(file)) getOrCreate(server, dimension);
        }
    }

    private static boolean hasForcedChunks(Path file) {
        try {
            CompoundTag data = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompound("data");
            for (String key : data.getAllKeys()) {
                Tag tag = data.get(key);
                if (tag instanceof LongArrayTag array && !array.isEmpty() || tag instanceof ListTag list && !list.isEmpty()) {
                    return true;
                }
            }
        } catch (Exception e) {
            ReconstructingScience.LOGGER.warn("Could not read forced chunks from {}", file, e);
        }
        return false;
    }

    /** Whether {@code dimension} is the surface of a generated planet, created yet or not. */
    public static boolean isPlanet(ResourceKey<Level> dimension) {
        State current = state;
        return current != null && current.planets.containsKey(dimension);
    }

    /** The planet with this dimension, if it is a generated one. */
    @Nullable
    public static ResourceKey<CelestialBody> bodyOf(ResourceKey<Level> dimension) {
        State current = state;
        return current == null ? null : current.planets.get(dimension);
    }

    /** Works out a planet on another thread, once; later calls return the same future. */
    public static CompletableFuture<PlanetProfile> profile(ResourceKey<Level> dimension) {
        State current = state;
        ResourceKey<CelestialBody> body = current == null ? null : current.planets.get(dimension);
        if (body == null) {
            return CompletableFuture.failedFuture(new IllegalArgumentException(dimension.location() + " is not a planet"));
        }
        return current.profiles.computeIfAbsent(dimension, key -> CompletableFuture.supplyAsync(
                () -> PlanetProfile.create(current.registries, current.blocks, current.worldSeed, body),
                Util.backgroundExecutor()).whenComplete((profile, error) -> {
            if (error != null) {
                ReconstructingScience.LOGGER.error("Could not work out planet {}", body.location(), error);
            }
        }));
    }

    /**
     * A planet's dimension, created now if it does not exist yet. Only on the server thread. {@code null} if it is not
     * a planet or could not be created.
     */
    @Nullable
    public static ServerLevel getOrCreate(MinecraftServer server, ResourceKey<Level> dimension) {
        ServerLevel existing = server.forgeGetWorldMap().get(dimension);
        if (existing != null) return existing;
        State current = state;
        if (current == null || current.server != server || !current.planets.containsKey(dimension)
                || dimension.equals(creating) || !server.isSameThread() || server.overworld() == null) {
            return null;
        }
        PlanetProfile profile;
        try {
            profile = profile(dimension).join();
        } catch (RuntimeException e) {
            // Logged when it failed.
            return null;
        }
        creating = dimension;
        try {
            long start = System.nanoTime();
            PlanetLevel level = PlanetLevel.create(server, profile);
            continueShipUpdates(server.overworld(), level);
            server.overworld().getWorldBorder().addListener(
                    new BorderChangeListener.DelegateBorderChangeListener(level.getWorldBorder()));
            server.forgeGetWorldMap().put(dimension, level);
            server.markWorldsDirty();
            NeoForge.EVENT_BUS.post(new LevelEvent.Load(level));
            restoreForcedChunks(level);
            ReconstructingScience.LOGGER.info("Created planet dimension {} ({}) in {} ms", dimension.location(),
                    profile.climate().type().getSerializedName(), (System.nanoTime() - start) / 1_000_000);
            return level;
        } finally {
            creating = null;
        }
    }

    /**
     * Makes {@code level} number its ship movement updates from where the overworld is now, not from 0. Sable counts
     * them per level, one per server tick, so all levels that exist from the start are at the same number, and its
     * client relies on that. The last update that a player's old level sends before they change level is usually handled
     * after the change, in the new level, which then ignores every update with a lower number. On a planet that started
     * at 0, a ship that just landed would stay frozen for the player aboard until the count caught up, which takes as
     * long as the server had been running when the planet was created.
     */
    private static void continueShipUpdates(ServerLevel overworld, ServerLevel level) {
        ServerSubLevelContainer from = SubLevelContainer.getContainer(overworld);
        ServerSubLevelContainer to = SubLevelContainer.getContainer(level);
        if (from == null || to == null) return;
        ((SubLevelTrackingSystemAccessor) to.trackingSystem())
                .reconstructingscience$setInterpolationTick(from.trackingSystem().getInterpolationTick());
    }

    /** As vanilla does for the dimensions that exist when the server starts. */
    private static void restoreForcedChunks(ServerLevel level) {
        ForcedChunksSavedData forced = level.getDataStorage().get(ForcedChunksSavedData.factory(), "chunks");
        if (forced == null) return;
        for (LongIterator iterator = forced.getChunks().iterator(); iterator.hasNext(); ) {
            level.getChunkSource().updateChunkForced(new ChunkPos(iterator.nextLong()), true);
        }
        ForcedChunkManager.reinstatePersistentChunks(level, forced);
    }
}

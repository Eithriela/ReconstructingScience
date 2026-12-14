package com.eithriela.reconstructingscience.space;

import com.eithriela.reconstructingscience.Config;
import com.eithriela.reconstructingscience.ReconstructingScience;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Prepares the chunks around each landable planet in space, so that ships arriving from the surface don't wait for
 * chunks to generate or load.
 *
 * <ul>
 *     <li><b>Pregeneration:</b> every chunk column within {@code radius + space_margin + pregenerateMargin} of the planet's
 *     centre (horizontally) is generated once and saved. Columns span the whole height, so that covers the planet and
 *     the shell above it. Chunks are generated a tile at a time, nearest first, and then allowed to unload, so memory
 *     stays flat. Progress is saved with the world, so an interrupted run carries on at the next start.</li>
 *     <li><b>Kept loaded:</b> the columns within {@code keepLoadedRadius} of the arrival point, where every ship from
 *     the surface appears, stay loaded and ticking for as long as the server runs. Sable only simulates ships in
 *     ticking chunks, so this also keeps ships there moving when nobody is aboard.</li>
 * </ul>
 *
 * <p>Keeping the whole planet loaded isn't practical: a space column is 254 sections tall, and twenty thousand of them
 * fill an 8 GB heap.
 */
public final class SpaceChunkLoader {
    /** Forced, ticking tickets around arrival points. Dropped on world load and added again at server start. */
    private static final TicketController KEEP_LOADED = new TicketController(ReconstructingScience.id("arrival_chunks"),
            (level, helper) -> List.copyOf(helper.getBlockTickets().keySet()).forEach(helper::removeAllTickets));

    /** Holds a chunk loaded while it generates; removed as soon as it is ready. */
    private static final TicketType<ChunkPos> PREGENERATE =
            TicketType.create(ReconstructingScience.MODID + ":pregenerate", Comparator.comparingLong(ChunkPos::toLong));

    /** Side of a pregeneration tile, in chunks. */
    private static final int TILE_SIZE = 16;

    /** Most chunks requested per tick. */
    private static final int MAX_REQUESTS_PER_TICK = 8;

    /** New chunks are only requested while the last {@link #RECENT_TICKS} ticks averaged under this. */
    private static final long TICK_BUDGET_NANOS = 30_000_000L;

    private static final int RECENT_TICKS = 10;

    private static final String SAVED_DATA_NAME = ReconstructingScience.MODID + "_pregeneration";

    private static final List<Job> JOBS = new ArrayList<>();

    private SpaceChunkLoader() {
    }

    public static void registerTicketController(RegisterTicketControllersEvent event) {
        event.register(KEEP_LOADED);
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        JOBS.clear();
        boolean pregenerate = Config.PREGENERATE_PLANET_CHUNKS.getAsBoolean();
        double margin = Config.PREGENERATE_MARGIN.getAsInt();
        double keepLoadedRadius = Config.KEEP_LOADED_RADIUS.getAsInt();
        for (ServerLevel level : event.getServer().getAllLevels()) {
            Registry<CelestialBody> registry = GravityField.registry(level);
            if (!ModSpace.isSpace(level) || registry == null) {
                continue;
            }
            Progress progress = level.getDataStorage().computeIfAbsent(Progress.FACTORY, SAVED_DATA_NAME);
            for (Map.Entry<ResourceKey<CelestialBody>, CelestialBody> entry : registry.entrySet()) {
                CelestialBody body = entry.getValue();
                if (!body.dimension().equals(level.dimension()) || body.surface().isEmpty()) {
                    continue;
                }
                ResourceLocation id = entry.getKey().location();
                Vec3 centre = body.position();
                double arrivalRadius = body.radius() + body.surface().get().spaceMargin();

                if (keepLoadedRadius > 0.0) {
                    Vec3 arrival = centre.add(0.0, arrivalRadius, 0.0);
                    BlockPos owner = BlockPos.containing(arrival);
                    for (long chunk : columnsWithin(arrival, keepLoadedRadius)) {
                        KEEP_LOADED.forceChunk(level, owner, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), true, true);
                    }
                }

                if (pregenerate) {
                    long[][] tiles = tiles(columnsWithin(centre, arrivalRadius + margin));
                    String key = id + "@" + centre.x + "," + centre.z + "/" + tiles.length;
                    int done = progress.done(key);
                    if (done < tiles.length) {
                        Job job = new Job(level, id, tiles, done, progress, key);
                        JOBS.add(job);
                        ReconstructingScience.LOGGER.info("Pregenerating {} chunks around {} in {}{}", job.chunkCount,
                                id, level.dimension().location(), done > 0 ? " (resuming)" : "");
                    }
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        JOBS.clear();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (JOBS.isEmpty()) {
            return;
        }
        Job job = JOBS.getFirst();
        // Generation work lands on the server thread too (chunks becoming ready, saving, unloading). Only start more
        // while recent ticks have time to spare, so the server keeps up even while it pregenerates.
        boolean mayRequest = recentTickNanos(event.getServer()) < TICK_BUDGET_NANOS;
        if (job.tick(mayRequest)) {
            JOBS.removeFirst();
            // Save the progress now rather than at the next autosave, so a crash or kill doesn't redo the work.
            job.level.getDataStorage().save();
            ReconstructingScience.LOGGER.info("Pregenerated the chunks around {} in {} s", job.body,
                    Math.round((System.nanoTime() - job.startedAt) / 1e9));
        }
    }

    /** Average length of the last few server ticks. */
    private static long recentTickNanos(MinecraftServer server) {
        long[] times = server.getTickTimesNanos();
        int tick = server.getTickCount();
        long sum = 0;
        for (int i = 1; i <= RECENT_TICKS; i++) {
            sum += times[Math.floorMod(tick - i, times.length)];
        }
        return sum / RECENT_TICKS;
    }

    /**
     * Generating the chunks around one body, a tile of {@link #TILE_SIZE} x {@link #TILE_SIZE} chunks at a time. A chunk
     * can only finish generating once its neighbours have partly generated, so releasing chunks one by one would load,
     * save and unload the same neighbours over and over. A whole tile is held until all of it is ready, so only the
     * chunks along its edges get loaded twice.
     */
    private static final class Job {
        final ServerLevel level;
        final ResourceLocation body;
        final long[][] tiles;
        final int chunkCount;
        final Progress progress;
        final String key;
        final long startedAt = System.nanoTime();
        int tile;
        int requested;

        Job(ServerLevel level, ResourceLocation body, long[][] tiles, int done, Progress progress, String key) {
            this.level = level;
            this.body = body;
            this.tiles = tiles;
            this.chunkCount = Arrays.stream(tiles).mapToInt(chunks -> chunks.length).sum();
            this.tile = done;
            this.progress = progress;
            this.key = key;
        }

        /** Requests more chunks and releases finished tiles; returns whether every chunk is generated. */
        boolean tick(boolean mayRequest) {
            if (tile == tiles.length) {
                return true;
            }
            ServerChunkCache chunkSource = level.getChunkSource();
            long[] chunks = tiles[tile];
            int requests = mayRequest ? MAX_REQUESTS_PER_TICK : 0;
            for (int i = 0; i < requests && requested < chunks.length; i++, requested++) {
                ChunkPos pos = new ChunkPos(chunks[requested]);
                chunkSource.addRegionTicket(PREGENERATE, pos, 0, pos);
            }
            if (requested < chunks.length) {
                return false;
            }
            for (long chunk : chunks) {
                if (!level.hasChunk(ChunkPos.getX(chunk), ChunkPos.getZ(chunk))) {
                    return false;
                }
            }
            for (long chunk : chunks) {
                ChunkPos pos = new ChunkPos(chunk);
                chunkSource.removeRegionTicket(PREGENERATE, pos, 0, pos);
            }
            tile++;
            requested = 0;
            progress.setDone(key, tile);
            if (tile % 10 == 0 && tile < tiles.length) {
                ReconstructingScience.LOGGER.info("Pregenerating around {}: {}%", body, tile * 100 / tiles.length);
            }
            return tile == tiles.length;
        }
    }

    /** How far pregeneration got around each body, saved with the space dimension. */
    private static final class Progress extends SavedData {
        static final SavedData.Factory<Progress> FACTORY = new SavedData.Factory<>(Progress::new, Progress::load);

        private final CompoundTag done = new CompoundTag();

        /** Tiles generated so far for {@code key}, which names the body, its position and the tile count. */
        int done(String key) {
            return done.getInt(key);
        }

        void setDone(String key, int count) {
            if (done.getInt(key) != count) {
                done.putInt(key, count);
                setDirty();
            }
        }

        private static Progress load(CompoundTag tag, HolderLookup.Provider registries) {
            Progress progress = new Progress();
            progress.done.merge(tag.getCompound("done"));
            return progress;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.put("done", done.copy());
            return tag;
        }
    }

    /** The chunks of {@code chunks}, grouped into tiles of {@link #TILE_SIZE} x {@link #TILE_SIZE}, nearest first. */
    private static long[][] tiles(long[] chunks) {
        Map<Long, LongArrayList> tiles = new LinkedHashMap<>();
        for (long chunk : chunks) {
            long tile = ChunkPos.asLong(Math.floorDiv(ChunkPos.getX(chunk), TILE_SIZE), Math.floorDiv(ChunkPos.getZ(chunk), TILE_SIZE));
            tiles.computeIfAbsent(tile, key -> new LongArrayList()).add(chunk);
        }
        // chunks is sorted nearest first, so the tiles are in the order of their nearest chunk.
        return tiles.values().stream().map(LongArrayList::toLongArray).toArray(long[][]::new);
    }

    /** Chunk columns that come within {@code radius} of {@code centre} horizontally, nearest first. */
    private static long[] columnsWithin(Vec3 centre, double radius) {
        int minX = Math.floorDiv((int) Math.floor(centre.x - radius), 16);
        int maxX = Math.floorDiv((int) Math.floor(centre.x + radius), 16);
        int minZ = Math.floorDiv((int) Math.floor(centre.z - radius), 16);
        int maxZ = Math.floorDiv((int) Math.floor(centre.z + radius), 16);
        LongArrayList chunks = new LongArrayList();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (distanceSquared(centre, x, z) <= radius * radius) {
                    chunks.add(ChunkPos.asLong(x, z));
                }
            }
        }
        chunks.sort((a, b) -> Double.compare(
                distanceSquared(centre, ChunkPos.getX(a), ChunkPos.getZ(a)),
                distanceSquared(centre, ChunkPos.getX(b), ChunkPos.getZ(b))));
        return chunks.toLongArray();
    }

    /** Horizontal distance squared from {@code centre} to the nearest point of chunk column {@code (x, z)}. */
    private static double distanceSquared(Vec3 centre, int chunkX, int chunkZ) {
        double dx = Math.max(0.0, Math.max(chunkX * 16 - centre.x, centre.x - (chunkX * 16 + 16)));
        double dz = Math.max(0.0, Math.max(chunkZ * 16 - centre.z, centre.z - (chunkZ * 16 + 16)));
        return dx * dx + dz * dz;
    }
}

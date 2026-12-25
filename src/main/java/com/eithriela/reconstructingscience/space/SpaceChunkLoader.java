package com.eithriela.reconstructingscience.space;

import com.eithriela.reconstructingscience.Config;
import com.eithriela.reconstructingscience.ReconstructingScience;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.List;

/**
 * Keeps the chunk columns within {@code keepLoadedRadius} of the arrival point of each planet with a datapack dimension, where every ship
 * from the surface appears, loaded and ticking for as long as the server runs. Arriving ships then never wait for
 * chunks, and since Sable only simulates ships in ticking chunks, ships there keep moving when nobody is aboard.
 */
public final class SpaceChunkLoader {
    /** Forced, ticking tickets around arrival points. Dropped on world load and added again at server start. */
    private static final TicketController KEEP_LOADED = new TicketController(ReconstructingScience.id("arrival_chunks"),
            (level, helper) -> List.copyOf(helper.getBlockTickets().keySet()).forEach(helper::removeAllTickets));

    private SpaceChunkLoader() {
    }

    public static void registerTicketController(RegisterTicketControllersEvent event) {
        event.register(KEEP_LOADED);
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        double keepLoadedRadius = Config.KEEP_LOADED_RADIUS.getAsInt();
        if (keepLoadedRadius <= 0.0) {
            return;
        }
        for (ServerLevel level : event.getServer().getAllLevels()) {
            Registry<CelestialBody> registry = GravityField.registry(level);
            if (!ModSpace.isSpace(level) || registry == null) {
                continue;
            }
            for (CelestialBody body : registry) {
                if (!body.dimension().equals(level.dimension()) || body.surface().isEmpty()) {
                    continue;
                }
                // There are hundreds of generated planets, and their space chunks would take many gigabytes. Theirs
                // are loaded when a ship climbs towards space (planet.PlanetPreloader).
                if (body.surface().get().worldgen().isPresent()) {
                    continue;
                }
                Vec3 arrival = body.position().add(0.0, body.radius() + body.surface().get().spaceMargin(), 0.0);
                BlockPos owner = BlockPos.containing(arrival);
                int minX = Math.floorDiv((int) Math.floor(arrival.x - keepLoadedRadius), 16);
                int maxX = Math.floorDiv((int) Math.floor(arrival.x + keepLoadedRadius), 16);
                int minZ = Math.floorDiv((int) Math.floor(arrival.z - keepLoadedRadius), 16);
                int maxZ = Math.floorDiv((int) Math.floor(arrival.z + keepLoadedRadius), 16);
                for (int x = minX; x <= maxX; x++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        if (distanceSquared(arrival, x, z) <= keepLoadedRadius * keepLoadedRadius) {
                            KEEP_LOADED.forceChunk(level, owner, x, z, true, true);
                        }
                    }
                }
            }
        }
    }

    /** Horizontal distance squared from {@code centre} to the nearest point of chunk column {@code (x, z)}. */
    private static double distanceSquared(Vec3 centre, int chunkX, int chunkZ) {
        double dx = Math.max(0.0, Math.max(chunkX * 16 - centre.x, centre.x - (chunkX * 16 + 16)));
        double dz = Math.max(0.0, Math.max(chunkZ * 16 - centre.z, centre.z - (chunkZ * 16 + 16)));
        return dx * dx + dz * dz;
    }
}

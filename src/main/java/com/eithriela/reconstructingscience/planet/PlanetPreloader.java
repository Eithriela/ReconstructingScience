package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.Config;
import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.space.CelestialBody;
import com.eithriela.reconstructingscience.space.GravityField;
import com.eithriela.reconstructingscience.space.ModSpace;
import com.eithriela.reconstructingscience.space.SpaceTransfers;
import com.eithriela.reconstructingscience.space.SubLevelTransfer;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.Registry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Gets planets ready before anyone reaches them, so a landing never waits for them:
 * <ol>
 *     <li>as soon as someone is in a star system (or on the way there), what its planets are like is worked out on
 *     other threads;</li>
 *     <li>when a ship or player is about to reach a planet, its dimension is created and the chunks around the place
 *     they will arrive at are generated;</li>
 *     <li>when one is about to leave a planet, the chunks they will arrive at in space are loaded.</li>
 * </ol>
 */
public final class PlanetPreloader {
    private static final int INTERVAL_TICKS = 10;
    /** How long before an arrival its chunks start to load, in seconds. */
    private static final double LEAD_SECONDS = 30.0;
    /** Within this many blocks of the crossing, chunks load whatever the speed. */
    private static final double CLOSE = 100.0;
    private static final TicketType<ChunkPos> TICKET = TicketType.create(ReconstructingScience.MODID + ":planet_preload",
            Comparator.comparingLong(ChunkPos::toLong), 100);

    /** A ship, or a player on their own, that may be about to cross. */
    private record Traveller(Vec3 position, Vec3 velocity, double size, @Nullable CompoundTag data) {
    }

    private PlanetPreloader() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % INTERVAL_TICKS != 0) return;
        List<ServerLevel> levels = new ArrayList<>();
        server.getAllLevels().forEach(levels::add);
        for (ServerLevel level : levels) {
            if (ModSpace.isSpace(level)) {
                if (!level.players().isEmpty()) prepareSystem(level);
                for (Traveller traveller : travellers(level)) approach(server, level, traveller);
            } else if (PlanetLevels.isPlanet(level.dimension())) {
                for (Traveller traveller : travellers(level)) depart(server, level, traveller);
            }
        }
    }

    /** Works out the planets of a star system on other threads. Each is only done once. */
    public static void prepareSystem(ServerLevel space) {
        for (CelestialBody body : GravityField.bodiesIn(space)) {
            body.surface().filter(surface -> surface.worldgen().isPresent())
                    .ifPresent(surface -> PlanetLevels.profile(surface.dimension()));
        }
    }

    private static List<Traveller> travellers(ServerLevel level) {
        List<Traveller> result = new ArrayList<>();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container != null) {
            for (ServerSubLevel ship : container.getAllSubLevels()) {
                if (ship.isRemoved() || ship.getSelfMassTracker().isInvalid()) continue;
                Vector3d centre = SubLevelTransfer.centreOfMass(ship);
                RigidBodyHandle handle = RigidBodyHandle.of(ship);
                Vector3d velocity = handle == null ? new Vector3d() : handle.getLinearVelocity(new Vector3d());
                BoundingBox3d bounds = new BoundingBox3d(ship.boundingBox());
                double size = Math.max(bounds.maxX - bounds.minX, bounds.maxZ - bounds.minZ) / 2.0;
                result.add(new Traveller(new Vec3(centre.x, centre.y, centre.z), new Vec3(velocity.x, velocity.y, velocity.z),
                        size, ship.getUserDataTag()));
            }
        }
        for (ServerPlayer player : level.players()) {
            if (SpaceTransfers.isOnOwn(player)) {
                result.add(new Traveller(player.position(), player.getKnownMovement().scale(20.0), 0.0, player.getPersistentData()));
            }
        }
        return result;
    }

    /** In space: whether the traveller will soon reach a planet, and if so, gets that place on the planet ready. */
    private static void approach(MinecraftServer server, ServerLevel space, Traveller traveller) {
        for (CelestialBody body : GravityField.bodiesIn(space)) {
            CelestialBody.Surface surface = body.surface().orElse(null);
            if (surface == null || surface.worldgen().isEmpty()) continue;
            Vec3 offset = traveller.position.subtract(body.position());
            double edge = body.radius() + surface.landingMargin();
            double distance = offset.length() - edge;
            double closing = -traveller.velocity.dot(offset.normalize());
            if (distance > CLOSE && (closing < 0.5 || distance / closing > LEAD_SECONDS)) continue;
            // Never wait for the planet here: it is looked at again in half a second.
            CompletableFuture<PlanetProfile> profile = PlanetLevels.profile(surface.dimension());
            if (!profile.isDone() || profile.isCompletedExceptionally()) return;
            ServerLevel planet = PlanetLevels.getOrCreate(server, surface.dimension());
            if (planet == null) return;
            Vec3 entry = entryPoint(offset, traveller.velocity, edge);
            double[] site = SpaceTransfers.arrivalSite(traveller.data, planet);
            load(planet, site[0] + entry.x, site[1] + entry.z,
                    Math.max(Config.PLANET_PRELOAD_RADIUS.get(), (int) Math.ceil(traveller.size / 16.0) + 2));
            return;
        }
    }

    /** Where, relative to a body's centre, something at {@code offset} moving at {@code velocity} enters its edge. */
    private static Vec3 entryPoint(Vec3 offset, Vec3 velocity, double edge) {
        double speed = velocity.lengthSqr();
        if (speed > 1.0) {
            double b = offset.dot(velocity);
            double discriminant = b * b - speed * (offset.lengthSqr() - edge * edge);
            if (discriminant >= 0.0 && b < 0.0) {
                return offset.add(velocity.scale(Math.max(0.0, (-b - Math.sqrt(discriminant)) / speed)));
            }
        }
        return offset.normalize().scale(edge);
    }

    /** On a planet: loads the arrival point in space for a traveller who is about to leave. */
    private static void depart(MinecraftServer server, ServerLevel planet, Traveller traveller) {
        ResourceKey<CelestialBody> key = PlanetLevels.bodyOf(planet.dimension());
        Registry<CelestialBody> bodies = server.registryAccess().registryOrThrow(ModSpace.CELESTIAL_BODY);
        CelestialBody body = key == null ? null : bodies.get(key);
        if (body == null || body.surface().isEmpty()) return;
        double left = body.surface().get().exitHeight() - traveller.position.y;
        if (left > CLOSE && (traveller.velocity.y < 0.5 || left / traveller.velocity.y > LEAD_SECONDS / 3.0)) return;
        ResourceKey<Level> dimension = body.dimension();
        ServerLevel space = server.getLevel(dimension);
        if (space != null) {
            load(space, body.position().x, body.position().z, (int) Math.ceil(traveller.size / 16.0) + 2);
        }
    }

    private static void load(ServerLevel level, double x, double z, int radius) {
        ChunkPos chunk = new ChunkPos((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
        level.getChunkSource().addRegionTicket(TICKET, chunk, Math.min(radius, 24), chunk);
    }
}

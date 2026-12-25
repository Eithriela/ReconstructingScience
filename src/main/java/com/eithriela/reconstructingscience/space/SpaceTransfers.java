package com.eithriela.reconstructingscience.space;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.network.SpaceCrossingPayload;
import com.eithriela.reconstructingscience.planet.PlanetLevel;
import com.eithriela.reconstructingscience.planet.PlanetProfile;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Moves ships and players between a planet's surface dimension and space.
 *
 * <ul>
 *     <li><b>Launch:</b> above {@code exit_height} in a surface dimension (the Overworld: y 2000), a ship moves to
 *     space with its centre of mass {@code radius + space_margin} blocks above the body's centre (on its +y side), so
 *     "up" stays up and velocity carries over unchanged.</li>
 *     <li><b>Landing:</b> closer than {@code radius + space_margin} to a body's centre in space, a ship moves to the
 *     surface dimension at {@code entry_height} (y 1800). Its x/z is where it launched from, offset by how far it is
 *     from the body's centre along x and z, so a ship that goes straight up and straight down lands where it left.</li>
 * </ul>
 * The surfaces of generated planets work the same, with their own heights. Their dimensions do not exist until someone
 * comes near them: {@code server.getLevel} creates them ({@link com.eithriela.reconstructingscience.planet.PlanetLevels}).
 *
 * <p>Players who are not on a ship cross the same way. Moves run after all levels have ticked, never during physics.
 */
public final class SpaceTransfers {
    /** Ticks after a move during which the same ship or player is not moved again. */
    private static final int COOLDOWN_TICKS = 20;
    /** User-data key holding the surface position a ship or player launched from. */
    private static final String LAUNCH_SITE = ReconstructingScience.MODID + ":launch_site";

    private static final Map<UUID, Long> cooldowns = new HashMap<>();

    private SpaceTransfers() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        Registry<CelestialBody> registry = server.registryAccess().registry(ModSpace.CELESTIAL_BODY).orElse(null);
        if (registry == null) {
            return;
        }
        long now = server.getTickCount();
        cooldowns.values().removeIf(until -> until <= now);

        List<ServerLevel> levels = new ArrayList<>();
        server.getAllLevels().forEach(levels::add);
        for (ServerLevel level : levels) {
            ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container != null) {
                for (ServerSubLevel ship : List.copyOf(container.getAllSubLevels())) {
                    if (!ship.isRemoved() && !cooldowns.containsKey(ship.getUniqueId())) {
                        checkShip(server, registry, level, ship, now);
                    }
                }
            }
            for (ServerPlayer player : List.copyOf(level.players())) {
                if (!cooldowns.containsKey(player.getUUID()) && isOnOwn(player)) {
                    checkPlayer(server, registry, level, player, now);
                }
            }
        }
    }

    private static void checkShip(MinecraftServer server, Registry<CelestialBody> registry, ServerLevel level,
                                  ServerSubLevel ship, long now) {
        if (ship.getSelfMassTracker().isInvalid()) {
            return;
        }
        Vector3d centre = SubLevelTransfer.centreOfMass(ship);
        Transfer transfer = findTransfer(server, registry, level, centre, ship.getUserDataTag());
        if (transfer == null) {
            return;
        }
        List<ServerSubLevel> moved = SubLevelTransfer.transfer(ship, transfer.target, transfer.destination,
                transfer.launchSite, true);
        for (ServerSubLevel subLevel : moved) {
            cooldowns.put(subLevel.getUniqueId(), now + COOLDOWN_TICKS);
        }
    }

    private static void checkPlayer(MinecraftServer server, Registry<CelestialBody> registry, ServerLevel level,
                                    ServerPlayer player, long now) {
        Vector3d position = new Vector3d(player.getX(), player.getY(), player.getZ());
        CompoundTag playerData = player.getPersistentData();
        Transfer transfer = findTransfer(server, registry, level, position, playerData);
        if (transfer == null) {
            return;
        }
        if (transfer.launchSite != null) {
            playerData.merge(transfer.launchSite);
        }
        Vector3dc destination = transfer.destination;
        PacketDistributor.sendToPlayer(player, new SpaceCrossingPayload(List.of()));
        SubLevelTransfer.moveEntity(player, transfer.target, new Vec3(destination.x(), destination.y(), destination.z()));
        cooldowns.put(player.getUUID(), now + COOLDOWN_TICKS);
    }

    /**
     * Where something at {@code position} in {@code level} should go, or {@code null} if it stays.
     *
     * @param userData the ship's or player's saved data, read for its launch site when landing
     */
    @Nullable
    private static Transfer findTransfer(MinecraftServer server, Registry<CelestialBody> registry, ServerLevel level,
                                         Vector3dc position, @Nullable CompoundTag userData) {
        if (ModSpace.isSpace(level)) {
            for (CelestialBody body : GravityField.bodiesIn(level)) {
                if (body.surface().isEmpty()) {
                    continue;
                }
                CelestialBody.Surface surface = body.surface().get();
                Vec3 centre = body.position();
                if (position.distance(centre.x, centre.y, centre.z) >= body.radius() + surface.landingMargin()) {
                    continue;
                }
                ServerLevel target = server.getLevel(surface.dimension());
                if (target == null) {
                    continue;
                }
                double[] site = arrivalSite(userData, target);
                Vector3d destination = new Vector3d(
                        site[0] + position.x() - centre.x,
                        surface.entryHeight(),
                        site[1] + position.z() - centre.z);
                return new Transfer(target, destination, null);
            }
            return null;
        }

        for (CelestialBody body : registry) {
            if (body.surface().isEmpty() || !body.surface().get().dimension().equals(level.dimension())) {
                continue;
            }
            CelestialBody.Surface surface = body.surface().get();
            ServerLevel space = server.getLevel(body.dimension());
            if (position.y() <= surface.exitHeight() || space == null) {
                return null;
            }
            Vec3 centre = body.position();
            Vector3d destination = new Vector3d(centre.x, centre.y + body.radius() + surface.spaceMargin(), centre.z);
            CompoundTag site = new CompoundTag();
            site.putString("dimension", level.dimension().location().toString());
            site.putDouble("x", position.x());
            site.putDouble("z", position.z());
            CompoundTag launchSite = new CompoundTag();
            launchSite.put(LAUNCH_SITE, site);
            return new Transfer(space, destination, launchSite);
        }
        return null;
    }

    /**
     * The x/z a ship or player launched from, if it launched from {@code target}; else, on a generated planet its
     * landing site, elsewhere the world spawn.
     */
    public static double[] arrivalSite(@Nullable CompoundTag userData, ServerLevel target) {
        if (userData != null && userData.contains(LAUNCH_SITE)) {
            CompoundTag site = userData.getCompound(LAUNCH_SITE);
            ResourceLocation dimension = ResourceLocation.tryParse(site.getString("dimension"));
            if (dimension != null && target.dimension().location().equals(dimension)) {
                return new double[]{site.getDouble("x"), site.getDouble("z")};
            }
        }
        PlanetProfile planet = PlanetLevel.profileOf(target);
        BlockPos spawn = planet != null ? planet.landingSite() : target.getSharedSpawnPos();
        return new double[]{spawn.getX() + 0.5, spawn.getZ() + 0.5};
    }

    /** A player who is neither riding something nor standing on a ship. */
    public static boolean isOnOwn(ServerPlayer player) {
        return !player.isSpectator() && !player.isPassenger() && Sable.HELPER.getTrackingSubLevel(player) == null;
    }

    private record Transfer(ServerLevel target, Vector3dc destination, @Nullable CompoundTag launchSite) {
    }
}

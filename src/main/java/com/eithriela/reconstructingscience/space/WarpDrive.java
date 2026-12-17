package com.eithriela.reconstructingscience.space;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.warp.WarpCoreBlockEntity;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Warps ships between star systems. A star system is a space dimension: every dimension whose type is tagged
 * {@code #reconstructingscience:space}, as its dimension JSON defines it.
 *
 * <p>A Warp Core that receives a redstone signal asks for a warp; warps run after all levels have ticked, never during
 * physics, the same way {@link SpaceTransfers} moves ships. The ship the core is on, every sub-level that loads with
 * it, and everyone aboard (seated players stay seated) move to the destination with {@link SubLevelTransfer}. The
 * ship's centre of mass arrives {@link #ARRIVAL_DISTANCE} blocks above the surface of the destination's star, on the
 * star's +x side. Orientation, velocity and spin are unchanged.
 */
public final class WarpDrive {
    /** How far from the star's surface a warping ship arrives, in blocks. */
    public static final double ARRIVAL_DISTANCE = 2000;
    /** Which side of the star ships arrive on. */
    private static final Vec3 ARRIVAL_DIRECTION = new Vec3(1, 0, 0);
    /** Players this close to the Warp Core, or aboard its ship, are told how a warp went. */
    private static final double MESSAGE_RANGE = 32;

    private static final Set<Request> pending = new LinkedHashSet<>();

    private WarpDrive() {
    }

    /** Every star system a Warp Core can go to, sorted by id. */
    public static List<ResourceLocation> starSystems(MinecraftServer server) {
        List<ResourceLocation> systems = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            if (ModSpace.isSpace(level)) systems.add(level.dimension().location());
        }
        systems.sort(Comparator.comparing(ResourceLocation::toString));
        return systems;
    }

    /** The display name of a star system: {@code dimension.<namespace>.<path>} in the language file, if present. */
    public static Component systemName(ResourceLocation id) {
        String path = id.getPath();
        String fallback = path.isEmpty() ? id.toString()
                : path.substring(0, 1).toUpperCase(Locale.ROOT) + path.substring(1).replace('_', ' ');
        return Component.translatableWithFallback(id.toLanguageKey("dimension"), fallback);
    }

    /** Asks the Warp Core at {@code pos} to warp its ship at the end of this tick. */
    public static void request(ServerLevel level, BlockPos pos) {
        pending.add(new Request(level.dimension(), pos.immutable()));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (pending.isEmpty()) return;
        List<Request> requests = List.copyOf(pending);
        pending.clear();
        for (Request request : requests) {
            ServerLevel level = event.getServer().getLevel(request.dimension());
            if (level != null) warp(level, request.pos());
        }
    }

    private static void warp(ServerLevel level, BlockPos pos) {
        if (!(ThrusterDriver.blockEntityAt(level, pos) instanceof WarpCoreBlockEntity core)) return;
        if (!(Sable.HELPER.getContaining(level, pos) instanceof ServerSubLevel ship) || ship.isRemoved()
                || ship.getSelfMassTracker().isInvalid()) {
            tell(level, pos, Component.translatable("message.reconstructingscience.warp_core.no_ship"));
            return;
        }
        ResourceKey<Level> destination = core.getDestination();
        if (destination == null) {
            tell(level, pos, Component.translatable("message.reconstructingscience.warp_core.no_destination"));
            return;
        }
        Component name = systemName(destination.location());
        if (destination.equals(level.dimension())) {
            tell(level, pos, Component.translatable("message.reconstructingscience.warp_core.already_here", name));
            return;
        }
        ServerLevel target = level.getServer().getLevel(destination);
        if (target == null || !ModSpace.isSpace(target)) {
            tell(level, pos, Component.translatable("message.reconstructingscience.warp_core.unavailable", name));
            return;
        }

        // Find who to tell before the ship leaves, and tell them after they arrived with it.
        List<ServerPlayer> listeners = listeners(level, pos);
        Vector3d arrival = arrivalPoint(target);
        List<ServerSubLevel> moved = SubLevelTransfer.transfer(ship, target, arrival, null);
        Component message = Component.translatable(moved.isEmpty()
                ? "message.reconstructingscience.warp_core.failed"
                : "message.reconstructingscience.warp_core.arrived", name);
        listeners.forEach(player -> player.displayClientMessage(message, true));
        if (!moved.isEmpty()) {
            ReconstructingScience.LOGGER.info("Warped ship {} from {} to {}", ship.getUniqueId(),
                    level.dimension().location(), destination.location());
        }
    }

    /**
     * Where a warping ship's centre of mass arrives in {@code target}: {@link #ARRIVAL_DISTANCE} blocks above the
     * surface of its most massive star. A system without a star is entered next to its origin.
     */
    static Vector3d arrivalPoint(ServerLevel target) {
        CelestialBody star = GravityField.bodiesIn(target).stream()
                .filter(body -> body.kind() == CelestialBody.Kind.STAR)
                .max(Comparator.comparingDouble(CelestialBody::mass))
                .orElse(null);
        Vec3 centre = star == null ? Vec3.ZERO : star.position();
        double distance = (star == null ? 0 : star.radius()) + ARRIVAL_DISTANCE;
        if (star == null) {
            ReconstructingScience.LOGGER.warn("Star system {} has no star; warping to near its origin",
                    target.dimension().location());
        }
        Vec3 point = centre.add(ARRIVAL_DIRECTION.scale(distance));
        return new Vector3d(point.x, point.y, point.z);
    }

    private static void tell(ServerLevel level, BlockPos pos, Component message) {
        listeners(level, pos).forEach(player -> player.displayClientMessage(message, true));
    }

    /** Players near the Warp Core, measured from where its ship really is. */
    private static List<ServerPlayer> listeners(ServerLevel level, BlockPos pos) {
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            double distanceSquared = Sable.HELPER.distanceSquaredWithSubLevels(level, player.getEyePosition(),
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (distanceSquared <= MESSAGE_RANGE * MESSAGE_RANGE) players.add(player);
        }
        return players;
    }

    private record Request(ResourceKey<Level> dimension, BlockPos pos) {
    }
}

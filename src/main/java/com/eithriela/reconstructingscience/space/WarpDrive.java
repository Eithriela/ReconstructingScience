package com.eithriela.reconstructingscience.space;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.control.ControlSeatBlock;
import com.eithriela.reconstructingscience.block.control.ControlSeatBlockEntity;
import com.eithriela.reconstructingscience.block.warp.WarpCoreBlockEntity;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import com.eithriela.reconstructingscience.network.HyperspacePayload;
import com.eithriela.reconstructingscience.planet.PlanetPreloader;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Warps ships between star systems. A star system is a space dimension: every dimension whose type is tagged
 * {@code #reconstructingscience:space}, as its dimension JSON defines it.
 *
 * <p>A Warp Core that receives a redstone signal starts a warp, which takes {@link #ENTER_TICKS} plus
 * {@link #HYPERSPACE_TICKS}. Players aboard see the jump to hyperspace (client: {@code HyperspaceClient}, drawn by the
 * shader pack): for {@link #ENTER_TICKS} the stars stretch into streaks, then the ship is in hyperspace. Meanwhile the
 * chunks where it will arrive load. Then the ship the core is on, every sub-level that loads with it, and everyone
 * aboard (seated players stay seated) move to the destination with {@link SubLevelTransfer}, after all levels have
 * ticked, never during physics, the same way {@link SpaceTransfers} moves ships. The ship's centre of mass arrives
 * {@link #ARRIVAL_DISTANCE} blocks above the surface of the destination's star, on the star's +x side. Orientation,
 * velocity and spin are unchanged.
 *
 * <p>A jump needs fuel in the Warp Core for its distance on the star map, squared ({@link #fuelCost}), so the core's
 * capacity limits how far it can go. The fuel is used up as the ship arrives, so a warp that is called off costs nothing.
 *
 * <p>The jump points the way the ship's Control Seat faced when the warp began ({@link #warpAxis}), the same for
 * everyone aboard and fixed in space, so players can look around it.
 */
public final class WarpDrive {
    /** How far from the star's surface a warping ship arrives, in blocks. */
    public static final double ARRIVAL_DISTANCE = 2000;
    /** How long the stars stretch into streaks before the ship enters hyperspace, in ticks. */
    public static final int ENTER_TICKS = 60;
    /** How long the ship is in hyperspace before it arrives, in ticks. */
    public static final int HYPERSPACE_TICKS = 200;
    /** Which side of the star ships arrive on. */
    private static final Vec3 ARRIVAL_DIRECTION = new Vec3(1, 0, 0);
    /** Players this close to the Warp Core, or aboard its ship, are told how a warp went. */
    private static final double MESSAGE_RANGE = 32;
    /** How often the server checks who is aboard a warping ship, in ticks. */
    private static final int AUDIENCE_INTERVAL = 10;
    /** Keeps the arrival point loaded from the start of hyperspace until a little after the ship arrived. */
    private static final TicketType<ChunkPos> PRELOAD_TICKET = TicketType.create(
            ReconstructingScience.MODID + ":warp_preload", Comparator.comparingLong(ChunkPos::toLong),
            HYPERSPACE_TICKS + 100);
    /** The largest preloaded area, in chunks from the arrival point. */
    private static final int MAX_PRELOAD_RADIUS = 12;

    private static final Set<Request> pending = new LinkedHashSet<>();
    /** Warps under way, by the unique id of the ship. */
    private static final Map<UUID, Warp> warps = new LinkedHashMap<>();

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

    /**
     * Finds a star system by its name in the datapack: its dimension's, as in the star map, or that of one of its stars,
     * each with or without the namespace. If nothing matches exactly, case, underscores, spaces and hyphens are ignored,
     * so {@code proxima_centauri} finds {@code proximacentauri}.
     */
    public static Optional<ResourceLocation> findSystem(MinecraftServer server, String name) {
        Map<ResourceLocation, ResourceLocation> systemsByName = new LinkedHashMap<>();
        List<ResourceLocation> systems = starSystems(server);
        for (ResourceLocation system : systems) systemsByName.put(system, system);
        for (var entry : server.registryAccess().registryOrThrow(ModSpace.CELESTIAL_BODY).entrySet()) {
            ResourceLocation system = entry.getValue().dimension().location();
            if (entry.getValue().kind() == CelestialBody.Kind.STAR && systems.contains(system)) {
                systemsByName.putIfAbsent(entry.getKey().location(), system);
            }
        }
        List<UnaryOperator<String>> comparisons = List.of(UnaryOperator.identity(),
                text -> text.toLowerCase(Locale.ROOT).replaceAll("[_\\s-]", ""));
        for (UnaryOperator<String> form : comparisons) {
            String wanted = form.apply(name);
            for (var entry : systemsByName.entrySet()) {
                ResourceLocation id = entry.getKey();
                if (wanted.equals(form.apply(id.toString())) || wanted.equals(form.apply(id.getPath()))) {
                    return Optional.of(entry.getValue());
                }
            }
        }
        return Optional.empty();
    }

    /** The display name of a star system: {@code dimension.<namespace>.<path>} in the language file, if present. */
    public static Component systemName(ResourceLocation id) {
        String path = id.getPath();
        String fallback = path.isEmpty() ? id.toString()
                : path.substring(0, 1).toUpperCase(Locale.ROOT) + path.substring(1).replace('_', ' ');
        return Component.translatableWithFallback(id.toLanguageKey("dimension"), fallback);
    }

    /**
     * The fuel a jump between two star systems needs: the square of the distance between them on the star map, rounded up.
     * 2 units cost 4 fuel, 3 units cost 9. A jump is never free: one from a planet's surface to its own system costs 1.
     */
    public static int fuelCost(StarMap.Star from, StarMap.Star to) {
        double x = to.x() - from.x();
        double y = to.y() - from.y();
        // Slightly less, so that a rounding error in a whole number does not cost another point.
        return Math.max((int) Math.ceil(x * x + y * y - 1.0e-6), 1);
    }

    /** The fuel a jump from {@code level} needs, or empty if it or the destination is not in a star system on the map. */
    private static OptionalInt fuelCost(ServerLevel level, ResourceKey<Level> destination) {
        ResourceLocation current = ModSpace.starSystemOf(level).map(ResourceKey::location).orElse(null);
        StarMap.Star from = null;
        StarMap.Star to = null;
        for (StarMap.Star star : StarMap.stars(level.getServer())) {
            if (star.system().equals(current)) from = star;
            if (star.system().equals(destination.location())) to = star;
        }
        return from == null || to == null ? OptionalInt.empty() : OptionalInt.of(fuelCost(from, to));
    }

    /** Asks the Warp Core at {@code pos} to start a warp of its ship at the end of this tick. */
    public static void request(ServerLevel level, BlockPos pos) {
        pending.add(new Request(level.dimension(), pos.immutable()));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (!pending.isEmpty()) {
            List<Request> requests = List.copyOf(pending);
            pending.clear();
            for (Request request : requests) {
                ServerLevel level = server.getLevel(request.dimension());
                if (level != null) begin(level, request.pos());
            }
        }
        if (!warps.isEmpty()) {
            // A finished warp removes itself; a warp may also start or end others by moving players.
            for (Warp warp : List.copyOf(warps.values())) {
                if (tick(server, warp)) warps.remove(warp.ship);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        pending.clear();
        warps.clear();
    }

    /** Checks that the Warp Core at {@code pos} can warp its ship, and starts the warp. */
    private static void begin(ServerLevel level, BlockPos pos) {
        if (!(ThrusterDriver.blockEntityAt(level, pos) instanceof WarpCoreBlockEntity core)) return;
        if (!(Sable.HELPER.getContaining(level, pos) instanceof ServerSubLevel ship) || ship.isRemoved()
                || ship.getSelfMassTracker().isInvalid()) {
            tell(level, pos, Component.translatable("message.reconstructingscience.warp_core.no_ship"));
            return;
        }
        if (warps.containsKey(ship.getUniqueId())) {
            // Already on its way; a second pulse changes nothing.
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
        OptionalInt cost = fuelCost(level, destination);
        if (cost.isEmpty()) {
            tell(level, pos, Component.translatable("message.reconstructingscience.warp_core.unavailable", name));
            return;
        }
        if (cost.getAsInt() > core.getFuelCapacity()) {
            tell(level, pos, Component.translatable("message.reconstructingscience.warp_core.out_of_range", name,
                    cost.getAsInt(), core.getFuelCapacity()));
            return;
        }
        if (core.getFuel() < cost.getAsInt()) {
            tell(level, pos, notEnoughFuel(core, cost.getAsInt()));
            return;
        }

        Warp warp = new Warp(level.dimension(), pos.immutable(), ship.getUniqueId(), destination,
                cost.getAsInt(), warpAxis(level, ship, pos));
        warps.put(warp.ship, warp);
        warp.updateAudience(ship);
        ReconstructingScience.LOGGER.info("Ship {} is warping from {} to {}", ship.getUniqueId(),
                level.dimension().location(), destination.location());
    }

    /** Advances a warp by one tick. Returns true when it is over, one way or the other. */
    private static boolean tick(MinecraftServer server, Warp warp) {
        ServerLevel level = server.getLevel(warp.dimension);
        ServerSubLevel ship = level == null ? null : findShip(level, warp.ship);
        if (ship == null || ship.isRemoved() || ship.getSelfMassTracker().isInvalid()) {
            // The ship broke up, was disassembled or left the dimension some other way.
            warp.abort(server);
            return true;
        }
        if (!(ThrusterDriver.blockEntityAt(level, warp.core) instanceof WarpCoreBlockEntity core)) {
            // Its Warp Core was removed.
            tellNear(level, warp.core, ship, Component.translatable("message.reconstructingscience.warp_core.interrupted"));
            warp.abort(server);
            return true;
        }

        warp.age++;
        if (warp.age % AUDIENCE_INTERVAL == 0) warp.updateAudience(ship);
        ServerLevel target = server.getLevel(warp.destination);
        if (warp.age == ENTER_TICKS && target != null) preloadArrival(target, ship);
        if (warp.age < ENTER_TICKS + HYPERSPACE_TICKS) return false;

        arrive(level, ship, core, warp, target);
        return true;
    }

    private static Component notEnoughFuel(WarpCoreBlockEntity core, int cost) {
        return Component.translatable("message.reconstructingscience.warp_core.no_fuel", core.getFuel(), cost);
    }

    /** The end of a warp: the ship moves to its destination. Only a jump that gets this far uses fuel. */
    private static void arrive(ServerLevel level, ServerSubLevel ship, WarpCoreBlockEntity core, Warp warp,
                               @Nullable ServerLevel target) {
        Component name = systemName(warp.destination.location());
        List<ServerPlayer> listeners = listeners(level, warp.core);
        if (target == null || !ModSpace.isSpace(target)) {
            listeners.forEach(player -> player.displayClientMessage(
                    Component.translatable("message.reconstructingscience.warp_core.unavailable", name), true));
            warp.abort(level.getServer());
            return;
        }
        if (core.getFuel() < warp.fuelCost) {
            // Only if the core was replaced during the jump: nothing else takes fuel out.
            tellNear(level, warp.core, ship, notEnoughFuel(core, warp.fuelCost));
            warp.abort(level.getServer());
            return;
        }

        // Find who goes and who is told before the ship leaves, and tell them after they arrived with it.
        List<ServerPlayer> aboard = SubLevelTransfer.playersAboard(ship);
        List<UUID> shipIds = shipIds(ship);
        // Before the transfer, which saves the ship's blocks and loads them again at the destination.
        core.addFuel(-warp.fuelCost);
        List<ServerSubLevel> moved = SubLevelTransfer.transfer(ship, target, arrivalPoint(target), null);
        Component message = Component.translatable(moved.isEmpty()
                ? "message.reconstructingscience.warp_core.failed"
                : "message.reconstructingscience.warp_core.arrived", name);
        listeners.forEach(player -> player.displayClientMessage(message, true));
        if (moved.isEmpty()) {
            core.addFuel(warp.fuelCost);
            warp.abort(level.getServer());
            return;
        }
        ReconstructingScience.LOGGER.info("Warped ship {} from {} to {}", ship.getUniqueId(),
                level.dimension().location(), warp.destination.location());
        for (ServerPlayer player : aboard) {
            PacketDistributor.sendToPlayer(player, HyperspacePayload.arrived(shipIds));
            warp.audience.remove(player.getUUID());
        }
        // Anyone who was watching but did not come along leaves hyperspace where they are.
        warp.abort(level.getServer());
    }

    /**
     * Starts loading the chunks where the ship will arrive, so that it can appear there without waiting for them. The
     * ticket covers the ship's whole chain around the arrival point, whichever way it turns on the way.
     */
    private static void preloadArrival(ServerLevel target, ServerSubLevel ship) {
        Vector3d arrival = arrivalPoint(target);
        Vector3d centre = SubLevelTransfer.centreOfMass(ship);
        double radius = 0;
        for (ServerSubLevel subLevel : SubLevelTransfer.chain(ship)) {
            BoundingBox3dc bounds = subLevel.boundingBox();
            for (int corner = 0; corner < 8; corner++) {
                double x = (corner & 1) == 0 ? bounds.minX() : bounds.maxX();
                double y = (corner & 2) == 0 ? bounds.minY() : bounds.maxY();
                double z = (corner & 4) == 0 ? bounds.minZ() : bounds.maxZ();
                radius = Math.max(radius, centre.distance(x, y, z));
            }
        }
        int chunks = Math.min(MAX_PRELOAD_RADIUS, (int) Math.ceil(radius / 16.0) + 1);
        ChunkPos chunk = new ChunkPos((int) Math.floor(arrival.x) >> 4, (int) Math.floor(arrival.z) >> 4);
        target.getChunkSource().addRegionTicket(PRELOAD_TICKET, chunk, chunks, chunk);
        PlanetPreloader.prepareSystem(target);
        ReconstructingScience.LOGGER.debug("Preloading {} chunks around {} in {} for ship {}", chunks, chunk,
                target.dimension().location(), ship.getUniqueId());
    }

    /**
     * Where a warping ship's centre of mass arrives in {@code target}: {@link #ARRIVAL_DISTANCE} blocks above the
     * surface of its most massive star. A system without a star is entered next to its origin.
     */
    static Vector3d arrivalPoint(ServerLevel target) {
        CelestialBody star = GravityField.mainStar(GravityField.bodiesIn(target)).orElse(null);
        Vec3 centre = star == null ? Vec3.ZERO : star.position();
        double distance = (star == null ? 0 : star.radius()) + ARRIVAL_DISTANCE;
        if (star == null) {
            ReconstructingScience.LOGGER.warn("Star system {} has no star; warping to near its origin",
                    target.dimension().location());
        }
        Vec3 point = centre.add(ARRIVAL_DIRECTION.scale(distance));
        return new Vector3d(point.x, point.y, point.z);
    }

    /**
     * The direction a warp heads in the world, fixed when it begins: the forward direction of the ship's Control Seat.
     * With several, a seat bound to a Control Terminal wins, then the one nearest the Warp Core. On a ship without one,
     * the way the player aboard nearest the core looks.
     */
    private static Vector3f warpAxis(ServerLevel level, ServerSubLevel ship, BlockPos core) {
        ControlSeatBlockEntity seat = null;
        for (ControlSeatBlockEntity candidate : controlSeats(level, ship)) {
            if (seat == null || betterSeat(candidate, seat, core)) seat = candidate;
        }
        if (seat != null) {
            Direction facing = seat.getBlockState().getValue(ControlSeatBlock.FACING);
            Vector3d forward = new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ());
            SubLevel seatShip = Sable.HELPER.getContaining(level, seat.getBlockPos());
            if (seatShip != null) new Quaterniond(seatShip.logicalPose().orientation()).transform(forward);
            return new Vector3f((float) forward.x, (float) forward.y, (float) forward.z).normalize();
        }
        Vec3 centre = Vec3.atCenterOf(core);
        Vec3 look = SubLevelTransfer.playersAboard(ship).stream()
                .min(Comparator.comparingDouble(player -> Sable.HELPER.distanceSquaredWithSubLevels(level,
                        player.getEyePosition(), centre.x, centre.y, centre.z)))
                .map(ServerPlayer::getLookAngle)
                .orElse(ARRIVAL_DIRECTION);
        return new Vector3f((float) look.x, (float) look.y, (float) look.z).normalize();
    }

    /** Whether Control Seat {@code a} sets a warp's direction rather than {@code b}. */
    private static boolean betterSeat(ControlSeatBlockEntity a, ControlSeatBlockEntity b, BlockPos core) {
        boolean aBound = a.getTerminal() != null;
        if (aBound != (b.getTerminal() != null)) return aBound;
        return a.getBlockPos().distSqr(core) < b.getBlockPos().distSqr(core);
    }

    /** The Control Seats on every sub-level of the ship, from the block entities in its plots' chunks. */
    private static List<ControlSeatBlockEntity> controlSeats(ServerLevel level, ServerSubLevel ship) {
        List<ControlSeatBlockEntity> seats = new ArrayList<>();
        for (ServerSubLevel subLevel : SubLevelTransfer.chain(ship)) {
            BoundingBox3ic plot = subLevel.getPlot().getBoundingBox();
            if (plot == null) continue;
            for (int chunkX = plot.minX() >> 4; chunkX <= plot.maxX() >> 4; chunkX++) {
                for (int chunkZ = plot.minZ() >> 4; chunkZ <= plot.maxZ() >> 4; chunkZ++) {
                    LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                    if (chunk == null) continue;
                    for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                        if (blockEntity instanceof ControlSeatBlockEntity seat && !seat.isRemoved()
                                && seat.getBlockState().hasProperty(ControlSeatBlock.FACING)) {
                            seats.add(seat);
                        }
                    }
                }
            }
        }
        return seats;
    }

    @Nullable
    private static ServerSubLevel findShip(ServerLevel level, UUID id) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        return container != null && container.getSubLevel(id) instanceof ServerSubLevel ship ? ship : null;
    }

    private static List<UUID> shipIds(ServerSubLevel ship) {
        return SubLevelTransfer.chain(ship).stream().map(SubLevel::getUniqueId).toList();
    }

    private static void tell(ServerLevel level, BlockPos pos, Component message) {
        listeners(level, pos).forEach(player -> player.displayClientMessage(message, true));
    }

    /** Tells the players near the Warp Core and everyone aboard its ship. */
    private static void tellNear(ServerLevel level, BlockPos pos, ServerSubLevel ship, Component message) {
        Set<ServerPlayer> players = new LinkedHashSet<>(listeners(level, pos));
        players.addAll(SubLevelTransfer.playersAboard(ship));
        players.forEach(player -> player.displayClientMessage(message, true));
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

    /** A warp under way. */
    private static final class Warp {
        private final ResourceKey<Level> dimension;
        /** Position of the Warp Core, in its ship's plot. */
        private final BlockPos core;
        private final UUID ship;
        private final ResourceKey<Level> destination;
        /** Set when the warp begins, and taken from the Warp Core as the ship arrives. */
        private final int fuelCost;
        /** The direction the jump heads in the world: see {@link #warpAxis}. */
        private final Vector3f axis;
        /** Players who are being shown the jump. */
        private final Set<UUID> audience = new HashSet<>();
        /** Ticks since the warp began. */
        private int age;

        private Warp(ResourceKey<Level> dimension, BlockPos core, UUID ship, ResourceKey<Level> destination,
                     int fuelCost, Vector3f axis) {
            this.dimension = dimension;
            this.core = core;
            this.ship = ship;
            this.destination = destination;
            this.fuelCost = fuelCost;
            this.axis = axis;
        }

        /** Shows the jump to players who came aboard, and ends it for those who left. */
        private void updateAudience(ServerSubLevel ship) {
            MinecraftServer server = ship.getLevel().getServer();
            Set<UUID> aboard = new HashSet<>();
            List<UUID> shipIds = null;
            for (ServerPlayer player : SubLevelTransfer.playersAboard(ship)) {
                aboard.add(player.getUUID());
                if (audience.add(player.getUUID())) {
                    if (shipIds == null) shipIds = shipIds(ship);
                    PacketDistributor.sendToPlayer(player, HyperspacePayload.start(age, shipIds, axis, destination));
                }
            }
            audience.removeIf(id -> {
                if (aboard.contains(id)) return false;
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) PacketDistributor.sendToPlayer(player, HyperspacePayload.abort());
                return true;
            });
        }

        /** Everyone still watching leaves hyperspace where they are. */
        private void abort(MinecraftServer server) {
            for (UUID id : audience) {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) PacketDistributor.sendToPlayer(player, HyperspacePayload.abort());
            }
            audience.clear();
        }
    }
}

package com.eithriela.reconstructingscience.space;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.mixin.SubLevelTrackingSystemAccessor;
import com.eithriela.reconstructingscience.network.SpaceCrossingPayload;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundStopTrackingSubLevelPacket;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelData;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelSerializer;
import dev.ryanhcode.sable.util.SableNBTUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2i;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Moves a Sable sub-level (a ship), everything connected to it, and everyone aboard to another dimension.
 *
 * <p>Sable has no cross-dimension move, but it does unload ships to NBT and load them back when chunks unload and
 * load. This reuses that path: each ship in the chain is serialized with {@link SubLevelSerializer#toData}, the NBT is
 * adjusted for the new dimension, and {@link SubLevelSerializer#fullyLoad} builds it in the target level. Blocks, block
 * entities (inventories, Create kinetics, controls), scheduled ticks and lighting travel as they do through a save and
 * load. Velocity and spin are carried over exactly.
 *
 * <p>Order matters, so that nothing is kicked off the ship or left behind:
 * <ol>
 *     <li>serialize the chain and collect the entities on it;</li>
 *     <li>load the chain in the target level;</li>
 *     <li>move entities: those stored in the ship's plot (seats, mobs), then those standing on it, then seated
 *         players, who are put back in their seats;</li>
 *     <li>remove the originals from the source level;</li>
 *     <li>send the arrived chain to the players near it at once, instead of on the target level's next tick.</li>
 * </ol>
 */
public final class SubLevelTransfer {
    /** Keeps the destination chunks loaded while the ship and its passengers arrive. */
    private static final TicketType<ChunkPos> ARRIVAL_TICKET =
            TicketType.create(ReconstructingScience.MODID + ":arrival", Comparator.comparingLong(ChunkPos::toLong), 100);

    private static final String USER_DATA = "user_data";

    private SubLevelTransfer() {
    }

    /**
     * Moves {@code main} and every sub-level that must load with it to {@code target}, translating the whole group so
     * that {@code main}'s centre of mass ends up at {@code destination}. Orientation, velocity and spin are unchanged.
     *
     * @param userData extra data merged into each moved sub-level's Sable user-data tag, or {@code null}
     * @return the moved sub-levels, or an empty list if the move was not possible (the ship is left untouched)
     */
    public static List<ServerSubLevel> transfer(ServerSubLevel main, ServerLevel target, Vector3dc destination,
                                                @Nullable CompoundTag userData) {
        return transfer(main, target, destination, userData, false);
    }

    /**
     * {@link #transfer(ServerSubLevel, ServerLevel, Vector3dc, CompoundTag)}, optionally hiding the move from the players
     * aboard.
     *
     * @param holdView whether the players aboard keep seeing their last frame until the ship is drawn in the target
     *                 level ({@link SpaceCrossingPayload}, sent once the chain is loaded there, right before they move)
     */
    public static List<ServerSubLevel> transfer(ServerSubLevel main, ServerLevel target, Vector3dc destination,
                                                @Nullable CompoundTag userData, boolean holdView) {
        ServerLevel source = main.getLevel();
        ServerSubLevelContainer from = SubLevelContainer.getContainer(source);
        ServerSubLevelContainer to = SubLevelContainer.getContainer(target);
        if (from == null || to == null || source == target) {
            return List.of();
        }

        List<ServerSubLevel> chain = chain(main);
        List<UUID> chainIds = chain.stream().map(SubLevel::getUniqueId).toList();
        Vector3d translation = new Vector3d(destination).sub(centreOfMass(main));

        // 1. Serialize and rewrite every member of the chain. Nothing has changed in either level yet.
        int sectionShift = source.getMinSection() - target.getMinSection();
        BitSet reservedPlots = (BitSet) to.getOccupancy().clone();
        Map<SubLevel, Prepared> prepared = new IdentityHashMap<>();
        for (ServerSubLevel subLevel : chain) {
            Prepared entry = prepare(subLevel, chainIds, from, to, reservedPlots, sectionShift, translation, target, userData);
            if (entry == null) {
                return List.of();
            }
            prepared.put(subLevel, entry);
        }

        Moving moving = collectEntities(source, chain);

        // 2. Load the chain in the target level, in chunks that are kept loaded for its arrival.
        for (ServerSubLevel subLevel : chain) {
            BoundingBox3d bounds = new BoundingBox3d(subLevel.boundingBox());
            bounds.move(translation.x, translation.y, translation.z);
            loadChunks(target, bounds);
        }
        List<ServerSubLevel> loaded = new ArrayList<>();
        for (ServerSubLevel subLevel : chain) {
            Prepared entry = prepared.get(subLevel);
            SubLevelData data = SubLevelSerializer.fromData(entry.tag);
            ServerSubLevel copy = data == null ? null : SubLevelSerializer.fullyLoad(target, data);
            if (copy == null) {
                ReconstructingScience.LOGGER.error("Could not load sub-level {} in {}; cancelling its move",
                        subLevel.getUniqueId(), target.dimension().location());
                loaded.forEach(copied -> to.removeSubLevel(copied, SubLevelRemovalReason.REMOVED));
                return List.of();
            }
            RigidBodyHandle handle = RigidBodyHandle.of(copy);
            if (handle != null) {
                handle.addLinearAndAngularVelocity(entry.linearVelocity, entry.angularVelocity);
            }
            loaded.add(copy);
        }

        // 3. Move everyone aboard.
        if (holdView) {
            SpaceCrossingPayload crossing = new SpaceCrossingPayload(chainIds);
            for (ServerPlayer player : playersIn(moving)) {
                PacketDistributor.sendToPlayer(player, crossing);
            }
        }
        Map<Entity, Entity> movedEntities = new IdentityHashMap<>();
        Map<ServerPlayer, Entity> seatedPlayers = new HashMap<>();
        for (Entity entity : moving.inPlot) {
            for (Entity passenger : entity.getIndirectPassengers()) {
                if (passenger instanceof ServerPlayer player && player.getVehicle() != null) {
                    seatedPlayers.put(player, player.getVehicle());
                }
            }
        }
        // Players get off first and are re-seated in step 3c: Sable positions seated players in world space, while
        // their seats live in the ship's plot.
        seatedPlayers.keySet().forEach(Entity::stopRiding);

        // 3a. Entities stored in a ship's plot: Create seats, mobs, item frames. They keep their place on the ship.
        for (Entity entity : moving.inPlot) {
            Prepared entry = prepared.get(Sable.HELPER.getContaining(entity));
            Vec3 position = entity.position().add(entry.plotShiftX, 0, entry.plotShiftZ);
            Entity moved = moveEntity(entity, target, position);
            if (moved != null) {
                movedEntities.put(entity, moved);
            }
        }
        // 3b. Entities standing on a ship, in world space: they move with it.
        for (Entity entity : moving.onDeck) {
            Vec3 position = entity.position().add(translation.x, translation.y, translation.z);
            moveEntity(entity, target, position);
        }
        // 3c. Seated players: into the target dimension at their seat, then back into it.
        for (Map.Entry<ServerPlayer, Entity> seating : seatedPlayers.entrySet()) {
            ServerPlayer player = seating.getKey();
            Entity seat = movedEntities.get(seating.getValue());
            SubLevel seatShip = seat == null ? null : Sable.HELPER.getContaining(seat);
            Vec3 position = seatShip == null
                    ? player.position().add(translation.x, translation.y, translation.z)
                    : seatShip.logicalPose().transformPosition(seat.position());
            Entity movedPlayer = moveEntity(player, target, position);
            if (movedPlayer != null && seat != null) {
                movedPlayer.startRiding(seat, true);
            }
        }

        // 4. The ship now exists only in the target level.
        for (ServerSubLevel subLevel : chain) {
            if (!subLevel.isRemoved()) {
                from.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
            }
        }

        // 5. The players have already switched levels on their clients (step 3), so the chain reaches them right
        // after: it is there as the new level appears.
        sendNow(target, to, loaded);

        Vector3dc velocity = prepared.get(main).linearVelocity;
        ReconstructingScience.LOGGER.debug("Moved {} sub-level(s) and {} entities from {} to {}; centre of mass now ({}, {}, {}), velocity ({}, {}, {})",
                loaded.size(), moving.inPlot.size() + moving.onDeck.size(), source.dimension().location(),
                target.dimension().location(), fmt(destination.x()), fmt(destination.y()), fmt(destination.z()),
                fmt(velocity.x()), fmt(velocity.y()), fmt(velocity.z()));
        return loaded;
    }

    private static String fmt(double value) {
        return String.format(java.util.Locale.ROOT, "%.1f", value);
    }

    /** {@code main} and every sub-level that loads with it: what {@link #transfer} moves. */
    public static List<ServerSubLevel> chain(ServerSubLevel main) {
        return SubLevelHelper.getLoadingDependencyChain(main).stream()
                .filter(subLevel -> !subLevel.isRemoved())
                .toList();
    }

    /**
     * The players {@link #transfer} would move with {@code main} now: those seated on it (or on a sub-level that loads
     * with it) and those standing on it.
     */
    public static List<ServerPlayer> playersAboard(ServerSubLevel main) {
        return playersIn(collectEntities(main.getLevel(), chain(main)));
    }

    private static List<ServerPlayer> playersIn(Moving moving) {
        Set<ServerPlayer> players = new LinkedHashSet<>();
        for (Entity entity : moving.inPlot) {
            for (Entity passenger : entity.getIndirectPassengers()) {
                if (passenger instanceof ServerPlayer player) players.add(player);
            }
        }
        for (Entity entity : moving.onDeck) {
            if (entity instanceof ServerPlayer player) players.add(player);
            for (Entity passenger : entity.getIndirectPassengers()) {
                if (passenger instanceof ServerPlayer player) players.add(player);
            }
        }
        return List.copyOf(players);
    }

    /** The world-space centre of mass of a sub-level. */
    public static Vector3d centreOfMass(ServerSubLevel subLevel) {
        return subLevel.logicalPose().transformPosition(subLevel.getSelfMassTracker().getCenterOfMass(), new Vector3d());
    }

    /**
     * Moves an entity (and, through vanilla, anything riding it) to {@code position} in {@code target}, keeping its
     * velocity and rotation.
     */
    @Nullable
    public static Entity moveEntity(Entity entity, ServerLevel target, Vec3 position) {
        if (entity instanceof ServerPlayer player && player.serverLevel() != target) {
            stopTrackingShips(player);
        }
        Vec3 velocity = entity.getDeltaMovement();
        Entity moved = entity.changeDimension(new DimensionTransition(target, position, velocity, entity.getYRot(),
                entity.getXRot(), DimensionTransition.DO_NOTHING));
        if (moved instanceof ServerPlayer player) {
            // A player's velocity lives on their client: send it, or they would arrive at a standstill.
            player.setDeltaMovement(velocity);
            player.hurtMarked = true;
        }
        return moved;
    }

    /**
     * Stops sending the ships of {@code player}'s current level to them, before they leave it. Sable does this itself
     * on the level's next tick, by plot number, but by then the client is in the new level, where that number can
     * belong to another ship, such as the one that just arrived with the player: the client would drop it.
     */
    private static void stopTrackingShips(ServerPlayer player) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(player.serverLevel());
        if (container == null) {
            return;
        }
        UUID id = player.getGameProfile().getId();
        Vector2i origin = container.getOrigin();
        for (ServerSubLevel ship : container.getAllSubLevels()) {
            if (ship.getTrackingPlayers().remove(id)) {
                ChunkPos plot = ship.getPlot().plotPos;
                long plotNumber = ChunkPos.asLong(plot.x - origin.x, plot.z - origin.y);
                player.connection.send(new ClientboundCustomPayloadPacket(
                        new ClientboundStopTrackingSubLevelPacket(plotNumber)));
            }
        }
    }

    /**
     * Sends sub-levels that just loaded in {@code level} to the players in range now, the way Sable would on the
     * level's next tick, and takes them off Sable's queue so they are not sent twice.
     */
    private static void sendNow(ServerLevel level, ServerSubLevelContainer container, List<ServerSubLevel> loaded) {
        SubLevelTrackingSystemAccessor tracking = (SubLevelTrackingSystemAccessor) container.trackingSystem();
        for (ServerSubLevel subLevel : loaded) {
            if (subLevel.isRemoved() || !tracking.reconstructingscience$additionQueue().remove(subLevel)) {
                continue;
            }
            Collection<UUID> players = subLevel.getTrackingPlayers();
            tracking.reconstructingscience$collectPlayers(new Vector3d(subLevel.logicalPose().position()), players);
            for (UUID id : players) {
                if (level.getPlayerByUUID(id) instanceof ServerPlayer player) {
                    tracking.reconstructingscience$sendFullSync(player, subLevel, null);
                }
            }
        }
    }

    private static Moving collectEntities(ServerLevel source, List<ServerSubLevel> chain) {
        Set<SubLevel> ships = Collections.newSetFromMap(new IdentityHashMap<>());
        ships.addAll(chain);
        Moving moving = new Moving(new LinkedHashSet<>(), new LinkedHashSet<>());
        for (Entity entity : source.getAllEntities()) {
            if (entity.isPassenger() || entity.isRemoved()) {
                // Passengers travel with their vehicle.
                continue;
            }
            if (!(entity instanceof ServerPlayer) && ships.contains(Sable.HELPER.getContaining(entity))) {
                moving.inPlot.add(entity);
            } else if (ships.contains(Sable.HELPER.getTrackingSubLevel(entity))) {
                moving.onDeck.add(entity);
            }
        }
        return moving;
    }

    /**
     * Serializes one sub-level and rewrites the NBT for the target level: the plot slot it will occupy, block section
     * indices if the dimensions have different heights, its pose, and its user data. Returns {@code null} if the
     * sub-level cannot exist in the target level.
     */
    @Nullable
    private static Prepared prepare(ServerSubLevel subLevel, List<UUID> chainIds, ServerSubLevelContainer from,
                                    ServerSubLevelContainer to, BitSet reservedPlots, int sectionShift,
                                    Vector3dc translation, ServerLevel target, @Nullable CompoundTag userData) {
        RigidBodyHandle handle = RigidBodyHandle.of(subLevel);
        Vector3d linearVelocity = handle != null ? handle.getLinearVelocity(new Vector3d()) : new Vector3d();
        Vector3d angularVelocity = handle != null ? handle.getAngularVelocity(new Vector3d()) : new Vector3d();

        CompoundTag tag = SubLevelSerializer.toData(subLevel, chainIds).fullTag();
        CompoundTag plot = tag.getCompound("plot");
        if (plot.getInt("log_size") != to.getLogPlotSize()) {
            ReconstructingScience.LOGGER.warn("Sub-level {} uses a plot size that {} does not; not moving it",
                    subLevel.getUniqueId(), target.dimension().location());
            return null;
        }

        // Keep the same plot slot when it is free, so every absolute position stored in the ship stays valid.
        // Otherwise take the first free slot and shift positions the way Sable does when it assembles a ship.
        int plotX = plot.getInt("plot_x");
        int plotZ = plot.getInt("plot_z");
        int sideLength = 1 << to.getLogSideLength();
        int slot = plotX >= 0 && plotX < sideLength && plotZ >= 0 && plotZ < sideLength ? to.getIndex(plotX, plotZ) : -1;
        if (slot < 0 || reservedPlots.get(slot)) {
            slot = reservedPlots.nextClearBit(0);
            if (slot >= sideLength * sideLength) {
                ReconstructingScience.LOGGER.warn("No free sub-level plot in {}; not moving {}",
                        target.dimension().location(), subLevel.getUniqueId());
                return null;
            }
        }
        reservedPlots.set(slot);
        int newPlotX = slot & (sideLength - 1);
        int newPlotZ = slot >> to.getLogSideLength();
        Vector2i fromOrigin = from.getOrigin();
        Vector2i toOrigin = to.getOrigin();
        int blockShift = to.getLogPlotSize() + 4;
        int shiftX = ((newPlotX + toOrigin.x) - (plotX + fromOrigin.x)) << blockShift;
        int shiftZ = ((newPlotZ + toOrigin.y) - (plotZ + fromOrigin.y)) << blockShift;
        plot.putInt("plot_x", newPlotX);
        plot.putInt("plot_z", newPlotZ);

        CompoundTag chunks = plot.getCompound("chunks");
        for (String key : chunks.getAllKeys()) {
            CompoundTag chunk = chunks.getCompound(key);
            if (!remapSections(chunk, sectionShift, target.getSectionsCount())) {
                ReconstructingScience.LOGGER.warn("Sub-level {} has blocks outside the height range of {}; not moving it",
                        subLevel.getUniqueId(), target.dimension().location());
                return null;
            }
            if (shiftX != 0 || shiftZ != 0) {
                UnaryOperator<CompoundTag> shift = positioned -> {
                    positioned.putInt("x", positioned.getInt("x") + shiftX);
                    positioned.putInt("z", positioned.getInt("z") + shiftZ);
                    return positioned;
                };
                forEachCompound(chunk.getList("block_entities", Tag.TAG_COMPOUND), shift);
                forEachCompound(chunk.getList("block_ticks", Tag.TAG_COMPOUND), shift);
                forEachCompound(chunk.getList("fluid_ticks", Tag.TAG_COMPOUND), shift);
            }
        }

        // Pose: the serialized position is the world-space centre of mass. Translating it moves the whole ship. The
        // rotation point is that centre of mass in plot coordinates, so it moves with the plot slot; otherwise a ship
        // in a different slot would arrive offset by the shift (2048 blocks per slot).
        Pose3d pose = SableNBTUtils.readPose3d(tag.getCompound("pose"));
        pose.position().add(translation);
        pose.rotationPoint().add(shiftX, 0, shiftZ);
        tag.put("pose", SableNBTUtils.writePose3d(pose));
        BoundingBox3d bounds = SableNBTUtils.readBoundingBox(tag.getCompound("world_bounds"));
        bounds.move(translation.x(), translation.y(), translation.z());
        tag.put("world_bounds", SableNBTUtils.writeBoundingBox(bounds));

        // Sable scales loaded velocity down (sub_level_velocity_retained_on_load); set it exactly after loading.
        tag.remove("linear_velocity");
        tag.remove("angular_velocity");

        if (userData != null) {
            CompoundTag merged = tag.getCompound(USER_DATA).merge(userData);
            tag.put(USER_DATA, merged);
        }
        return new Prepared(tag, linearVelocity, angularVelocity, shiftX, shiftZ);
    }

    /**
     * Sable stores a plot chunk's sections by index from the level's lowest section. When the target dimension starts
     * at a different height, renumber them so the blocks keep their y coordinates. Heightmaps are sized for the source
     * level, so they are dropped and Sable recomputes them.
     */
    private static boolean remapSections(CompoundTag chunk, int sectionShift, int targetSectionCount) {
        chunk.remove("heightmaps");
        if (sectionShift == 0) {
            return true;
        }
        CompoundTag sections = chunk.getCompound("sections");
        CompoundTag remapped = new CompoundTag();
        for (String key : sections.getAllKeys()) {
            int index = Integer.parseInt(key) + sectionShift;
            if (index < 0 || index >= targetSectionCount) {
                return false;
            }
            remapped.put(String.valueOf(index), sections.get(key));
        }
        chunk.put("sections", remapped);
        return true;
    }

    private static void forEachCompound(ListTag list, UnaryOperator<CompoundTag> action) {
        for (int i = 0; i < list.size(); i++) {
            action.apply(list.getCompound(i));
        }
    }

    /**
     * Loads every chunk column under {@code bounds} (plus a margin) now, and keeps it loaded for a few seconds. Sable
     * unloads a ship that is in an unloaded chunk, and the player's own chunk tickets only arrive with the player.
     */
    private static void loadChunks(ServerLevel level, BoundingBox3d bounds) {
        int minX = ((int) Math.floor(bounds.minX) >> 4) - 1;
        int maxX = ((int) Math.floor(bounds.maxX) >> 4) + 1;
        int minZ = ((int) Math.floor(bounds.minZ) >> 4) - 1;
        int maxZ = ((int) Math.floor(bounds.maxZ) >> 4) + 1;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                ChunkPos pos = new ChunkPos(x, z);
                level.getChunkSource().addRegionTicket(ARRIVAL_TICKET, pos, 2, pos);
                level.getChunk(x, z);
            }
        }
    }

    private record Prepared(CompoundTag tag, Vector3d linearVelocity, Vector3d angularVelocity, int plotShiftX,
                            int plotShiftZ) {
    }

    /** Entities to move: those stored in a ship's plot, and those standing on a ship in world space. */
    private record Moving(Set<Entity> inPlot, Set<Entity> onDeck) {
    }
}

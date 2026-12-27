package com.eithriela.reconstructingscience.space;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Puts players who logged out in a seat on a ship back in that seat.
 *
 * <p>Sable brings such a player back to the ship as soon as it is loaded, but standing next to the seat. A ship that is
 * still moving then flies away from under them within a second. {@code PlayerLoginMixin} notes the seat as the player's
 * data loads, and this restores it, as vanilla does for other vehicles, once the ship is there.
 */
public final class ShipLogin {
    /** How long to wait for the ship, in ticks. Sable holds the player in place for 160. */
    private static final int PATIENCE = 200;

    /**
     * @param ship    the ship's sub-level
     * @param vehicle the player's {@code RootVehicle} tag: the vehicle as {@code Entity}, and in {@code Attach} the
     *                UUID of the entity the player sat on
     */
    private record Waiting(UUID ship, CompoundTag vehicle, int patience) {
    }

    private static final Map<UUID, Waiting> WAITING = new HashMap<>();

    private ShipLogin() {
    }

    /** Remembers what a player who is logging in sat on, until their ship is loaded. */
    public static void remember(ServerPlayer player, UUID ship, CompoundTag vehicle) {
        WAITING.put(player.getUUID(), new Waiting(ship, vehicle, PATIENCE));
    }

    /** Whether a saved entity is where Sable keeps the blocks of ships, as the seats on them are. */
    public static boolean isAmongStoredShips(ServerLevel level, CompoundTag entity) {
        SubLevelContainer ships = SubLevelContainer.getContainer(level);
        ListTag pos = entity.getList("Pos", Tag.TAG_DOUBLE);
        return ships != null
                && ships.inBounds(BlockPos.containing(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2)));
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (WAITING.isEmpty() || !(event.getEntity() instanceof ServerPlayer player)) return;
        Waiting waiting = WAITING.remove(player.getUUID());
        if (waiting == null || player.isPassenger()) return;

        SubLevelContainer ships = SubLevelContainer.getContainer(player.serverLevel());
        if (ships != null && ships.getSubLevel(waiting.ship) != null) {
            mount(player, waiting.vehicle);
        } else if (waiting.patience > 0) {
            WAITING.put(player.getUUID(), new Waiting(waiting.ship, waiting.vehicle, waiting.patience - 1));
        }
    }

    private static void mount(ServerPlayer player, CompoundTag vehicle) {
        ServerLevel level = player.serverLevel();
        Entity root = EntityType.loadEntityRecursive(vehicle.getCompound("Entity"), level,
                entity -> level.addWithUUID(entity) ? entity : null);
        if (root == null) return;

        UUID attach = vehicle.hasUUID("Attach") ? vehicle.getUUID("Attach") : root.getUUID();
        root.getSelfAndPassengers().filter(entity -> entity.getUUID().equals(attach)).findFirst()
                .ifPresent(seat -> player.startRiding(seat, true));
        if (!player.isPassenger()) root.getSelfAndPassengers().toList().forEach(Entity::discard);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        WAITING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        WAITING.clear();
    }
}

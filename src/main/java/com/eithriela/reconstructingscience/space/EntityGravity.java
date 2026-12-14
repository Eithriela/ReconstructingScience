package com.eithriela.reconstructingscience.space;

import dev.ryanhcode.sable.Sable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.joml.Vector3d;


/**
 * Gravity of celestial bodies for players and entities in space.
 *
 * <p>Vanilla gravity is switched off in space (see {@code EntityMixin}), and this adds the field from
 * {@link GravityField} instead, using the same acceleration as ships get. So a player standing on a ship in orbit
 * falls with the ship and floats, as they would in a real orbit.
 *
 * <p>Movement runs where the entity is simulated: on the client for the local player (vanilla trusts the client with
 * player movement), on the server for everything else.
 */
public final class EntityGravity {
    /** Converts blocks/s^2 to the per-tick change of an entity's per-tick velocity: (1/20 s)^2. */
    private static final double PER_TICK_SQUARED = 1.0 / 400.0;

    private EntityGravity() {
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Pre event) {
        Entity entity = event.getEntity();
        Level level = entity.level();
        if (!ModSpace.isSpace(level) || !isSimulatedHere(entity) || !feelsGravity(entity)) {
            return;
        }
        GravityField.Bodies bodies = GravityField.fieldIn(level);
        if (bodies.isEmpty()) {
            return;
        }
        Vector3d acceleration = GravityField.acceleration(bodies, entity.getX(), entity.getY(0.5), entity.getZ(), new Vector3d());
        entity.setDeltaMovement(entity.getDeltaMovement().add(
                acceleration.x * PER_TICK_SQUARED,
                acceleration.y * PER_TICK_SQUARED,
                acceleration.z * PER_TICK_SQUARED));
    }

    private static boolean isSimulatedHere(Entity entity) {
        if (entity instanceof Player player) {
            // True only for the client's own LocalPlayer.
            return player.isLocalPlayer();
        }
        return entity.isControlledByLocalInstance();
    }

    private static boolean feelsGravity(Entity entity) {
        if (entity.isPassenger() || entity.isNoGravity() || entity.isSpectator()) {
            // Passengers move with their vehicle; NoGravity entities opt out, as they do with vanilla gravity.
            return false;
        }
        if (entity instanceof Player player && player.getAbilities().flying) {
            return false;
        }
        // An entity stored inside a ship's plot moves with the ship, which already falls under gravity.
        return Sable.HELPER.getContaining(entity) == null;
    }

    /**
     * Whether a living entity is drifting in space: in a space dimension, not standing on anything, not swimming and
     * not creative-flying. Such an entity has no drag and cannot steer, since there is nothing to push against.
     */
    public static boolean isDrifting(LivingEntity entity) {
        if (entity.onGround() || entity.isInWater() || entity.isInLava() || entity.isFallFlying()) {
            return false;
        }
        if (entity instanceof Player player && player.getAbilities().flying) {
            return false;
        }
        return ModSpace.isSpace(entity.level());
    }
}

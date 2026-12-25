package com.eithriela.reconstructingscience.weapon;

import com.eithriela.reconstructingscience.Config;
import com.eithriela.reconstructingscience.block.weapon.PhotonCannonBlockEntity;
import com.eithriela.reconstructingscience.block.weapon.WeaponBlockEntity;
import com.eithriela.reconstructingscience.network.ModNetwork;
import com.eithriela.reconstructingscience.network.PhotonShotPayload;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * The Photon Cannon shots in flight. They are not entities: those stop where the server stops ticking entities, which
 * is usually well short of the cannon's range. Clients are told when a shot starts and where it hits, and draw the
 * flight in between themselves.
 */
public final class PhotonShots {
    /** Blocks per tick. */
    private static final double SPEED = 20;

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int nextId;

    private PhotonShots() {
    }

    private static final class Shot {
        private final int id;
        private final ServerLevel level;
        private final PhotonCannonBlockEntity cannon;
        private final Set<SubLevel> ownShip;
        @Nullable
        private final ServerPlayer shooter;
        private final Vec3 direction;
        private final double speed;
        private Vec3 position;
        private double travelled;

        private Shot(int id, ServerLevel level, PhotonCannonBlockEntity cannon, Set<SubLevel> ownShip,
                     @Nullable ServerPlayer shooter, Vec3 position, Vec3 direction, double speed) {
            this.id = id;
            this.level = level;
            this.cannon = cannon;
            this.ownShip = ownShip;
            this.shooter = shooter;
            this.position = position;
            this.direction = direction;
            this.speed = speed;
        }

        /** Moves the shot on by one tick. Returns whether it is still flying. */
        private boolean fly() {
            double step = Math.min(speed, WeaponBlockEntity.RANGE - travelled);
            WeaponRay.Hit hit = WeaponRay.trace(level, position, direction, step, ownShip);
            if (hit != null) {
                explode(hit);
                return false;
            }
            position = position.add(direction.scale(step));
            travelled += step;
            return travelled < WeaponBlockEntity.RANGE;
        }

        private void explode(WeaponRay.Hit hit) {
            WeaponBlast.explode(level, hit, direction, Config.PHOTON_CANNON_EXPLOSION_POWER.get().floatValue(), cannon,
                    ownShip, shooter, id);
        }
    }

    /**
     * Fires a shot.
     *
     * @param breech    the cannon's front face, where the barrel begins
     * @param muzzle    the tip of the barrel, where the shot appears
     * @param direction normalised
     */
    public static void fire(ServerLevel level, PhotonCannonBlockEntity cannon, Vec3 breech, Vec3 muzzle, Vec3 direction,
                            Set<SubLevel> ownShip, @Nullable ServerPlayer shooter) {
        // A ship flying forwards must not catch up with its own shots.
        double forward = Sable.HELPER.getVelocity(level, cannon.getBlockPos().getCenter()).dot(direction) / 20;
        double speed = SPEED + Math.max(0, forward);
        Shot shot = new Shot(nextId++ & Integer.MAX_VALUE, level, cannon, ownShip, shooter, muzzle, direction, speed);
        ModNetwork.sendAlongLine(level, muzzle, muzzle.add(direction.scale(WeaponBlockEntity.RANGE)),
                new PhotonShotPayload(shot.id, cannon.getBlockPos(), muzzle, direction.toVector3f(), (float) speed));

        // The barrel reaches one block in front of the cannon's own block. Something may be in the way there already.
        Vec3 barrel = muzzle.subtract(breech);
        WeaponRay.Hit blocked = WeaponRay.trace(level, breech, barrel.normalize(), barrel.length(), ownShip);
        if (blocked != null) {
            shot.explode(blocked);
        } else {
            SHOTS.add(shot);
        }
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (SHOTS.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) return;
        // An explosion can set off redstone, and with it another cannon: that adds to the list.
        List<Shot> flying = new ArrayList<>();
        for (Iterator<Shot> shots = SHOTS.iterator(); shots.hasNext(); ) {
            Shot shot = shots.next();
            if (shot.level != level) continue;
            shots.remove();
            flying.add(shot);
        }
        flying.removeIf(shot -> !shot.fly());
        SHOTS.addAll(flying);
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        SHOTS.clear();
    }
}

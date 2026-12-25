package com.eithriela.reconstructingscience.block.weapon;

import com.eithriela.reconstructingscience.Config;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.network.LaserBeamPayload;
import com.eithriela.reconstructingscience.network.ModNetwork;
import com.eithriela.reconstructingscience.weapon.WeaponBlast;
import com.eithriela.reconstructingscience.weapon.WeaponRay;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The Mining Laser's beam. While triggered (the pilot holds left click, or a redstone signal is on) it uses
 * {@link #ENERGY_PER_TICK} FE each tick. The beam grows from the muzzle by {@link #BEAM_SPEED} blocks per tick until it
 * meets something, and there it causes an explosion every few ticks ({@code miningLaser.explosionInterval}).
 */
public class MiningLaserBlockEntity extends WeaponBlockEntity {
    public static final int ENERGY_PER_TICK = 20_000;
    /**
     * After running dry, the laser waits for this much energy. A supply that is too weak then gives short bursts, not a
     * beam that flickers every other tick.
     */
    private static final int RESTART_ENERGY = 5 * ENERGY_PER_TICK;
    private static final double BEAM_SPEED = 40;
    /** The front of the nozzle, at the block's front face. */
    private static final double MUZZLE = 0.5;
    /** Clients get the beam at least this often, in ticks. */
    private static final int RESEND_INTERVAL = 5;

    private boolean ranDry;
    private boolean firing;
    private double beamLength;
    private int blastCooldown;
    private int ticksSinceSend;
    @Nullable
    private LaserBeamPayload lastSent;

    public MiningLaserBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MINING_LASER.get(), pos, state);
    }

    @Override
    public double getMuzzleDistance() {
        return MUZZLE;
    }

    private boolean isTriggered() {
        ControlTerminalBlockEntity terminal = getTerminal();
        return terminal != null && terminal.isPilot() ? terminal.isTriggerHeld() : hasRedstone();
    }

    @Override
    protected void tickWeapon(ServerLevel level) {
        if (blastCooldown > 0) blastCooldown--;
        if (ranDry && getEnergy() >= RESTART_ENERGY) ranDry = false;

        boolean fire = isTriggered() && !ranDry;
        if (fire && !useEnergy(ENERGY_PER_TICK)) {
            ranDry = true;
            fire = false;
        }
        if (fire) {
            fireBeam(level);
        } else if (firing) {
            stopBeam(level);
        }
        firing = fire;
        if (getBlockState().getValue(MiningLaserBlock.ACTIVE) != fire) {
            level.setBlock(worldPosition, getBlockState().setValue(MiningLaserBlock.ACTIVE, fire), Block.UPDATE_CLIENTS);
        }
    }

    private void fireBeam(ServerLevel level) {
        Vec3 muzzle = pointAhead(MUZZLE);
        Vec3 direction = worldFacing();
        double reach = Math.min(firing ? beamLength + BEAM_SPEED : BEAM_SPEED, RANGE);
        WeaponRay.Hit hit = WeaponRay.trace(level, muzzle, direction, reach, ownShip());
        beamLength = hit == null ? reach : hit.distance();

        LaserBeamPayload beam = new LaserBeamPayload(worldPosition, muzzle, direction.toVector3f(), (float) beamLength,
                hit != null);
        if (++ticksSinceSend >= RESEND_INTERVAL || !beam.equals(lastSent)) {
            ModNetwork.sendAlongLine(level, muzzle, muzzle.add(direction.scale(beamLength)), beam);
            lastSent = beam;
            ticksSinceSend = 0;
        }
        if (hit != null && blastCooldown == 0) {
            blastCooldown = Config.MINING_LASER_EXPLOSION_INTERVAL.get();
            WeaponBlast.explode(level, hit, direction, Config.MINING_LASER_EXPLOSION_POWER.get().floatValue(), this,
                    ownShip(), null, WeaponBlast.NO_SHOT);
        }
    }

    private void stopBeam(ServerLevel level) {
        if (lastSent == null) return;
        Vec3 muzzle = lastSent.origin();
        ModNetwork.sendAlongLine(level, muzzle, muzzle.add(new Vec3(lastSent.direction()).scale(lastSent.length())),
                lastSent.stopped());
        lastSent = null;
        beamLength = 0;
    }

    @Override
    void onBroken() {
        if (level instanceof ServerLevel serverLevel && firing) stopBeam(serverLevel);
        super.onBroken();
    }

    @Override
    protected Component energyUse() {
        return Component.translatable("reconstructingscience.gui.goggles.weapon.use_per_tick", number(ENERGY_PER_TICK));
    }
}

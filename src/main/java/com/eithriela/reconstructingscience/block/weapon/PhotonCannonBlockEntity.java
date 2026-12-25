package com.eithriela.reconstructingscience.block.weapon;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.weapon.PhotonShots;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The Photon Cannon: each trigger (a left click of the pilot, or a redstone signal turning on) fires one shot for
 * {@link #ENERGY_PER_SHOT} FE. {@link PhotonShots} flies it.
 */
public class PhotonCannonBlockEntity extends WeaponBlockEntity {
    public static final int ENERGY_PER_SHOT = 40_000;
    /** The tip of the barrel, one block in front of the block's front face. */
    private static final double MUZZLE = 1.5;

    public PhotonCannonBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PHOTON_CANNON.get(), pos, state);
    }

    @Override
    public double getMuzzleDistance() {
        return MUZZLE;
    }

    @Override
    protected void onRedstonePulse() {
        shoot(worldFacing(), null);
    }

    /**
     * Fires one shot, if there is enough energy.
     *
     * @param direction the world direction of the shot, normalised
     * @param shooter   the pilot, if one fired it
     */
    public void shoot(Vec3 direction, @Nullable ServerPlayer shooter) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        Vec3 muzzle = pointAhead(MUZZLE);
        if (!useEnergy(ENERGY_PER_SHOT)) {
            serverLevel.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 1, 1.4f);
            return;
        }
        PhotonShots.fire(serverLevel, this, pointAhead(0.5), muzzle, direction, ownShip(), shooter);
    }

    @Override
    protected Component energyUse() {
        return Component.translatable("reconstructingscience.gui.goggles.weapon.use_per_shot", number(ENERGY_PER_SHOT));
    }
}

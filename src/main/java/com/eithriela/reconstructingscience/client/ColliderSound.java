package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.block.collider.ParticleColliderInterfaceBlock;
import com.eithriela.reconstructingscience.block.collider.ParticleColliderInterfaceBlockEntity;
import com.eithriela.reconstructingscience.sound.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/**
 * The sound of a working Particle Collider Interface. It loops, and rises in volume and pitch as the collider starts,
 * and falls again as it stops. On a ship, Sable moves it along: it only needs the block's own position.
 */
final class ColliderSound extends AbstractTickableSoundInstance {
    private static final float SPIN_UP = 1 / 50f;
    private static final float SPIN_DOWN = 1 / 35f;
    private static final float LOWEST_PITCH = 0.6f;
    /** The sound engine drops sounds without a notice (muted, resources reloaded). After this long it is started again. */
    private static final int LOST_TICKS = 20;

    private final ParticleColliderInterfaceBlockEntity collider;
    private float speed;
    /** Client ticks of the block entity since the sound engine last ticked this. */
    private int sinceTicked;

    private ColliderSound(ParticleColliderInterfaceBlockEntity collider) {
        super(ModSounds.PARTICLE_COLLIDER.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.collider = collider;
        x = collider.getBlockPos().getX() + 0.5;
        y = collider.getBlockPos().getY() + 0.5;
        z = collider.getBlockPos().getZ() + 0.5;
        looping = true;
        delay = 0;
        speed = SPIN_UP;
        applySpeed();
    }

    /** Called each client tick for each interface. */
    static void tick(ParticleColliderInterfaceBlockEntity collider) {
        if (collider.clientSound instanceof ColliderSound playing && !playing.isStopped()
                && playing.sinceTicked++ < LOST_TICKS) {
            return;
        }
        collider.clientSound = null;
        if (!isActive(collider)) return;
        ColliderSound sound = new ColliderSound(collider);
        collider.clientSound = sound;
        Minecraft.getInstance().getSoundManager().play(sound);
    }

    private static boolean isActive(ParticleColliderInterfaceBlockEntity collider) {
        return !collider.isRemoved() && collider.getLevel() == Minecraft.getInstance().level
                && collider.getBlockState().getValue(ParticleColliderInterfaceBlock.ACTIVE);
    }

    private void applySpeed() {
        volume = speed;
        pitch = LOWEST_PITCH + (1 - LOWEST_PITCH) * speed * (2 - speed);
    }

    @Override
    public void tick() {
        sinceTicked = 0;
        speed = Math.clamp(speed + (isActive(collider) ? SPIN_UP : -SPIN_DOWN), 0, 1);
        if (speed <= 0) {
            stop();
            return;
        }
        applySpeed();
    }
}

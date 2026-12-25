package com.eithriela.reconstructingscience.client.weapon;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** A sound that loops while a beam is on. It comes from the point of the beam nearest to the listener. */
final class BeamSound extends AbstractTickableSoundInstance {
    private static final float FADE = 0.15f;

    private final LaserBeamParticle beam;

    BeamSound(SoundEvent sound, LaserBeamParticle beam) {
        super(sound, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.beam = beam;
        looping = true;
        delay = 0;
        volume = 0.05f;
        moveToListener();
    }

    private void moveToListener() {
        Vec3 position = beam.nearestTo(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        x = position.x;
        y = position.y;
        z = position.z;
    }

    @Override
    public void tick() {
        volume = Math.clamp(volume + (beam.isFiring() ? FADE : -FADE), 0, 1);
        if (volume <= 0) {
            stop();
            return;
        }
        moveToListener();
    }
}

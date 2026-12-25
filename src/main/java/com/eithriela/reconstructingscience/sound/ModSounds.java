package com.eithriela.reconstructingscience.sound;

import com.eithriela.reconstructingscience.ReconstructingScience;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The mod's sound events. {@code sounds.json} builds the weapons' sounds from vanilla's sound files; the Particle
 * Collider has its own.
 */
public final class ModSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, ReconstructingScience.MODID);

    /** The steady hum of a firing Mining Laser. Loops. */
    public static final DeferredHolder<SoundEvent, SoundEvent> MINING_LASER_HUM = register("block.mining_laser.hum");
    /** The crackle over the hum. Loops. */
    public static final DeferredHolder<SoundEvent, SoundEvent> MINING_LASER_CRACKLE =
            register("block.mining_laser.crackle");
    public static final DeferredHolder<SoundEvent, SoundEvent> MINING_LASER_START = register("block.mining_laser.start");
    public static final DeferredHolder<SoundEvent, SoundEvent> MINING_LASER_STOP = register("block.mining_laser.stop");
    public static final DeferredHolder<SoundEvent, SoundEvent> PHOTON_CANNON_SHOOT =
            register("block.photon_cannon.shoot");
    /** The high part of a Photon Cannon's shot, played together with {@link #PHOTON_CANNON_SHOOT}. */
    public static final DeferredHolder<SoundEvent, SoundEvent> PHOTON_CANNON_ZAP = register("block.photon_cannon.zap");
    public static final DeferredHolder<SoundEvent, SoundEvent> WEAPON_BLAST = register("weapon.blast");
    /** A working Particle Collider Interface. Loops. */
    public static final DeferredHolder<SoundEvent, SoundEvent> PARTICLE_COLLIDER =
            register("block.particle_collider.active");

    private ModSounds() {
    }

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ReconstructingScience.id(name)));
    }

    public static void register(IEventBus eventBus) {
        SOUNDS.register(eventBus);
    }
}

package com.eithriela.reconstructingscience.client.weapon;

import com.eithriela.reconstructingscience.network.LaserBeamPayload;
import com.eithriela.reconstructingscience.network.PhotonShotPayload;
import com.eithriela.reconstructingscience.network.WeaponBlastPayload;
import com.eithriela.reconstructingscience.sound.ModSounds;
import com.eithriela.reconstructingscience.space.ModSpace;
import com.eithriela.reconstructingscience.weapon.WeaponBlast;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Turns the server's messages about the Mining Laser and the Photon Cannon into particles and sounds. Everything is
 * drawn by {@link EnergyParticle}s; see {@link EnergyRenderType} for why they glow.
 */
public final class WeaponEffects {
    private static final int DEEP_RED = 0xFF140A;
    private static final int RED = 0xFF2A16;
    private static final int LIGHT_RED = 0xFF5A3C;
    private static final int PINK = 0xFFB4A0;
    private static final int WHITE = 0xFFFFFF;
    private static final int EMBER = 0x7A0802;

    private static final Map<BlockPos, LaserBeamParticle> BEAMS = new HashMap<>();
    private static final Map<Integer, PhotonBoltParticle> BOLTS = new HashMap<>();
    /** The level the beams and shots are in. The particle engine drops its particles when the level changes. */
    @Nullable
    private static ClientLevel level;

    private WeaponEffects() {
    }

    public static void reset() {
        BEAMS.clear();
        BOLTS.clear();
        level = null;
    }

    public static void tick() {
        if (Minecraft.getInstance().level != level) reset();
        BEAMS.values().removeIf(beam -> !beam.isAlive());
        BOLTS.values().removeIf(bolt -> !bolt.isAlive());
    }

    /** Prepares for effects in the level the player is in now. */
    @Nullable
    private static ClientLevel enter() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != level) {
            reset();
            level = current;
        }
        return current;
    }

    /** What particles gain in speed downwards each tick: nothing in space. */
    static double fall(Level level) {
        return ModSpace.isSpace(level) ? 0 : 0.035;
    }

    private static void play(ClientLevel level, Vec3 position, SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(position.x, position.y, position.z, sound, SoundSource.BLOCKS, volume,
                pitch * (0.94f + 0.12f * level.random.nextFloat()), false);
    }

    /** Adds a particle with the shade that keeps it red in front of a bright background. For the large ones. */
    private static void addShaded(ParticleEngine engine, ClientLevel level, EnergyParticle particle) {
        engine.add(new ShadeParticle(level, particle));
        engine.add(particle);
    }

    // Mining Laser

    public static void beam(LaserBeamPayload payload) {
        ClientLevel level = enter();
        if (level == null) return;
        LaserBeamParticle beam = BEAMS.get(payload.weapon());
        if (!payload.isFiring()) {
            if (beam == null) return;
            if (beam.isFiring()) play(level, payload.origin(), ModSounds.MINING_LASER_STOP.get(), 1, 1);
            beam.update(payload);
            return;
        }
        if (beam != null && beam.isAlive()) {
            if (!beam.isFiring()) playBeam(level, beam, payload);
            beam.update(payload);
            return;
        }
        beam = new LaserBeamParticle(level, payload);
        BEAMS.put(payload.weapon(), beam);
        addShaded(Minecraft.getInstance().particleEngine, level, beam);
        playBeam(level, beam, payload);
    }

    private static void playBeam(ClientLevel level, LaserBeamParticle beam, LaserBeamPayload payload) {
        beam.update(payload);
        play(level, payload.origin(), ModSounds.MINING_LASER_START.get(), 1, 1);
        Minecraft.getInstance().getSoundManager().play(new BeamSound(ModSounds.MINING_LASER_HUM.get(), beam));
        Minecraft.getInstance().getSoundManager().play(new BeamSound(ModSounds.MINING_LASER_CRACKLE.get(), beam));
    }

    // Photon Cannon

    public static void shot(PhotonShotPayload payload) {
        ClientLevel level = enter();
        if (level == null) return;
        ParticleEngine engine = Minecraft.getInstance().particleEngine;
        Muzzle muzzle = Muzzle.of(level, payload.weapon(), 1);
        Vec3 position = muzzle != null ? muzzle.position() : payload.origin();
        PhotonBoltParticle bolt = new PhotonBoltParticle(level, payload, position);
        BOLTS.put(payload.shot(), bolt);
        addShaded(engine, level, bolt);
        muzzleFlash(level, engine, payload.weapon(), position, new Vec3(payload.direction()).normalize());
        play(level, position, ModSounds.PHOTON_CANNON_SHOOT.get(), 1, 1);
        play(level, position, ModSounds.PHOTON_CANNON_ZAP.get(), 1, 1);
    }

    /** Adds a part of the muzzle flash, which stays at the barrel of a moving ship. */
    private static void flash(ParticleEngine engine, ClientLevel level, BlockPos cannon, Vec3 muzzle,
                              SpriteParticle particle) {
        particle.attach(cannon, muzzle);
        addShaded(engine, level, particle);
    }

    /** @param at the muzzle of the cannon */
    private static void muzzleFlash(ClientLevel level, ParticleEngine engine, BlockPos cannon, Vec3 at, Vec3 direction) {
        RandomSource random = level.random;
        flash(engine, level, cannon, at, new SpriteParticle(level, EnergySprite.GLOW, at, Vec3.ZERO, 6).size(1.6, 3.0)
                .colour(RED, DEEP_RED));
        flash(engine, level, cannon, at, new SpriteParticle(level, EnergySprite.FLARE, at, Vec3.ZERO, 5).size(1.2, 2.6)
                .colour(WHITE, LIGHT_RED).roll(random.nextDouble() * 6, 0.05));
        flash(engine, level, cannon, at, new SpriteParticle(level, EnergySprite.STREAK, at, Vec3.ZERO, 5).size(1.5, 3.6)
                .colour(PINK, RED));
        flash(engine, level, cannon, at, new SpriteParticle(level, EnergySprite.CORE, at, Vec3.ZERO, 3)
                .size(0.55, 0.1));
        // Seals and waves that open in front of the barrel, one behind the other.
        flash(engine, level, cannon, at, new SpriteParticle(level, EnergySprite.SIGIL_A, at, Vec3.ZERO, 12)
                .size(0.35, 1.7).colour(LIGHT_RED, DEEP_RED).roll(random.nextDouble() * 6, 0.12).flat(direction));
        flash(engine, level, cannon, at, new SpriteParticle(level, EnergySprite.SIGIL_B, at, direction.scale(0.09), 14)
                .size(0.25, 1.15).colour(PINK, RED).roll(random.nextDouble() * 6, -0.18).flat(direction));
        flash(engine, level, cannon, at, new SpriteParticle(level, EnergySprite.SHOCK, at, direction.scale(0.05), 7)
                .size(0.2, 2.3).colour(PINK, DEEP_RED).roll(random.nextDouble() * 6, 0).flat(direction));
        for (int i = 0; i < 3; i++) {
            flash(engine, level, cannon, at, new SpriteParticle(level, EnergySprite.RING,
                    at.add(direction.scale(0.8 * i)), direction.scale(0.25 + 0.2 * i), 8 + 2 * i)
                    .size(0.25, 0.9 - 0.2 * i).colour(PINK, DEEP_RED).flat(direction).brightness(0.8));
        }
        for (int i = 0; i < 16; i++) {
            Vec3 velocity = direction.scale(0.5 + 1.1 * random.nextDouble())
                    .add(Vec3.ZERO.offsetRandom(random, 0.6f));
            SparkParticle spark = new SparkParticle(level, at, velocity, 0.03 + 0.03 * random.nextDouble(), 0,
                    6 + random.nextInt(8));
            spark.attach(cannon, at);
            engine.add(spark);
        }
        for (int i = 0; i < 4; i++) {
            Vec3 velocity = direction.scale(0.10 + 0.15 * random.nextDouble())
                    .add(Vec3.ZERO.offsetRandom(random, 0.12f));
            flash(engine, level, cannon, at, puff(level, at, velocity, 0.35, 1.0, 10 + random.nextInt(8))
                    .brightness(0.7));
        }
    }

    // Explosions

    public static void blast(WeaponBlastPayload payload) {
        ClientLevel level = enter();
        if (level == null) return;
        PhotonBoltParticle bolt = BOLTS.remove(payload.shot());
        if (bolt != null) bolt.hit(payload.position());

        boolean laser = payload.shot() == WeaponBlast.NO_SHOT;
        double scale = Math.sqrt(payload.power() / 5);
        Vec3 normal = new Vec3(payload.normal()).normalize();
        ParticleEngine engine = Minecraft.getInstance().particleEngine;
        if (laser) {
            // Several each second, on top of the beam's own glow.
            laserBlast(level, engine, payload.position(), normal, scale);
            play(level, payload.position(), ModSounds.WEAPON_BLAST.get(), 0.5f, 1.25f);
        } else {
            photonBlast(level, engine, payload.position(), normal, scale);
            play(level, payload.position(), ModSounds.WEAPON_BLAST.get(), 1, 0.9f);
        }
    }

    private static void laserBlast(ClientLevel level, ParticleEngine engine, Vec3 at, Vec3 normal, double scale) {
        RandomSource random = level.random;
        Vec3 open = at.add(normal.scale(0.3));
        addShaded(engine, level, new SpriteParticle(level, EnergySprite.GLOW, open, Vec3.ZERO, 5)
                .size(2.2 * scale, 3.8 * scale)
                .colour(LIGHT_RED, DEEP_RED).brightness(0.8));
        addShaded(engine, level, new SpriteParticle(level, EnergySprite.SHOCK, open, Vec3.ZERO, 8)
                .size(0.4, 3.2 * scale)
                .colour(PINK, DEEP_RED).roll(random.nextDouble() * 6, 0).flat(normal));
        for (int i = 0; i < 3; i++) {
            Vec3 velocity = normal.scale(0.12).add(Vec3.ZERO.offsetRandom(random, 0.3f));
            addShaded(engine, level, puff(level, open, velocity, 0.5 * scale, 1.7 * scale, 10 + random.nextInt(9))
                    .brightness(0.8));
        }
        sparks(level, engine, open, normal, scale, 9);
        embers(level, engine, open, normal, scale, 3);
    }

    private static void photonBlast(ClientLevel level, ParticleEngine engine, Vec3 at, Vec3 normal, double scale) {
        RandomSource random = level.random;
        Vec3 open = at.add(normal.scale(0.5));
        // The flash.
        addShaded(engine, level, new SpriteParticle(level, EnergySprite.GLOW, open, Vec3.ZERO, 9)
                .size(5 * scale, 8 * scale)
                .colour(LIGHT_RED, DEEP_RED));
        addShaded(engine, level, new SpriteParticle(level, EnergySprite.GLOW, open, Vec3.ZERO, 5)
                .size(3 * scale, 4.5 * scale)
                .colour(WHITE, RED));
        addShaded(engine, level, new SpriteParticle(level, EnergySprite.CORE, open, Vec3.ZERO, 5).size(2.0 * scale, 0.3)
                .colour(WHITE, PINK));
        addShaded(engine, level, new SpriteParticle(level, EnergySprite.FLARE, open, Vec3.ZERO, 8)
                .size(3 * scale, 7 * scale)
                .colour(WHITE, RED).roll(random.nextDouble() * 6, 0.04));
        addShaded(engine, level, new SpriteParticle(level, EnergySprite.STREAK, open, Vec3.ZERO, 8)
                .size(4 * scale, 10 * scale)
                .colour(PINK, RED));
        // Waves along the surface and toward the viewer, and the seals burning over the crater.
        addShaded(engine, level, new SpriteParticle(level, EnergySprite.SHOCK, open, Vec3.ZERO, 13)
                .size(0.5, 7.5 * scale)
                .colour(PINK, DEEP_RED).roll(random.nextDouble() * 6, 0).flat(normal));
        addShaded(engine, level, new SpriteParticle(level, EnergySprite.SHOCK, open, Vec3.ZERO, 9)
                .size(0.4, 4.8 * scale)
                .colour(LIGHT_RED, DEEP_RED).roll(random.nextDouble() * 6, 0).brightness(0.8));
        addShaded(engine, level, new SpriteParticle(level, EnergySprite.RING, open, Vec3.ZERO, 18)
                .size(0.4, 5.6 * scale)
                .colour(WHITE, RED).flat(normal));
        addShaded(engine, level, new SpriteParticle(level, EnergySprite.SIGIL_A, open, normal.scale(0.04), 24)
                .size(0.8 * scale, 4.2 * scale).colour(LIGHT_RED, DEEP_RED).roll(random.nextDouble() * 6, 0.07)
                .flat(normal));
        addShaded(engine, level, new SpriteParticle(level, EnergySprite.SIGIL_B, open, normal.scale(0.10), 20)
                .size(0.5 * scale, 2.6 * scale).colour(PINK, RED).roll(random.nextDouble() * 6, -0.11).flat(normal));
        for (int i = 0; i < 14; i++) {
            Vec3 velocity = normal.scale(0.16).add(Vec3.ZERO.offsetRandom(random, 0.75f));
            addShaded(engine, level, puff(level, open, velocity, 0.9 * scale, 3.0 * scale, 14 + random.nextInt(16)));
        }
        for (int i = 0; i < 7; i++) {
            Vec3 span = normal.scale(1.4 * scale).add(Vec3.ZERO.offsetRandom(random, (float) (9 * scale)));
            engine.add(new ArcParticle(level, open, span, 0.055, 5 + random.nextInt(6)));
        }
        sparks(level, engine, open, normal, scale, 46);
        embers(level, engine, open, normal, scale, 26);
    }

    private static SpriteParticle puff(ClientLevel level, Vec3 at, Vec3 velocity, double from, double to, int life) {
        RandomSource random = level.random;
        return new SpriteParticle(level, EnergySprite.PUFFS[random.nextInt(EnergySprite.PUFFS.length)], at, velocity, life)
                .size(from, to).colour(LIGHT_RED, EMBER).physics(0.86, 0)
                .roll(random.nextDouble() * 6, (random.nextDouble() - 0.5) * 0.1);
    }

    private static void sparks(ClientLevel level, ParticleEngine engine, Vec3 at, Vec3 normal, double scale, int count) {
        RandomSource random = level.random;
        double fall = fall(level);
        for (int i = 0; i < count; i++) {
            Vec3 velocity = normal.scale(0.25 + 0.5 * random.nextDouble())
                    .add(Vec3.ZERO.offsetRandom(random, 1.7f)).scale(scale);
            engine.add(new SparkParticle(level, at, velocity, 0.05 + 0.07 * random.nextDouble(), fall,
                    12 + random.nextInt(22)));
        }
    }

    /** Small glowing motes that hang in the air after an explosion. */
    private static void embers(ClientLevel level, ParticleEngine engine, Vec3 at, Vec3 normal, double scale, int count) {
        RandomSource random = level.random;
        double fall = fall(level) * 0.05;
        for (int i = 0; i < count; i++) {
            Vec3 velocity = normal.scale(0.1).add(Vec3.ZERO.offsetRandom(random, 0.55f)).scale(scale);
            engine.add(new SpriteParticle(level, EnergySprite.CORE, at.offsetRandom(random, (float) (2 * scale)), velocity,
                    24 + random.nextInt(36)).size(0.09, 0.015).colour(0xFFA890, 0xFF1006).physics(0.9, fall));
        }
    }
}

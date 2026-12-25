package com.eithriela.reconstructingscience.client.weapon;

import com.eithriela.reconstructingscience.block.weapon.WeaponBlockEntity;
import com.eithriela.reconstructingscience.network.LaserBeamPayload;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A Mining Laser's beam. One particle draws all of it, from the muzzle to the impact, for as long as the laser fires:
 * a white core in a red glow, with plasma streaming along it, strands wound around it, rings running outward, and two
 * seals turning against each other in front of the muzzle. The fine parts are only drawn near the camera.
 */
final class LaserBeamParticle extends EnergyParticle {
    private static final int DEEP_RED = 0xFF140A;
    private static final int RED = 0xFF2A16;
    private static final int LIGHT_RED = 0xFF5A3C;
    private static final int PINK = 0xFFB4A0;
    private static final int WHITE = 0xFFFFFF;

    /** Without word from the server for this many ticks, the beam goes out. */
    private static final int TIMEOUT = 20;
    /** Distances from the camera at which the plasma, and the strands and rings, are gone. */
    private static final double PLASMA_RANGE = 110;
    private static final double DETAIL_RANGE = 56;
    /** Where the beam is divided, seen from its nearest point to the camera. Farther away the pieces can be longer. */
    private static final double[] DIVISIONS = {0, 1.5, 4, 8, 14, 22, 34, 50, 75, 110, 160, 230, 320, 450};
    /** Blocks per repetition of the plasma textures, and between two rings. */
    private static final double PLASMA_LENGTH = 7;
    private static final double THREADS_LENGTH = 11;
    private static final double PULSES_LENGTH = 26;
    private static final double RING_SPACING = 9;

    private final BlockPos weapon;
    private Vec3 originOld;
    private Vec3 origin;
    private Vec3 directionOld;
    private Vec3 direction;
    private double lengthOld;
    private double length;
    private boolean impact;
    private boolean firing = true;
    private float powerOld;
    private float power;
    private int silence;
    private LaserBeamPayload latest;

    LaserBeamParticle(ClientLevel level, LaserBeamPayload payload) {
        super(level, payload.origin(), Vec3.ZERO, Integer.MAX_VALUE - 1);
        weapon = payload.weapon();
        latest = payload;
        origin = originOld = payload.origin();
        direction = directionOld = new Vec3(payload.direction());
        length = payload.length();
        impact = payload.impact();
    }

    void update(LaserBeamPayload payload) {
        silence = 0;
        firing = payload.isFiring();
        if (firing) latest = payload;
    }

    boolean isFiring() {
        return firing && isAlive();
    }

    LaserBeamPayload latest() {
        return latest;
    }

    /** The point of the beam nearest to a position. */
    Vec3 nearestTo(Vec3 position) {
        return origin.add(direction.scale(Math.clamp(position.subtract(origin).dot(direction), 0, length)));
    }

    @Override
    public void tick() {
        age++;
        if (++silence > TIMEOUT) firing = false;
        originOld = origin;
        directionOld = direction;
        lengthOld = length;
        powerOld = power;
        origin = latest.origin();
        direction = new Vec3(latest.direction());
        length = latest.length();
        impact = latest.impact();
        power = Math.clamp(power + (firing ? 0.34f : -0.2f), 0, 1);
        if (!firing && power <= 0) {
            remove();
            return;
        }
        if (firing) throwSparks();
    }

    private void throwSparks() {
        Minecraft mc = Minecraft.getInstance();
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        Muzzle muzzle = Muzzle.of(level, weapon, 1);
        Vec3 start = muzzle != null ? muzzle.position() : origin;
        Vec3 forward = muzzle != null ? muzzle.direction() : direction;
        double fall = WeaponEffects.fall(level);

        if (impact && nearestTo(camera).distanceTo(camera) < 256) {
            Vec3 end = start.add(forward.scale(length - 0.1));
            for (int i = 0; i < 5; i++) {
                Vec3 velocity = forward.scale(-0.25 - 0.45 * random.nextDouble())
                        .add(Vec3.ZERO.offsetRandom(random, 1.1f));
                mc.particleEngine.add(new SparkParticle(level, end, velocity, 0.045 + 0.05 * random.nextDouble(), fall,
                        8 + random.nextInt(14)));
            }
            if (random.nextInt(3) == 0) {
                Vec3 span = forward.scale(-0.8).add(Vec3.ZERO.offsetRandom(random, 4.5f));
                mc.particleEngine.add(new ArcParticle(level, end, span, 0.03, 4));
            }
        }
        if (start.distanceTo(camera) < 64) {
            Vec3 velocity = forward.scale(0.2 + 0.4 * random.nextDouble())
                    .add(Vec3.ZERO.offsetRandom(random, 0.3f));
            SparkParticle spark = new SparkParticle(level, start, velocity, 0.02 + 0.02 * random.nextDouble(), 0,
                    5 + random.nextInt(7));
            spark.attach(weapon, start);
            mc.particleEngine.add(spark);
        }
        // Glowing motes that drift away from the beam where the camera is near it.
        double nearest = Math.clamp(camera.subtract(start).dot(forward), 0, length);
        if (start.add(forward.scale(nearest)).distanceTo(camera) < 40) {
            for (int i = 0; i < 3; i++) {
                double along = nearest + (random.nextDouble() - 0.5) * 60;
                if (along < 1 || along > length) continue;
                Vec3 position = start.add(forward.scale(along)).offsetRandom(random, 0.5f);
                Vec3 velocity = forward.scale(0.3 * random.nextDouble()).add(Vec3.ZERO.offsetRandom(random, 0.09f));
                mc.particleEngine.add(new SpriteParticle(level, EnergySprite.CORE, position, velocity,
                        10 + random.nextInt(14)).size(0.05, 0.01).colour(0xFF9A80, 0xFF1408).physics(0.95, 0));
            }
        }
    }

    @Override
    protected double reach() {
        return WeaponBlockEntity.RANGE;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        Vec3 start = originOld.lerp(origin, partialTick);
        Vec3 end = start.add(directionOld.lerp(direction, partialTick).scale(Math.max(length, lengthOld)));
        return new AABB(start, end).inflate(8);
    }

    @Override
    protected void draw(EnergyPainter painter, float partialTick) {
        Muzzle muzzle = Muzzle.of(level, weapon, partialTick);
        Vec3 start = muzzle != null ? muzzle.position() : originOld.lerp(origin, partialTick);
        Vec3 forward = muzzle != null ? muzzle.direction() : directionOld.lerp(direction, partialTick).normalize();
        double reach = Mth.lerp(partialTick, lengthOld, length);
        if (reach < 0.01) return;
        double time = age + partialTick;
        double strength = Mth.lerp(partialTick, powerOld, power);
        if (strength <= 0) return;
        double flicker = 1 + 0.10 * Math.sin(time * 2.1) + 0.07 * Math.sin(time * 5.3 + 1);
        new Drawing(painter, start, forward, reach, time, strength, strength * flicker).draw();
    }

    /** One frame of the beam. {@code width} is a factor on all sizes; it shrinks as the beam goes out. */
    private final class Drawing {
        private final EnergyPainter painter;
        private final Vec3 start;
        private final Vec3 forward;
        private final double reach;
        private final double time;
        private final double strength;
        private final double width;
        private final Vec3 camera;
        /** The position along the beam nearest to the camera, and how far that is from it. */
        private final double nearest;
        private final double offset;
        /** Where the beam starts to fade if it ends in the open. */
        private final double fadeStart;

        Drawing(EnergyPainter painter, Vec3 start, Vec3 forward, double reach, double time, double strength,
                double width) {
            this.painter = painter;
            this.start = start;
            this.forward = forward;
            this.reach = reach;
            this.time = time;
            this.strength = strength;
            this.width = width;
            camera = painter.camera();
            nearest = Math.clamp(camera.subtract(start).dot(forward), 0, reach);
            offset = camera.distanceTo(at(nearest));
            fadeStart = impact ? Double.MAX_VALUE : reach - Math.min(40, reach * 0.4);
        }

        private Vec3 at(double along) {
            return start.add(forward.scale(along));
        }

        private double distance(double along) {
            return Math.hypot(along - nearest, offset);
        }

        private double openEnd(double along) {
            return along <= fadeStart ? 1 : Math.max(0, (reach - along) / (reach - fadeStart));
        }

        /** 1 near the camera, 0 from {@code range} blocks on. */
        private double detail(double along, double range) {
            return 1 - EnergyPainter.smooth(0.45, 1, distance(along) / range);
        }

        void draw() {
            // From the outside in. The glow is at least a few pixels wide, so the beam can be seen from far away.
            tube(EnergySprite.HAZE, DEEP_RED, 1.25, 0.42, 7);
            tube(EnergySprite.HAZE, DEEP_RED, 0.62, 0.95, 4);
            flow(EnergySprite.PLASMA, RED, 0.52, 0.95, PLASMA_LENGTH, 0.42);
            flow(EnergySprite.THREADS, LIGHT_RED, 0.40, 0.9, THREADS_LENGTH, -0.23);
            flow(EnergySprite.PULSES, LIGHT_RED, 0.36, 0.8, PULSES_LENGTH, 0.19);
            strands();
            rings();
            tube(EnergySprite.HAZE, LIGHT_RED, 0.24, 0.9, 2.2);
            tube(EnergySprite.BEAM, PINK, 0.125, 0.75, 1.3);
            tube(EnergySprite.BEAM, WHITE, 0.085, 1, 0.9);
            tube(EnergySprite.BEAM, WHITE, 0.060, 1, 0.7);
            muzzle();
            if (impact) impact();
        }

        /** A layer that is the same all along the beam. */
        private void tube(EnergySprite sprite, int colour, double size, double brightness, double minPixels) {
            painter.colour(colour);
            pieces((from, to) -> painter.strip(sprite, at(from), at(to),
                    Math.max(size * width, distance(from) * EnergyPainter.PIXEL * minPixels * strength),
                    Math.max(size * width, distance(to) * EnergyPainter.PIXEL * minPixels * strength), 0, 1,
                    brightness * openEnd(from), brightness * openEnd(to)));
        }

        private interface Piece {
            void draw(double from, double to);
        }

        private void pieces(Piece piece) {
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 1; i < DIVISIONS.length; i++) {
                    double a = Math.clamp(nearest + side * DIVISIONS[i - 1], 0, reach);
                    double b = Math.clamp(nearest + side * DIVISIONS[i], 0, reach);
                    if (a == b) break;
                    // Also split where the open end starts to fade.
                    double from = Math.min(a, b), to = Math.max(a, b);
                    if (from < fadeStart && fadeStart < to) {
                        piece.draw(from, fadeStart);
                        piece.draw(fadeStart, to);
                    } else {
                        piece.draw(from, to);
                    }
                }
            }
        }

        /** A texture that repeats every {@code period} blocks and streams along the beam. */
        private void flow(EnergySprite sprite, int colour, double size, double brightness, double period, double speed) {
            double span = Math.sqrt(Math.max(0, PLASMA_RANGE * PLASMA_RANGE - offset * offset));
            double first = Math.max(0, nearest - span), last = Math.min(reach, nearest + span);
            if (first >= last) return;
            painter.colour(colour);
            double shift = time * speed; // In repetitions.
            double half = period / 2;
            double from = first;
            while (from < last - 1e-6) {
                // Cut where the texture starts over, and half way between.
                double phase = from / period - shift;
                double to = Math.min(last, ((Math.floor(phase * 2 + 1e-6) + 1) / 2 + shift) * period);
                if (to - from < 1e-6) to = Math.min(last, from + half);
                double v0 = phase - Math.floor(phase + 1e-6);
                double v1 = Math.min(1, v0 + (to - from) / period);
                painter.strip(sprite, at(from), at(to), size * width, size * width,
                        (float) Math.max(0, v0), (float) v1,
                        brightness * openEnd(from) * detail(from, PLASMA_RANGE),
                        brightness * openEnd(to) * detail(to, PLASMA_RANGE));
                from = to;
            }
        }

        private void strands() {
            if (offset > DETAIL_RANGE) return;
            double from = Math.max(0, nearest - DETAIL_RANGE), to = Math.min(reach, nearest + DETAIL_RANGE);
            EnergyPainter.Curve light = t -> 0.95 * openEnd(t) * detail(t, DETAIL_RANGE);
            // They leave the muzzle at the core and breathe on their way.
            EnergyPainter.Curve near = t -> width * EnergyPainter.smooth(0, 1.6, t)
                    * (0.31 + 0.05 * Math.sin(t * 0.7 - time * 0.9));
            EnergyPainter.Curve far = t -> width * EnergyPainter.smooth(0, 2.4, t)
                    * (0.50 + 0.07 * Math.sin(t * 0.45 - time * 0.6));
            painter.colour(LIGHT_RED);
            for (int i = 0; i < 3; i++) {
                painter.helix(start, forward, from, to, i * Math.PI * 2 / 3 - time * 0.55, 4.5, near, 0.040, light);
            }
            painter.colour(RED);
            for (int i = 0; i < 2; i++) {
                painter.helix(start, forward, from, to, i * Math.PI + time * 0.35, -7.5, far, 0.032, light);
            }
        }

        private void rings() {
            if (offset > DETAIL_RANGE) return;
            double run = time * 1.8;
            long first = (long) Math.ceil((Math.max(1.2, nearest - DETAIL_RANGE) - run) / RING_SPACING);
            for (long i = first; ; i++) {
                double along = i * RING_SPACING + run;
                if (along > Math.min(reach - 0.3, nearest + DETAIL_RANGE)) return;
                double light = openEnd(along) * detail(along, DETAIL_RANGE) * EnergyPainter.smooth(1.2, 4, along);
                double roll = time * (i % 2 == 0 ? 0.25 : -0.25) + i;
                boolean seal = Math.floorMod(i, 3) == 0;
                painter.colour(RED).disc(seal ? EnergySprite.SIGIL_B : EnergySprite.SEGMENTS, at(along), forward,
                        (seal ? 0.85 : 0.68) * width, roll, light);
                painter.colour(PINK).disc(EnergySprite.RING, at(along), forward, 0.34 * width, 0, light * 0.8);
            }
        }

        private void muzzle() {
            double far = distance(0);
            if (far < 160) {
                painter.colour(RED).disc(EnergySprite.SIGIL_A, at(0.18), forward, 0.95 * width, time * 0.09, strength);
                painter.colour(LIGHT_RED).disc(EnergySprite.SIGIL_B, at(0.50), forward, 0.66 * width, -time * 0.16,
                        strength);
                painter.colour(PINK).disc(EnergySprite.HEXAGON, at(0.80), forward, 0.42 * width, time * 0.24,
                        strength * 0.9);
            }
            double pixels = far * EnergyPainter.PIXEL;
            Vec3 at = at(0.05);
            painter.colour(DEEP_RED).sprite(EnergySprite.GLOW, at, Math.max(1.5, pixels * 14) * width, 0, 0.9);
            painter.colour(LIGHT_RED).sprite(EnergySprite.STREAK, at, 1.9 * width, 0, 0.7 * strength);
            painter.colour(PINK).sprite(EnergySprite.FLARE, at, 0.95 * width, time * 0.05, 0.9 * strength);
            painter.colour(WHITE).sprite(EnergySprite.CORE, at, 0.27 * width, 0, 1);
        }

        private void impact() {
            Vec3 end = at(reach);
            Vec3 toCamera = camera.subtract(end);
            double far = toCamera.length();
            // In front of the surface, so that the light is not cut off by it.
            if (far > 1) end = end.add(toCamera.scale(Math.min(0.6, far / 2) / far));
            double scale = width * Math.max(1, far * EnergyPainter.PIXEL * 8);
            double shake = 1 + 0.18 * Math.sin(time * 3.7) + 0.12 * Math.sin(time * 7.9);
            painter.colour(DEEP_RED).sprite(EnergySprite.GLOW, end, 3.0 * scale * shake, 0, 0.95);
            painter.colour(RED).sprite(EnergySprite.GLOW, end, 1.6 * scale, 0, 0.9);
            painter.colour(LIGHT_RED).sprite(EnergySprite.STREAK, end, 3.4 * scale * shake, 0, 0.8);
            painter.colour(PINK).sprite(EnergySprite.FLARE, end, 2.0 * scale * shake, time * 0.31, 1);
            painter.colour(LIGHT_RED).sprite(EnergySprite.FLARE, end, 1.5 * scale, -time * 0.47, 0.9);
            painter.colour(WHITE).sprite(EnergySprite.CORE, end, 0.45 * scale * shake, 0, 1);
        }
    }
}

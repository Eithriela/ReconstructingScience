package com.eithriela.reconstructingscience.client.weapon;

import com.eithriela.reconstructingscience.block.weapon.WeaponBlockEntity;
import com.eithriela.reconstructingscience.network.PhotonShotPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A Photon Cannon's shot: a drop of white light in a red shell, with seals turning around it, strands wound along its
 * tail and a trail that stays in the air for a moment. One particle draws all of it.
 */
final class PhotonBoltParticle extends EnergyParticle {
    private static final int DEEP_RED = 0xFF140A;
    private static final int RED = 0xFF2A16;
    private static final int LIGHT_RED = 0xFF5A3C;
    private static final int PINK = 0xFFB4A0;
    private static final int WHITE = 0xFFFFFF;

    /** How long the trail glows, in ticks. */
    private static final double TRAIL_TIME = 11;
    /** Ticks over which the shot moves from where the client sees the muzzle to where the server had it. */
    private static final double BLEND_TIME = 6;
    private static final int TRAIL_PIECES = 14;

    private final Vec3 origin;
    private final Vec3 direction;
    private final double speed;
    /** From the server's muzzle to the one on the client's screen. */
    private final Vec3 offset;
    /** How far from the origin the shot ends. */
    private double end = WeaponBlockEntity.RANGE;

    PhotonBoltParticle(ClientLevel level, PhotonShotPayload payload, Vec3 muzzle) {
        super(level, payload.origin(), Vec3.ZERO, 0);
        origin = payload.origin();
        direction = new Vec3(payload.direction()).normalize();
        speed = Math.max(1, payload.speed());
        offset = muzzle.subtract(origin);
        lifetime = (int) Math.ceil(end / speed + TRAIL_TIME) + 1;
    }

    /** The shot hit something here. */
    void hit(Vec3 position) {
        end = Math.clamp(position.subtract(origin).dot(direction), 0, WeaponBlockEntity.RANGE);
        lifetime = Math.min(lifetime, (int) Math.ceil(Math.max(age, end / speed) + TRAIL_TIME) + 1);
    }

    private boolean isFlying(double time) {
        return time * speed < end;
    }

    private Vec3 at(double along) {
        double blend = 1 - EnergyPainter.smooth(0, BLEND_TIME * speed, along);
        return origin.add(direction.scale(along)).add(offset.scale(blend));
    }

    @Override
    public void tick() {
        if (age++ >= lifetime) {
            remove();
            return;
        }
        double from = (age - 1) * speed, to = Math.min(age * speed, end);
        if (from >= to) return;
        // Embers left along the way.
        Minecraft mc = Minecraft.getInstance();
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        double fall = WeaponEffects.fall(level) * 0.15;
        for (double along = from + random.nextDouble() * 1.6; along < to; along += 1 + random.nextDouble() * 1.8) {
            Vec3 position = at(along);
            if (position.distanceToSqr(camera) > 96 * 96) continue;
            Vec3 velocity = direction.scale(0.15 * random.nextDouble()).add(Vec3.ZERO.offsetRandom(random, 0.14f));
            mc.particleEngine.add(new SpriteParticle(level, EnergySprite.CORE, position.offsetRandom(random, 0.4f),
                    velocity, 8 + random.nextInt(18)).size(0.075, 0.012).colour(0xFFA890, 0xFF1006)
                    .physics(0.93, fall));
        }
    }

    @Override
    protected double reach() {
        return WeaponBlockEntity.RANGE;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        double time = age + partialTick;
        double head = Math.min(time * speed, end), tail = Math.max(0, (time - TRAIL_TIME) * speed);
        return new AABB(at(Math.min(tail, head)), at(head)).inflate(12);
    }

    @Override
    protected void draw(EnergyPainter painter, float partialTick) {
        double time = age + partialTick;
        double head = Math.min(time * speed, end);
        // At the end of the range the shot dies away.
        double strength = 1 - EnergyPainter.smooth(WeaponBlockEntity.RANGE - 60, WeaponBlockEntity.RANGE, head);
        drawTrail(painter, time, head);
        if (isFlying(time) && strength > 0) drawBolt(painter, time, head, strength);
    }

    /** How bright the trail still is, where the shot passed at {@code along} blocks. */
    private double trailLight(double time, double along) {
        double left = 1 - (time - along / speed) / TRAIL_TIME;
        return left <= 0 ? 0 : left * left
                * (1 - EnergyPainter.smooth(WeaponBlockEntity.RANGE - 80, WeaponBlockEntity.RANGE, along));
    }

    private void drawTrail(EnergyPainter painter, double time, double head) {
        double tail = Math.max(0, (time - TRAIL_TIME) * speed);
        if (tail >= head) return;
        double piece = (head - tail) / TRAIL_PIECES;
        for (int i = 0; i < TRAIL_PIECES; i++) {
            double a = tail + i * piece, b = a + piece;
            Vec3 from = at(a), to = at(b);
            double lightA = trailLight(time, a), lightB = trailLight(time, b);
            double pixelsA = painter.camera().distanceTo(from) * EnergyPainter.PIXEL;
            double pixelsB = painter.camera().distanceTo(to) * EnergyPainter.PIXEL;
            // It spreads as it fades.
            double wideA = 0.35 + 0.55 * (1 - lightA), wideB = 0.35 + 0.55 * (1 - lightB);
            painter.colour(DEEP_RED).strip(EnergySprite.HAZE, from, to, Math.max(wideA, pixelsA * 5),
                    Math.max(wideB, pixelsB * 5), 0, 1, lightA * 0.8, lightB * 0.8);
            painter.colour(LIGHT_RED).strip(EnergySprite.THREAD, from, to, Math.max(0.10, pixelsA * 2),
                    Math.max(0.10, pixelsB * 2), 0, 1, lightA * 0.8, lightB * 0.8);
        }
        // Two strands that unwind as the trail fades, near the camera.
        Vec3 camera = painter.camera();
        double nearest = camera.subtract(origin).dot(direction);
        double from = Math.max(tail, nearest - 48), to = Math.min(head, nearest + 48);
        if (from >= to || camera.distanceTo(at(Math.clamp(nearest, 0, end))) > 48) return;
        Vec3 shift = at((from + to) / 2).subtract(origin.add(direction.scale((from + to) / 2)));
        painter.colour(RED);
        for (int i = 0; i < 2; i++) {
            painter.helix(origin.add(shift), direction, from, to, i * Math.PI, 6,
                    t -> 0.22 + 0.45 * (1 - trailLight(time, t)), 0.045,
                    t -> trailLight(time, t) * 0.9 * (1 - EnergyPainter.smooth(20, 48, Math.abs(t - nearest))));
        }
    }

    private void drawBolt(EnergyPainter painter, double time, double head, double strength) {
        Vec3 tip = at(head);
        double distance = painter.camera().distanceTo(tip);
        // Seen from far away it is drawn larger, or it would vanish.
        double scale = strength * Math.clamp(distance * EnergyPainter.PIXEL * 9, 1, 4);
        // It grows out of the muzzle.
        double length = Math.min(1, head / 7);
        double pulse = 1 + 0.08 * Math.sin(time * 4.4);

        drop(painter, DEEP_RED, tip, 9.0 * length, 1.25 * scale * pulse, 0.85);
        drop(painter, RED, tip, 7.0 * length, 0.80 * scale, 0.95);
        drop(painter, LIGHT_RED, tip, 5.5 * length, 0.50 * scale * pulse, 0.95);
        drop(painter, WHITE, tip, 4.4 * length, 0.30 * scale, 1);
        drop(painter, WHITE, tip, 3.4 * length, 0.22 * scale, 1);

        if (distance < 140) {
            ring(painter, EnergySprite.SIGIL_A, RED, head - 0.5, 1.05 * scale, time * 0.45);
            ring(painter, EnergySprite.SEGMENTS, LIGHT_RED, head - 1.5, 0.82 * scale, -time * 0.70);
            ring(painter, EnergySprite.SIGIL_B, RED, head - 2.6, 0.70 * scale, time * 0.60);
            ring(painter, EnergySprite.RING, PINK, head - 3.6, 0.46 * scale, 0);
            ring(painter, EnergySprite.HEXAGON, RED, head - 4.6, 0.36 * scale, -time * 0.8);
        }
        if (distance < 72) {
            double coil = 8 * length;
            painter.colour(PINK);
            for (int i = 0; i < 3; i++) {
                painter.helix(tip.subtract(direction.scale(coil)), direction, 0, coil,
                        i * Math.PI * 2 / 3 - time * 1.3, 3.4,
                        t -> scale * (0.10 + 0.42 * t / Math.max(coil, 0.01)), 0.038,
                        t -> t / Math.max(coil, 0.01));
            }
        }

        painter.colour(DEEP_RED).sprite(EnergySprite.GLOW, tip, 2.6 * scale * pulse, 0, 0.85);
        painter.colour(LIGHT_RED).sprite(EnergySprite.STREAK, tip, 2.8 * scale, 0, 0.75);
        painter.colour(PINK).sprite(EnergySprite.FLARE, tip, 1.7 * scale * pulse, time * 0.2, 1);
        painter.colour(WHITE).sprite(EnergySprite.CORE, tip, 0.38 * scale, 0, 1);
    }

    private void drop(EnergyPainter painter, int colour, Vec3 tip, double length, double size, double brightness) {
        // The head of the drop in the texture is a little behind its end.
        painter.colour(colour).strip(EnergySprite.BOLT, tip.subtract(direction.scale(length)),
                tip.add(direction.scale(length * 0.16)), size, size, 0, 1, brightness, brightness);
    }

    private void ring(EnergyPainter painter, EnergySprite sprite, int colour, double along, double size, double roll) {
        if (along > 0) painter.colour(colour).disc(sprite, at(along), direction, size, roll, 0.95);
    }
}

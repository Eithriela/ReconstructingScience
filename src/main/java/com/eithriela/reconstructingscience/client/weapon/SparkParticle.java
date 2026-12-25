package com.eithriela.reconstructingscience.client.weapon;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/** A flying spark: a streak along its path, white-hot at first, then red. */
final class SparkParticle extends EnergyParticle {
    private static final int HOT = 0xFFE6DC;
    private static final int WARM = 0xFF3A1E;
    private static final int COLD = 0x8C0602;

    private final double size;

    SparkParticle(ClientLevel level, Vec3 position, Vec3 velocity, double size, double fall, int lifetime) {
        super(level, position, velocity, lifetime);
        this.size = size;
        this.fall = fall;
        drag = 0.93;
    }

    @Override
    protected double reach() {
        return 3;
    }

    @Override
    protected void draw(EnergyPainter painter, float partialTick) {
        float t = progress(partialTick);
        Vec3 head = position(partialTick);
        Vec3 velocity = new Vec3(xd, yd, zd);
        double speed = velocity.length();
        if (speed < 1e-4) return;
        // Not longer than the way it has come: the streak would reach behind the place it was thrown from.
        double length = Math.min(Math.clamp(speed * 1.6, size * 2, 2.5), speed * (age + partialTick));
        Vec3 tail = head.subtract(velocity.scale(length / speed));
        double light = 1 - t * t;
        double width = size * (1 - 0.6 * t);
        painter.colour(t < 0.35f ? mix(HOT, WARM, t / 0.35f) : mix(WARM, COLD, (t - 0.35f) / 0.65f));
        painter.strip(EnergySprite.SPARK, tail, head, width, width, 0, 1, light, light);
        painter.colour(WARM).sprite(EnergySprite.GLOW, head, width * 3.2, 0, light * 0.45);
    }
}

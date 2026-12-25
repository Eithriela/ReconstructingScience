package com.eithriela.reconstructingscience.client.weapon;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/** A small lightning bolt that jumps to a new path every other tick. */
final class ArcParticle extends EnergyParticle {
    private static final int JOINTS = 7;

    private final Vec3 span;
    private final double size;
    private final Vec3[] joints = new Vec3[JOINTS + 1];

    /** @param span from the start of the arc to its end */
    ArcParticle(ClientLevel level, Vec3 position, Vec3 span, double size, int lifetime) {
        super(level, position, Vec3.ZERO, lifetime);
        this.span = span;
        this.size = size;
        jump();
    }

    private void jump() {
        double spread = span.length() / JOINTS * 0.75;
        for (int i = 0; i <= JOINTS; i++) {
            Vec3 joint = span.scale((double) i / JOINTS);
            joints[i] = i == 0 ? joint : joint.offsetRandom(random, (float) (2 * spread));
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (age % 2 == 0) jump();
    }

    @Override
    protected double reach() {
        return span.length() * 1.5;
    }

    @Override
    protected void draw(EnergyPainter painter, float partialTick) {
        double light = 1 - progress(partialTick);
        Vec3 start = position(partialTick);
        for (int i = 0; i < JOINTS; i++) {
            Vec3 from = start.add(joints[i]), to = start.add(joints[i + 1]);
            double thinFrom = 1 - 0.8 * i / JOINTS, thinTo = 1 - 0.8 * (i + 1) / JOINTS;
            painter.colour(0xFF2412).strip(EnergySprite.HAZE, from, to, size * 5 * thinFrom, size * 5 * thinTo, 0, 1,
                    light * 0.7, light * 0.7);
            painter.colour(0xFFDCD2).strip(EnergySprite.THREAD, from, to, size * thinFrom, size * thinTo, 0, 1,
                    light, light);
        }
    }
}

package com.eithriela.reconstructingscience.client.weapon;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** One {@link EnergySprite} that grows or shrinks, turns, changes colour and fades out. */
final class SpriteParticle extends EnergyParticle {
    private final EnergySprite sprite;
    private double sizeFrom = 1;
    private double sizeTo = 1;
    private int colourFrom = 0xFFFFFF;
    private int colourTo = 0xFFFFFF;
    private float brightness = 1;
    private double angle;
    private double spin;
    /** The direction a flat shape faces, or null if it always faces the camera. */
    @Nullable
    private Vec3 normal;

    SpriteParticle(ClientLevel level, EnergySprite sprite, Vec3 position, Vec3 velocity, int lifetime) {
        super(level, position, velocity, lifetime);
        this.sprite = sprite;
    }

    SpriteParticle size(double from, double to) {
        sizeFrom = from;
        sizeTo = to;
        return this;
    }

    SpriteParticle colour(int from, int to) {
        colourFrom = from;
        colourTo = to;
        return this;
    }

    SpriteParticle brightness(double value) {
        brightness = (float) value;
        return this;
    }

    /** @param spin radians per tick */
    SpriteParticle roll(double angle, double spin) {
        this.angle = angle;
        this.spin = spin;
        return this;
    }

    SpriteParticle flat(Vec3 normal) {
        this.normal = normal;
        return this;
    }

    SpriteParticle physics(double drag, double fall) {
        this.drag = drag;
        this.fall = fall;
        return this;
    }

    @Override
    protected double reach() {
        return Math.max(sizeFrom, sizeTo) * 1.5;
    }

    @Override
    protected void draw(EnergyPainter painter, float partialTick) {
        float t = progress(partialTick);
        // Fast at first, like everything an explosion throws.
        double grown = 1 - (1 - t) * (1 - t) * (1 - t);
        double size = Mth.lerp(grown, sizeFrom, sizeTo);
        double light = brightness * (1 - t * t);
        double roll = angle + spin * (age + partialTick);
        painter.colour(mix(colourFrom, colourTo, (float) Math.sqrt(t)));
        if (normal == null) {
            painter.sprite(sprite, position(partialTick), size, roll, light);
        } else {
            painter.disc(sprite, position(partialTick), normal, size, roll, light);
        }
    }
}

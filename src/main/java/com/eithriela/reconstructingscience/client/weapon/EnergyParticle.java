package com.eithriela.reconstructingscience.client.weapon;

import com.eithriela.reconstructingscience.compat.subtleeffects.SubtleEffectsCompat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * A particle of the weapons' effects. It flies through blocks: there are many of them, they live shortly, and Sable
 * makes checking particles for collisions expensive.
 */
abstract class EnergyParticle extends Particle {
    /** Speed kept each tick. */
    protected double drag = 1;
    /** Speed gained downwards each tick. */
    protected double fall;
    /** The weapon whose muzzle the particle moves with, or null. */
    @Nullable
    private BlockPos weapon;
    /** Where that muzzle was when the particle appeared, and how far it has moved since. */
    private Vec3 muzzleStart = Vec3.ZERO;
    private Vec3 muzzleMoved = Vec3.ZERO;

    protected EnergyParticle(ClientLevel level, Vec3 position, Vec3 velocity, int lifetime) {
        super(level, position.x, position.y, position.z);
        this.lifetime = Math.max(1, lifetime);
        xd = velocity.x;
        yd = velocity.y;
        zd = velocity.z;
        hasPhysics = false;
        SubtleEffectsCompat.ignoreCulling(this);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return EnergyRenderType.GLOW;
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        yd -= fall;
        x += xd;
        y += yd;
        z += zd;
        xd *= drag;
        yd *= drag;
        zd *= drag;
    }

    /**
     * Makes the particle move with a weapon's barrel, on top of its own speed: otherwise a fast ship would leave the
     * flash of its own weapons behind, or fly the pilot through it.
     *
     * @param muzzle where the weapon's muzzle is now
     */
    void attach(BlockPos weapon, Vec3 muzzle) {
        this.weapon = weapon;
        muzzleStart = muzzle;
    }

    protected Vec3 position(float partialTick) {
        if (weapon != null) {
            Muzzle muzzle = Muzzle.of(level, weapon, partialTick);
            if (muzzle != null) muzzleMoved = muzzle.position().subtract(muzzleStart);
        }
        return muzzleMoved.add(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y), Mth.lerp(partialTick, zo, z));
    }

    /** How much of its life is over, from 0 to 1. */
    protected float progress(float partialTick) {
        return Math.clamp((age + partialTick) / (lifetime + 1), 0f, 1f);
    }

    /** The largest distance from its position at which the particle draws something. */
    protected abstract double reach();

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        return AABB.ofSize(position(partialTick), 0, 0, 0).inflate(reach());
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        draw(new EnergyPainter(buffer, camera, false), partialTick);
    }

    protected abstract void draw(EnergyPainter painter, float partialTick);

    /** Blends two colours. */
    protected static int mix(int from, int to, float t) {
        int r = Mth.lerpInt(t, from >> 16 & 255, to >> 16 & 255);
        int g = Mth.lerpInt(t, from >> 8 & 255, to >> 8 & 255);
        int b = Mth.lerpInt(t, from & 255, to & 255);
        return r << 16 | g << 8 | b;
    }
}

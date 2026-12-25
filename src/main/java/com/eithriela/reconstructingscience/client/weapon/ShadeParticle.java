package com.eithriela.reconstructingscience.client.weapon;

import com.eithriela.reconstructingscience.compat.subtleeffects.SubtleEffectsCompat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.world.phys.AABB;

/** Draws the {@link EnergyRenderType#SHADE} under another particle, for as long as that one lives. */
final class ShadeParticle extends Particle {
    private final EnergyParticle source;

    ShadeParticle(ClientLevel level, EnergyParticle source) {
        super(level, source.getPos().x, source.getPos().y, source.getPos().z);
        this.source = source;
        SubtleEffectsCompat.ignoreCulling(this);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return EnergyRenderType.SHADE;
    }

    @Override
    public void tick() {
        if (!source.isAlive()) remove();
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        return source.getRenderBoundingBox(partialTick);
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        if (source.isAlive()) source.draw(new EnergyPainter(buffer, camera, true), partialTick);
    }
}

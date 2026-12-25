package com.eithriela.reconstructingscience.client.weapon;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;

/** How the weapons' particles are drawn: first the {@link #SHADE} of all of them, then their {@link #GLOW}. */
final class EnergyRenderType implements ParticleRenderType {
    /**
     * Light, added to what is behind it.
     * <p>
     * It uses the shader of glowing entity eyes, not the one of particles. With a shader pack, that is the program for
     * things that shine by themselves: it adds no lighting, shadow or fog, and its brightness is not limited to 1, so
     * where layers overlap they get bright enough for bloom. Packs treat ordinary particles as lit by the world
     * instead, and guess from the colour which ones should glow.
     */
    static final EnergyRenderType GLOW = new EnergyRenderType(false);
    /**
     * A soft darkening of the background under the red light. Red added to a bright sky gives pink, not red. This has
     * to be a pass of its own: Iris only lets the program of the glow add light.
     */
    static final EnergyRenderType SHADE = drawnBefore(GLOW);
    private static final ResourceLocation TEXTURE = ReconstructingScience.id("textures/effect/energy.png");

    private final boolean shade;

    private EnergyRenderType(boolean shade) {
        this.shade = shade;
    }

    /** NeoForge draws the particle types of mods in the order of their identity hash codes. */
    private static EnergyRenderType drawnBefore(EnergyRenderType other) {
        EnergyRenderType type;
        do {
            type = new EnergyRenderType(true);
        } while (System.identityHashCode(type) >= System.identityHashCode(other));
        return type;
    }

    @Override
    public BufferBuilder begin(Tesselator tesselator, TextureManager textureManager) {
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.setShaderTexture(0, TEXTURE);
        if (shade) {
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getParticleShader);
            return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        }
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getRendertypeEyesShader);
        return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
    }

    @Override
    public String toString() {
        return shade ? "RECONSTRUCTINGSCIENCE_ENERGY_SHADE" : "RECONSTRUCTINGSCIENCE_ENERGY_GLOW";
    }
}

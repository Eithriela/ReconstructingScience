package com.eithriela.reconstructingscience.compat.subtleeffects;

import com.mojang.logging.LogUtils;
import net.minecraft.client.particle.Particle;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;

/**
 * Keeps the mod Subtle Effects from hiding particles that are still in view. It skips every particle whose position is
 * out of view or more than 80 blocks away (its {@code particleRenderDistance}). A laser beam is one particle up to 400
 * blocks long, whose position is only its start.
 */
public final class SubtleEffectsCompat {
    /** The method that Subtle Effects adds to every particle to exempt it. Null without the mod. */
    @Nullable
    private static final Method IGNORE_CULLING = find();

    private SubtleEffectsCompat() {
    }

    @Nullable
    private static Method find() {
        try {
            return Particle.class.getMethod("subtleEffects$ignoresCulling");
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /** Leaves it to the game alone to decide whether the particle is in view. */
    public static void ignoreCulling(Particle particle) {
        if (IGNORE_CULLING == null) return;
        try {
            IGNORE_CULLING.invoke(particle);
        } catch (ReflectiveOperationException e) {
            LogUtils.getLogger().debug("Could not exempt a particle from Subtle Effects' culling", e);
        }
    }
}

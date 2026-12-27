package com.eithriela.reconstructingscience.mixin;

import dev.propulsionteam.propulsionsimulated.particles.ParticleCollision;
import dev.propulsionteam.propulsionsimulated.particles.ParticleCollisionMath;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Makes the exhaust of Create Propulsion's thrusters cheap where there is nothing to hit.
 *
 * <p>Each exhaust particle looks at every block on its way, each tick. The exhaust of a fast or spinning ship moves many
 * blocks per tick, which took most of the client's time: the frame rate fell to a few frames per second. In space
 * nearly all of those blocks are air, which whole chunk sections know about themselves. The result stays the same.
 */
@Mixin(value = ParticleCollision.class, remap = false)
public abstract class ParticleCollisionMixin {
    @Inject(method = "scan", at = @At("HEAD"), cancellable = true, require = 0)
    private static void reconstructingscience$skipEmptySections(
            Level level, Vector3d start, Vector3d movement, double radius, AABB bounds, int minY, int maxY,
            CallbackInfoReturnable<ParticleCollisionMath.Hit> cir) {
        if (reconstructingscience$isEmpty(level, bounds, minY, maxY)) cir.setReturnValue(null);
    }

    @Unique
    private static boolean reconstructingscience$isEmpty(Level level, AABB bounds, int minY, int maxY) {
        int bottom = Math.max(level.getMinSection(), SectionPos.blockToSectionCoord(Math.max(minY, Mth.floor(bounds.minY))));
        int top = Math.min(level.getMaxSection() - 1, SectionPos.blockToSectionCoord(Math.min(maxY, Mth.floor(bounds.maxY))));
        if (bottom > top) return true;

        int maxX = SectionPos.blockToSectionCoord(Mth.floor(bounds.maxX));
        int maxZ = SectionPos.blockToSectionCoord(Mth.floor(bounds.maxZ));
        for (int x = SectionPos.blockToSectionCoord(Mth.floor(bounds.minX)); x <= maxX; x++) {
            for (int z = SectionPos.blockToSectionCoord(Mth.floor(bounds.minZ)); z <= maxZ; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (int y = bottom; y <= top; y++) {
                    if (!chunk.getSection(chunk.getSectionIndexFromSectionY(y)).hasOnlyAir()) return false;
                }
            }
        }
        return true;
    }
}

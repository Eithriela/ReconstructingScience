package com.eithriela.reconstructingscience.compat.oreexcavation;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.space.asteroid.AsteroidField;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gives one chunk of every ice asteroid a metallic hydrogen vein. Create: Ore Excavation (optional) decides which vein
 * a chunk has in {@code pick}, the first time something asks, and then saves it with the chunk. The vein is the same one
 * that also generates at random in space ({@code recipe/ore_vein_type/space_metallic_hydrogen.json}).
 * <p>
 * {@link Pseudo}, and in its own non-required mixin config, like {@link VeinRecipeMixin}.
 */
@Pseudo
@Mixin(targets = "com.tom.createores.OreVeinGenerator", remap = false)
public abstract class OreVeinGeneratorMixin {
    @Unique
    private static final ResourceLocation reconstructingscience$HYDROGEN_VEIN =
            ReconstructingScience.id("ore_vein_type/space_metallic_hydrogen");

    @Inject(method = "pick", at = @At("HEAD"), cancellable = true)
    private static void reconstructingscience$iceAsteroidVein(LevelChunk chunk, CallbackInfoReturnable<RecipeHolder<?>> cir) {
        if (!(chunk.getLevel() instanceof ServerLevel level)) {
            return;
        }
        AsteroidField asteroids = AsteroidField.of(level);
        if (asteroids != null && asteroids.hasHydrogenVein(chunk.getPos())) {
            level.getRecipeManager().byKey(reconstructingscience$HYDROGEN_VEIN).ifPresent(cir::setReturnValue);
        }
    }
}

package com.eithriela.reconstructingscience.compat.iris;

import com.eithriela.reconstructingscience.client.PlanetSky;
import com.eithriela.reconstructingscience.client.ShaderPipelines;
import com.eithriela.reconstructingscience.space.ModSpace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Keeps Iris's shader pipeline when a ship warps between star systems. On every dimension change Iris compares
 * {@code Iris.getCurrentDimension()} with the previous dimension by reference and, if they differ, destroys its
 * pipeline and compiles a new one, which freezes the game for a second or more. For a dimension listed in the pack's
 * {@code dimension.properties}, {@code getCurrentDimension()} returns a new id object on every call, so this happens
 * even between two dimensions that the pack draws with the same programs. The shader pack draws every star system
 * with one folder ({@code world_rs_space}), so here every space dimension drawn from the same folder gets the same
 * id object: the one of the first such dimension ({@link ShaderPipelines#oneIdPerSpaceFolder}). Iris then sees no
 * dimension change, and its pipeline (which only depends on that folder) stays.
 *
 * <p>Generated planets get the Overworld's id, so they are drawn with its pipeline and share it.
 *
 * <p>Iris is optional, so this mixin is in its own non-required config, names its target by string and is
 * {@link Pseudo}: without Iris it is skipped.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
public abstract class IrisCurrentDimensionMixin {
    @Shadow(remap = false)
    public static Optional<?> getCurrentPack() {
        throw new AssertionError();
    }

    @Inject(method = "getCurrentDimension", at = @At("RETURN"), cancellable = true, remap = false)
    private static void reconstructingscience$oneIdPerSpaceFolder(CallbackInfoReturnable<Object> cir) {
        ClientLevel level = Minecraft.getInstance().level;
        Object id = cir.getReturnValue();
        if (level == null || id == null) {
            return;
        }
        if (PlanetSky.isPlanet(level)) {
            Object overworld = ShaderPipelines.overworldId();
            if (overworld != null) {
                cir.setReturnValue(overworld);
            }
            return;
        }
        if (!ModSpace.isSpace(level)) {
            return;
        }
        Object pack = getCurrentPack().orElse(null);
        if (pack != null) {
            cir.setReturnValue(ShaderPipelines.oneIdPerSpaceFolder(id, pack));
        }
    }
}

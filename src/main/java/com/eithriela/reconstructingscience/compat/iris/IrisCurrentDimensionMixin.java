package com.eithriela.reconstructingscience.compat.iris;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.space.ModSpace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Keeps Iris's shader pipeline when a ship warps between star systems. On every dimension change Iris compares
 * {@code Iris.getCurrentDimension()} with the previous dimension by reference and, if they differ, destroys its
 * pipeline and compiles a new one, which freezes the game for a second or more. For a dimension listed in the pack's
 * {@code dimension.properties}, {@code getCurrentDimension()} returns a new id object on every call, so this happens
 * even between two dimensions that the pack draws with the same programs. The shader pack draws every star system
 * with one folder ({@code world_rs_space}), so here every space dimension drawn from the same folder gets the same
 * id object: the one of the first such dimension. Iris then sees no dimension change, and its pipeline (which only
 * depends on that folder) stays.
 *
 * <p>Iris is optional, so this mixin is in its own non-required config, names its target by string and is
 * {@link Pseudo}: without Iris it is skipped.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
public abstract class IrisCurrentDimensionMixin {
    /** The id object handed out for each shader folder that draws space dimensions. */
    @Unique
    private static final Map<String, Object> reconstructingscience$idByFolder = new HashMap<>();
    @Unique
    private static Method reconstructingscience$getDimensionMap;
    /** Set if Iris has changed and its dimension map can no longer be read: then Iris behaves as it does without this. */
    @Unique
    private static boolean reconstructingscience$failed;

    @Shadow(remap = false)
    public static Optional<?> getCurrentPack() {
        throw new AssertionError();
    }

    @Inject(method = "getCurrentDimension", at = @At("RETURN"), cancellable = true, remap = false)
    private static void reconstructingscience$oneIdPerSpaceFolder(CallbackInfoReturnable<Object> cir) {
        ClientLevel level = Minecraft.getInstance().level;
        Object id = cir.getReturnValue();
        if (reconstructingscience$failed || level == null || id == null || !ModSpace.isSpace(level)) {
            return;
        }
        Object pack = getCurrentPack().orElse(null);
        if (pack == null) {
            return;
        }
        try {
            if (reconstructingscience$getDimensionMap == null) {
                reconstructingscience$getDimensionMap = pack.getClass().getMethod("getDimensionMap");
            }
            Object folder = ((Map<?, ?>) reconstructingscience$getDimensionMap.invoke(pack)).get(id);
            if (folder != null) {
                // The pack is reloaded with a new dimension map when it changes; the folder names stay meaningful.
                cir.setReturnValue(reconstructingscience$idByFolder.computeIfAbsent(folder.toString(), f -> id));
            }
        } catch (ReflectiveOperationException | ClassCastException e) {
            ReconstructingScience.LOGGER.warn("Could not read Iris's dimension map; Iris will reload its shaders between star systems", e);
            reconstructingscience$failed = true;
        }
    }
}

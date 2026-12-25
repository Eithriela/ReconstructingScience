package com.eithriela.reconstructingscience.mixin;

import com.eithriela.reconstructingscience.planet.PlanetLevels;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Creates a planet's dimension when something asks the server for it: a player who logged out there and joins again, a
 * bed, a command. Without this, vanilla would send such a player to the overworld, because planets only get their
 * dimension when they are needed ({@link PlanetLevels}).
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
    @Inject(method = "getLevel", at = @At("RETURN"), cancellable = true)
    private void reconstructingscience$createPlanet(ResourceKey<Level> dimension, CallbackInfoReturnable<ServerLevel> cir) {
        if (cir.getReturnValue() == null && dimension != null && PlanetLevels.isPlanet(dimension)) {
            cir.setReturnValue(PlanetLevels.getOrCreate((MinecraftServer) (Object) this, dimension));
        }
    }
}

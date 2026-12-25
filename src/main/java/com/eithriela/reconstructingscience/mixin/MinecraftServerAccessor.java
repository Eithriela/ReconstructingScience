package com.eithriela.reconstructingscience.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.concurrent.Executor;

/** What {@code planet.PlanetLevels} needs from the server to create a dimension while it runs. */
@Mixin(MinecraftServer.class)
public interface MinecraftServerAccessor {
    @Accessor("executor")
    Executor reconstructingscience$executor();

    @Accessor("storageSource")
    LevelStorageSource.LevelStorageAccess reconstructingscience$storageSource();
}

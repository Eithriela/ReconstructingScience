package com.eithriela.reconstructingscience.mixin;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Lets {@link com.eithriela.reconstructingscience.space.SubLevelTransfer} send a ship that just arrived in a level to
 * the players there at once, the way Sable does on that level's next tick. Lets
 * {@link com.eithriela.reconstructingscience.planet.PlanetLevels} number a new level's movement updates like the others'.
 */
@Mixin(value = SubLevelTrackingSystem.class, remap = false)
public interface SubLevelTrackingSystemAccessor {
    /** Sub-levels added since the last tick, to send to the players in range on the next one. */
    @Accessor(value = "additionQueue", remap = false)
    List<SubLevel> reconstructingscience$additionQueue();

    /** Adds the players within Sable's tracking range of {@code position} to {@code tracking}. */
    @Invoker(value = "collectPlayers", remap = false)
    void reconstructingscience$collectPlayers(Vector3d position, Collection<UUID> tracking);

    /** Sends a sub-level, its plot chunks and its finalization to one player. */
    @Invoker(value = "sendFullSync", remap = false)
    void reconstructingscience$sendFullSync(ServerPlayer player, ServerSubLevel subLevel,
                                            @Nullable CustomPacketPayload extraPacket);

    /** Sets the number of the level's next movement update. Clients ignore updates with a lower number than the last. */
    @Accessor(value = "interpolationTick", remap = false)
    void reconstructingscience$setInterpolationTick(int tick);
}

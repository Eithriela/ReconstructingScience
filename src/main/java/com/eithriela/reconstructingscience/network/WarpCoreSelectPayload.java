package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.warp.WarpCoreBlockEntity;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import com.eithriela.reconstructingscience.space.ModSpace;
import dev.ryanhcode.sable.Sable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client to server: a star system was selected in the Warp Core GUI. */
public record WarpCoreSelectPayload(BlockPos pos, ResourceLocation system) implements CustomPacketPayload {
    public static final Type<WarpCoreSelectPayload> TYPE = new Type<>(ReconstructingScience.id("warp_core_select"));
    public static final StreamCodec<ByteBuf, WarpCoreSelectPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, WarpCoreSelectPayload::pos,
            ResourceLocation.STREAM_CODEC, WarpCoreSelectPayload::system,
            WarpCoreSelectPayload::new);

    /** How far from the Warp Core the GUI keeps working, in blocks. */
    private static final double MAX_DISTANCE = 10;

    @Override
    public Type<WarpCoreSelectPayload> type() {
        return TYPE;
    }

    static void handle(WarpCoreSelectPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        BlockPos pos = payload.pos();
        // The core may be on a ship, whose blocks are stored far from where the ship really is.
        double distanceSquared = Sable.HELPER.distanceSquaredWithSubLevels(player.level(), player.getEyePosition(),
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (distanceSquared > MAX_DISTANCE * MAX_DISTANCE) return;
        if (!(ThrusterDriver.blockEntityAt(player.level(), pos) instanceof WarpCoreBlockEntity core)) return;
        ResourceKey<Level> system = ResourceKey.create(Registries.DIMENSION, payload.system());
        ServerLevel target = player.server.getLevel(system);
        if (target == null || !ModSpace.isSpace(target)) return;
        core.setDestination(system);
    }
}

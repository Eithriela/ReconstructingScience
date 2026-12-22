package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.client.ClientHooks;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Vector3f;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server to client: the hyperspace jump of the warping ship the player is aboard (see
 * {@link com.eithriela.reconstructingscience.space.WarpDrive}).
 *
 * @param stage        what happened
 * @param elapsedTicks for {@link Stage#START}: how many ticks ago the warp began, so a player who boards late joins
 *                     the animation where it is
 * @param ship         the sub-levels of the warping ship, which stay visible in front of hyperspace
 * @param axis         for {@link Stage#START}: the direction the jump heads in the world, a unit vector, fixed when the
 *                     warp began. The animation is centred on it.
 * @param destination  for {@link Stage#START}: the star system the ship is heading for, so that the client can prepare
 *                     its nebula on the way
 */
public record HyperspacePayload(Stage stage, int elapsedTicks, List<UUID> ship, Vector3f axis,
                                Optional<ResourceKey<Level>> destination) implements CustomPacketPayload {
    public static final Type<HyperspacePayload> TYPE = new Type<>(ReconstructingScience.id("hyperspace"));
    public static final StreamCodec<ByteBuf, HyperspacePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.idMapper(i -> Stage.values()[i], Stage::ordinal), HyperspacePayload::stage,
            ByteBufCodecs.VAR_INT, HyperspacePayload::elapsedTicks,
            UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()), HyperspacePayload::ship,
            ByteBufCodecs.VECTOR3F, HyperspacePayload::axis,
            ByteBufCodecs.optional(ResourceKey.streamCodec(Registries.DIMENSION)), HyperspacePayload::destination,
            HyperspacePayload::new);

    public enum Stage {
        /** The warp began {@code elapsedTicks} ago: stretch the stars, then enter hyperspace. */
        START,
        /** The ship arrived in the destination: leave hyperspace once it is loaded there. */
        ARRIVED,
        /** The warp was called off, or the player left the ship: leave hyperspace where the ship is. */
        ABORT
    }

    public static HyperspacePayload start(int elapsedTicks, List<UUID> ship, Vector3f axis,
                                          ResourceKey<Level> destination) {
        return new HyperspacePayload(Stage.START, elapsedTicks, ship, axis, Optional.of(destination));
    }

    public static HyperspacePayload arrived(List<UUID> ship) {
        return new HyperspacePayload(Stage.ARRIVED, 0, ship, new Vector3f(), Optional.empty());
    }

    public static HyperspacePayload abort() {
        return new HyperspacePayload(Stage.ABORT, 0, List.of(), new Vector3f(), Optional.empty());
    }

    @Override
    public Type<HyperspacePayload> type() {
        return TYPE;
    }

    /** Runs on the client only. */
    static void handle(HyperspacePayload payload, IPayloadContext context) {
        ClientHooks.hyperspace(payload);
    }
}

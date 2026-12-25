package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Vector3f;

/**
 * Client to server: the pilot's left mouse button, which fires the weapons linked to the Control Terminal. Sent on
 * every click and release, and again and again while the button is held.
 *
 * @param held      whether the button is down
 * @param clicks    how often it was pressed since the last message
 * @param direction the world direction the pilot looks in, the same as {@link PilotTargetPayload#direction}
 */
public record WeaponTriggerPayload(boolean held, int clicks, Vector3f direction) implements CustomPacketPayload {
    /** More presses than this in one tick do not come from a hand. */
    private static final int MAX_CLICKS = 4;

    public static final Type<WeaponTriggerPayload> TYPE = new Type<>(ReconstructingScience.id("weapon_trigger"));
    public static final StreamCodec<ByteBuf, WeaponTriggerPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, WeaponTriggerPayload::held,
            ByteBufCodecs.VAR_INT, WeaponTriggerPayload::clicks,
            ByteBufCodecs.VECTOR3F, WeaponTriggerPayload::direction,
            WeaponTriggerPayload::new);

    @Override
    public Type<WeaponTriggerPayload> type() {
        return TYPE;
    }

    static void handle(WeaponTriggerPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        Vector3f direction = payload.direction();
        if (!direction.isFinite() || direction.lengthSquared() < 1e-6f) return;
        ControlTerminalBlockEntity terminal = PilotTogglePayload.seatedTerminal(player);
        if (terminal == null) return;
        terminal.onTrigger(player, payload.held(), Math.clamp(payload.clicks(), 0, MAX_CLICKS),
                new Vec3(direction).normalize());
    }
}

package com.eithriela.reconstructingscience.network;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.holo.HoloVolume;
import com.eithriela.reconstructingscience.block.holo.HoloprojectorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server to client: changes to a holo-projector's volume, or all of it. */
public record HoloSyncPayload(BlockPos pos, HoloVolume.Snapshot snapshot) implements CustomPacketPayload {
    public static final Type<HoloSyncPayload> TYPE = new Type<>(ReconstructingScience.id("holo_sync"));
    public static final StreamCodec<FriendlyByteBuf, HoloSyncPayload> STREAM_CODEC =
            StreamCodec.of(HoloSyncPayload::write, HoloSyncPayload::read);

    @Override
    public Type<HoloSyncPayload> type() {
        return TYPE;
    }

    private static void write(FriendlyByteBuf buf, HoloSyncPayload payload) {
        HoloVolume.Snapshot s = payload.snapshot();
        buf.writeBlockPos(payload.pos());
        buf.writeBoolean(s.reset());
        buf.writeVarInt(s.width());
        buf.writeVarInt(s.height());
        buf.writeVarInt(s.depth());
        buf.writeInt(s.cursorX());
        buf.writeInt(s.cursorY());
        buf.writeInt(s.cursorZ());
        buf.writeBoolean(s.cursorBlink());
        buf.writeByte(s.textColour());
        for (int i = 0; i < HoloVolume.PALETTE_SIZE; i++) buf.writeInt(s.palette()[i]);
        buf.writeVarInt(s.layers().length);
        for (int i = 0; i < s.layers().length; i++) {
            buf.writeVarInt(s.layers()[i]);
            buf.writeByteArray(s.layerData()[i]);
        }
    }

    private static HoloSyncPayload read(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        boolean reset = buf.readBoolean();
        // Clamp the size, so that a bad packet can't make the client allocate a huge volume.
        int width = Math.clamp(buf.readVarInt(), 1, HoloprojectorBlockEntity.BASE_WIDTH);
        int height = Math.clamp(buf.readVarInt(), 1, HoloprojectorBlockEntity.BASE_HEIGHT);
        int depth = Math.clamp(buf.readVarInt(), 1, HoloprojectorBlockEntity.BASE_DEPTH);
        int cursorX = buf.readInt(), cursorY = buf.readInt(), cursorZ = buf.readInt();
        boolean cursorBlink = buf.readBoolean();
        int textColour = buf.readByte() & 0xF;
        int[] palette = new int[HoloVolume.PALETTE_SIZE];
        for (int i = 0; i < palette.length; i++) palette[i] = buf.readInt();
        int count = Math.clamp(buf.readVarInt(), 0, depth);
        int[] layers = new int[count];
        byte[][] data = new byte[count][];
        for (int i = 0; i < count; i++) {
            layers[i] = buf.readVarInt();
            data[i] = buf.readByteArray();
        }
        return new HoloSyncPayload(pos, new HoloVolume.Snapshot(reset, width, height, depth, cursorX, cursorY,
                cursorZ, cursorBlink, textColour, palette, layers, data));
    }

    static void handle(HoloSyncPayload payload, IPayloadContext context) {
        if (context.player().level().getBlockEntity(payload.pos()) instanceof HoloprojectorBlockEntity holo) {
            holo.applySync(payload.snapshot());
        }
    }
}

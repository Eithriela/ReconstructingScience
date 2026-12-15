package com.eithriela.reconstructingscience.block.holo;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.network.HoloSyncPayload;
import dan200.computercraft.api.peripheral.AttachedComputerSet;
import dan200.computercraft.api.peripheral.IComputerAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Holds the holo-projector's {@link HoloVolume}.
 * <p>
 * On the server, computers write to the volume from the computer thread. Each server tick sends what changed to the
 * players tracking the chunk, as {@link HoloSyncPayload}s. A player who starts tracking the chunk gets the whole volume
 * once the chunk has reached them ({@link #onChunkSent}). Like CC: Tweaked's monitors, the contents aren't saved: they
 * are cleared when the chunk unloads. Only the text scale is saved.
 * <p>
 * On the client, the volume is a mirror of the server's, and the block entity keeps a {@link HoloVolume.LayerMesh}
 * per layer for the renderer, rebuilt when a layer changes.
 */
public class HoloprojectorBlockEntity extends BlockEntity {
    /** Volume size at text scale 0.5: 60 x 40 x 60 cells per block, over 3 x 3 x 3 blocks. */
    public static final int BASE_WIDTH = 60 * HoloGeometry.SIZE;
    public static final int BASE_HEIGHT = 40 * HoloGeometry.SIZE;
    public static final int BASE_DEPTH = 60 * HoloGeometry.SIZE;
    /** Text scale in half steps (1 = 0.5, 10 = 5), as CC: Tweaked stores it. */
    public static final int MIN_TEXT_SCALE = 1;
    public static final int MAX_TEXT_SCALE = 10;

    /** Layer data per sync packet. Keeps packets well under the 1 MiB custom payload limit. */
    private static final int MAX_PACKET_LAYER_BYTES = 256 * 1024;
    private static final String TAG_TEXT_SCALE = "text_scale";

    private final AttachedComputerSet computers = new AttachedComputerSet();
    private final AtomicBoolean scaleChanged = new AtomicBoolean();
    private final HoloVolume volume = new HoloVolume(BASE_WIDTH, BASE_HEIGHT, BASE_DEPTH);

    private int textScale = MIN_TEXT_SCALE;
    @Nullable
    private HoloprojectorPeripheral peripheral;

    /** Client side: what each layer draws, or null where it draws nothing. */
    private HoloVolume.LayerMesh[] meshes = new HoloVolume.LayerMesh[BASE_DEPTH];

    public HoloprojectorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HOLOPROJECTOR.get(), pos, state);
    }

    public HoloprojectorPeripheral getPeripheral() {
        if (peripheral == null) peripheral = new HoloprojectorPeripheral(this);
        return peripheral;
    }

    public HoloVolume getVolume() {
        return volume;
    }

    public Direction getFacing() {
        return getBlockState().getValue(HoloprojectorBlock.FACING);
    }

    private static int scaled(int base, int textScale) {
        return Math.max(1, Math.round((float) base / textScale));
    }

    // Server side, may be called from the computer thread

    synchronized int getTextScale() {
        return textScale;
    }

    synchronized void setTextScale(int scale) {
        if (scale == textScale) return;
        textScale = scale;
        scaleChanged.set(true);

        int width = scaled(BASE_WIDTH, scale), height = scaled(BASE_HEIGHT, scale), depth = scaled(BASE_DEPTH, scale);
        if (volume.getWidth() != width || volume.getHeight() != height || volume.getDepth() != depth) {
            volume.resize(width, height, depth);
            computers.forEach(c -> c.queueEvent("monitor_resize", c.getAttachmentName()));
        }
    }

    void addComputer(IComputerAccess computer) {
        computers.add(computer);
    }

    void removeComputer(IComputerAccess computer) {
        computers.remove(computer);
    }

    /** Queues a {@code monitor_touch} event with the cell's one-based coordinates. */
    public void touch(int x, int y, int z) {
        computers.forEach(c -> c.queueEvent("monitor_touch", c.getAttachmentName(), x, y, z));
    }

    // Server tick: runs on the server thread

    void serverTick() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (scaleChanged.getAndSet(false)) setChanged();

        List<ServerPlayer> players = serverLevel.getChunkSource().chunkMap
                .getPlayers(new ChunkPos(worldPosition), false);
        if (players.isEmpty()) {
            // Whoever starts watching later gets the whole volume anyway.
            volume.discardChanges();
            return;
        }
        HoloVolume.Snapshot changes = volume.takeChanges();
        if (changes == null) return;
        for (HoloVolume.Snapshot part : changes.split(MAX_PACKET_LAYER_BYTES)) {
            HoloSyncPayload payload = new HoloSyncPayload(worldPosition, part);
            for (ServerPlayer player : players) PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private void sendFullState(ServerPlayer player) {
        for (HoloVolume.Snapshot part : volume.fullSnapshot().split(MAX_PACKET_LAYER_BYTES)) {
            PacketDistributor.sendToPlayer(player, new HoloSyncPayload(worldPosition, part));
        }
    }

    /** Sends every holo-projector in a chunk to a player who has just received the chunk. */
    public static void onChunkSent(ChunkWatchEvent.Sent event) {
        for (BlockEntity blockEntity : event.getChunk().getBlockEntities().values()) {
            if (blockEntity instanceof HoloprojectorBlockEntity holo) holo.sendFullState(event.getPlayer());
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(TAG_TEXT_SCALE, getTextScale());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains(TAG_TEXT_SCALE)) {
            synchronized (this) {
                textScale = Math.clamp(tag.getInt(TAG_TEXT_SCALE), MIN_TEXT_SCALE, MAX_TEXT_SCALE);
                volume.resize(scaled(BASE_WIDTH, textScale), scaled(BASE_HEIGHT, textScale),
                        scaled(BASE_DEPTH, textScale));
            }
        }
    }

    // Client side

    /** Applies a sync packet from the server, and rebuilds the meshes of the layers that changed. */
    public void applySync(HoloVolume.Snapshot snapshot) {
        if (volume.apply(snapshot)) {
            meshes = new HoloVolume.LayerMesh[volume.getDepth()];
            for (int z = 0; z < meshes.length; z++) meshes[z] = volume.buildMesh(z);
        } else {
            for (int z : snapshot.layers()) {
                if (z >= 0 && z < meshes.length) meshes[z] = volume.buildMesh(z);
            }
        }
    }

    /** What each layer draws, front first. Entries are null for layers that draw nothing. */
    public HoloVolume.LayerMesh[] getMeshes() {
        return meshes;
    }

    /** The visible cell a ray hits first, if any. */
    @Nullable
    public HoloGeometry.Hit raycast(Vec3 origin, Vec3 direction, double maxDistance) {
        return HoloGeometry.raycast(worldPosition, getFacing(), volume, origin, direction, maxDistance);
    }
}

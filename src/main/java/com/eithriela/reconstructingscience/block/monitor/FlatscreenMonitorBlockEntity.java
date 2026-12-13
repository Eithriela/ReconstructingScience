package com.eithriela.reconstructingscience.block.monitor;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import dan200.computercraft.api.peripheral.AttachedComputerSet;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.core.terminal.Terminal;
import dan200.computercraft.shared.computer.terminal.NetworkedTerminal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Holds the flatscreen monitor's terminal.
 * <p>
 * On the server the terminal is written to by computers, from the computer thread. A change sets a flag, and the
 * next server tick sends the whole terminal to clients in a block entity update packet. Like CC: Tweaked's monitors,
 * the contents are not saved: they are cleared when the chunk unloads. Only the text scale is saved.
 */
public class FlatscreenMonitorBlockEntity extends BlockEntity {
    /** Terminal size at text scale 0.5: four times the 15x10 of a single-block advanced monitor. */
    public static final int BASE_COLUMNS = 60;
    public static final int BASE_ROWS = 40;
    /** Text scale in half steps (1 = 0.5, 10 = 5), as CC: Tweaked stores it. */
    public static final int MIN_TEXT_SCALE = 1;
    public static final int MAX_TEXT_SCALE = 10;

    private static final String TAG_TEXT_SCALE = "text_scale";
    private static final String TAG_TERM_WIDTH = "term_width";
    private static final String TAG_TERM_HEIGHT = "term_height";

    private final AttachedComputerSet computers = new AttachedComputerSet();
    private final AtomicBoolean terminalChanged = new AtomicBoolean();
    private final AtomicBoolean scaleChanged = new AtomicBoolean();

    private int textScale = MIN_TEXT_SCALE;
    /** Server side: created on first use. */
    @Nullable
    private NetworkedTerminal terminal;
    /** Client side: the last state received from the server. */
    @Nullable
    private NetworkedTerminal clientTerminal;
    @Nullable
    private FlatscreenMonitorPeripheral peripheral;

    public FlatscreenMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.FLATSCREEN_MONITOR.get(), pos, state);
    }

    public FlatscreenMonitorPeripheral getPeripheral() {
        if (peripheral == null) peripheral = new FlatscreenMonitorPeripheral(this);
        return peripheral;
    }

    private static int columns(int textScale) {
        return Math.max(1, Math.round((float) BASE_COLUMNS / textScale));
    }

    private static int rows(int textScale) {
        return Math.max(1, Math.round((float) BASE_ROWS / textScale));
    }

    // Server side, may be called from the computer thread

    synchronized NetworkedTerminal getOrCreateTerminal() {
        if (terminal == null) {
            terminal = new NetworkedTerminal(columns(textScale), rows(textScale), true, this::markTerminalChanged);
            markTerminalChanged();
        }
        return terminal;
    }

    synchronized int getTextScale() {
        return textScale;
    }

    synchronized void setTextScale(int scale) {
        if (scale == textScale) return;
        textScale = scale;
        scaleChanged.set(true);

        NetworkedTerminal term = getOrCreateTerminal();
        int width = columns(scale), height = rows(scale);
        if (term.getWidth() != width || term.getHeight() != height) {
            term.resize(width, height);
            term.clear();
            markTerminalChanged();
            computers.forEach(c -> c.queueEvent("monitor_resize", c.getAttachmentName()));
        }
    }

    private void markTerminalChanged() {
        terminalChanged.set(true);
    }

    void addComputer(IComputerAccess computer) {
        computers.add(computer);
    }

    void removeComputer(IComputerAccess computer) {
        computers.remove(computer);
    }

    /** Queues a {@code monitor_touch} event. The coordinates are fractions of the display, from the top left. */
    void touch(float u, float v) {
        Terminal term = getOrCreateTerminal();
        int x = Math.min((int) (u * term.getWidth()), term.getWidth() - 1) + 1;
        int y = Math.min((int) (v * term.getHeight()), term.getHeight() - 1) + 1;
        computers.forEach(c -> c.queueEvent("monitor_touch", c.getAttachmentName(), x, y));
    }

    // Server tick: runs on the server thread

    void serverTick() {
        if (level == null) return;
        if (scaleChanged.getAndSet(false)) setChanged();
        if (terminalChanged.getAndSet(false)) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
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
            }
        }
    }

    // Client sync

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        NetworkedTerminal term = getOrCreateTerminal();
        synchronized (term) {
            tag.putInt(TAG_TERM_WIDTH, term.getWidth());
            tag.putInt(TAG_TERM_HEIGHT, term.getHeight());
            term.writeToNBT(tag);
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        readClientTerminal(tag);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet,
                             HolderLookup.Provider registries) {
        readClientTerminal(packet.getTag());
    }

    private void readClientTerminal(CompoundTag tag) {
        if (!tag.contains(TAG_TERM_WIDTH)) return;
        int width = Math.max(1, tag.getInt(TAG_TERM_WIDTH));
        int height = Math.max(1, tag.getInt(TAG_TERM_HEIGHT));
        if (clientTerminal == null) {
            clientTerminal = new NetworkedTerminal(width, height, true);
        } else if (clientTerminal.getWidth() != width || clientTerminal.getHeight() != height) {
            clientTerminal.resize(width, height);
        }
        clientTerminal.readFromNBT(tag);
    }

    /** The terminal to draw, or null if the server hasn't sent one yet. Client side only. */
    @Nullable
    public Terminal getClientTerminal() {
        return clientTerminal;
    }
}

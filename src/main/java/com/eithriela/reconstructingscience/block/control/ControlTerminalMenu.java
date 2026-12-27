package com.eithriela.reconstructingscience.block.control;

import com.eithriela.reconstructingscience.block.ModMenus;
import com.eithriela.reconstructingscience.client.ClientHooks;
import com.simibubi.create.foundation.gui.menu.GhostItemMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/**
 * The Control Terminal's menu: the frequency slots of the two thrust channels, and the player's inventory to pick items
 * from. As on Create's Linked Controller, the slots hold ghost items: they only copy what is put in.
 * <p>
 * On the server the slots are the terminal's own, so a change counts at once, and everyone with the GUI open sees it.
 */
public class ControlTerminalMenu extends GhostItemMenu<ControlTerminalBlockEntity> {
    /** Slots before the frequency slots. {@link GhostItemMenu} relies on this number. */
    public static final int PLAYER_SLOTS = 36;
    public static final int INVENTORY_X = 147;
    public static final int INVENTORY_Y = 110;
    /** The first frequency slot of the forward channel. The second is right of it, the backward channel's are below. */
    public static final int CHANNELS_X = 273;
    public static final int CHANNELS_Y = 26;
    public static final int CHANNEL_ROW = 22;
    public static final int SLOT_SIZE = 18;

    public ControlTerminalMenu(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
        super(ModMenus.CONTROL_TERMINAL.get(), id, inventory, data);
    }

    public ControlTerminalMenu(int id, Inventory inventory, ControlTerminalBlockEntity terminal) {
        super(ModMenus.CONTROL_TERMINAL.get(), id, inventory, terminal);
    }

    @Override
    protected ControlTerminalBlockEntity createOnClient(RegistryFriendlyByteBuf data) {
        return ClientHooks.controlTerminal(data.readBlockPos());
    }

    @Override
    protected ItemStackHandler createGhostInventory() {
        return player.level().isClientSide ? new ItemStackHandler(ControlTerminalBlockEntity.CHANNEL_SLOTS)
                : contentHolder.getChannelItems();
    }

    @Override
    protected void addSlots() {
        addPlayerSlots(INVENTORY_X, INVENTORY_Y);
        for (int slot = 0; slot < ControlTerminalBlockEntity.CHANNEL_SLOTS; slot++) {
            addSlot(new SlotItemHandler(ghostInventory, slot,
                    CHANNELS_X + slot % 2 * SLOT_SIZE, CHANNELS_Y + slot / 2 * CHANNEL_ROW));
        }
    }

    @Override
    protected boolean allowRepeats() {
        return true;
    }

    /** Nothing to do when the GUI closes: the slots are the terminal's own. */
    @Override
    protected void saveData(ControlTerminalBlockEntity terminal) {
    }

    @Override
    public boolean stillValid(Player player) {
        return contentHolder != null && !contentHolder.isRemoved() && contentHolder.isInReach(player);
    }
}

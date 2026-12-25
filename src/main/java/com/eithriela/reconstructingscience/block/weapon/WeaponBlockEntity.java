package com.eithriela.reconstructingscience.block.weapon;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import com.eithriela.reconstructingscience.block.control.TerminalDeviceBlockEntity;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.createmod.catnip.lang.Lang;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What the Mining Laser and the Photon Cannon share: a battery charged from any side, a store for the blocks their
 * explosions break, a redstone input and a link to a Control Terminal.
 * <p>
 * A weapon has two triggers, and only one works at a time. While the terminal it is linked to is in pilot mode, that is
 * the pilot's left click; otherwise it is a redstone signal.
 */
public abstract class WeaponBlockEntity extends TerminalDeviceBlockEntity implements Clearable, IHaveGoggleInformation {
    public static final int ENERGY_CAPACITY = 1_000_000;
    /** How far the weapons reach, in blocks from the muzzle. */
    public static final double RANGE = 400;
    private static final int SLOTS = 54;
    /** How often clients get the numbers the goggles show, in ticks. */
    private static final int SYNC_INTERVAL = 10;
    /** How long the goggles keep warning after broken blocks were lost to a full store, in ticks. */
    private static final int OVERFLOW_WARNING = 100;

    private static final String TAG_ENERGY = "energy";
    private static final String TAG_ITEMS = "items";
    private static final String TAG_REDSTONE = "redstone";
    private static final String TAG_USED_SLOTS = "used_slots";
    private static final String TAG_OVERFLOWING = "overflowing";

    private final Battery battery = new Battery();
    private final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    /** The item capability: broken blocks can only be taken out. */
    private final IItemHandler output = new IItemHandler() {
        @Override
        public int getSlots() {
            return items.getSlots();
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            return items.getStackInSlot(slot);
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return stack;
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return items.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return items.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return false;
        }
    };

    /** The last redstone signal seen, or null right after placing: a signal that was already on is not a new one. */
    @Nullable
    private Boolean redstone;
    private long overflowTime = Long.MIN_VALUE;

    /** What clients were last told, and on the client, what the goggles show. */
    private int shownEnergy = -1;
    private int shownSlots;
    private boolean shownOverflowing;

    protected WeaponBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    // Energy and items

    private final class Battery extends EnergyStorage {
        Battery() {
            super(ENERGY_CAPACITY, ENERGY_CAPACITY, 0);
        }

        @Override
        public int receiveEnergy(int toReceive, boolean simulate) {
            int received = super.receiveEnergy(toReceive, simulate);
            if (received > 0 && !simulate) setChanged();
            return received;
        }

        void set(int amount) {
            energy = Math.clamp(amount, 0, capacity);
        }
    }

    /** The FE capability on every side. It only takes energy in. */
    public IEnergyStorage getEnergyStorage() {
        return battery;
    }

    public int getEnergy() {
        return battery.getEnergyStored();
    }

    protected boolean useEnergy(int amount) {
        if (battery.getEnergyStored() < amount) return false;
        battery.set(battery.getEnergyStored() - amount);
        setChanged();
        return true;
    }

    /** The item capability on every side. */
    public IItemHandler getItemHandler() {
        return output;
    }

    /** Stores what an explosion of this weapon broke. What does not fit is lost. */
    public void store(Collection<ItemStack> stacks) {
        if (level == null) return;
        for (ItemStack stack : stacks) {
            if (!ItemHandlerHelper.insertItemStacked(items, stack, false).isEmpty()) overflowTime = level.getGameTime();
        }
    }

    private int usedSlots() {
        int used = 0;
        for (int slot = 0; slot < items.getSlots(); slot++) {
            if (!items.getStackInSlot(slot).isEmpty()) used++;
        }
        return used;
    }

    // Aim

    public Direction getFacing() {
        return getBlockState().getValue(WeaponBlock.FACING);
    }

    /** Distance from the block's centre to the muzzle, where the beam or shot appears. */
    public abstract double getMuzzleDistance();

    /** A point {@code distance} blocks in front of the block's centre, in the world, also on a ship. */
    protected Vec3 pointAhead(double distance) {
        Vec3 point = worldPosition.getCenter().add(Vec3.atLowerCornerOf(getFacing().getNormal()).scale(distance));
        SubLevel ship = getShip();
        return ship == null ? point : ship.logicalPose().transformPosition(point);
    }

    /** The world direction the weapon points in. */
    protected Vec3 worldFacing() {
        Vec3 facing = Vec3.atLowerCornerOf(getFacing().getNormal());
        SubLevel ship = getShip();
        return ship == null ? facing : ship.logicalPose().transformNormal(facing).normalize();
    }

    @Nullable
    protected SubLevel getShip() {
        return level == null ? null : Sable.HELPER.getContaining(level, worldPosition);
    }

    /**
     * The ship this weapon is on, with everything attached to it. Its shots pass through these: a cannon that follows
     * the pilot's view would otherwise shoot its own ship.
     */
    protected Set<SubLevel> ownShip() {
        SubLevel ship = getShip();
        return ship == null ? Set.of() : Set.copyOf(SubLevelHelper.getConnectedChain(ship));
    }

    // Triggers

    /** The Control Terminal this weapon is linked to, if it exists and is linked back. */
    @Nullable
    protected ControlTerminalBlockEntity getTerminal() {
        BlockPos pos = getTerminalPos();
        if (pos == null || level == null) return null;
        return ThrusterDriver.blockEntityAt(level, pos) instanceof ControlTerminalBlockEntity terminal
                && terminal.isDeviceBound(this) ? terminal : null;
    }

    /** Whether the pilot's left click fires this weapon now, and redstone does not. */
    protected boolean isPiloted() {
        ControlTerminalBlockEntity terminal = getTerminal();
        return terminal != null && terminal.isPilot();
    }

    protected boolean hasRedstone() {
        return Boolean.TRUE.equals(redstone);
    }

    void onRedstone(boolean powered) {
        if (redstone == null || redstone == powered) return;
        redstone = powered;
        setChanged();
        if (powered && !isPiloted()) onRedstonePulse();
    }

    /** A redstone signal just turned on, outside pilot mode. */
    protected void onRedstonePulse() {
    }

    // Ticking

    final void serverTick() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (redstone == null) {
            redstone = serverLevel.hasNeighborSignal(worldPosition);
            setChanged();
        }
        tickWeapon(serverLevel);
        if (serverLevel.getGameTime() % SYNC_INTERVAL == 0) syncStatus(serverLevel);
    }

    protected void tickWeapon(ServerLevel level) {
    }

    private void syncStatus(ServerLevel level) {
        int energy = getEnergy();
        int slots = usedSlots();
        boolean overflowing = level.getGameTime() - overflowTime < OVERFLOW_WARNING && overflowTime != Long.MIN_VALUE;
        if (energy == shownEnergy && slots == shownSlots && overflowing == shownOverflowing) return;
        shownEnergy = energy;
        shownSlots = slots;
        shownOverflowing = overflowing;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Called when the block is broken: the stored blocks drop as items. */
    void onBroken() {
        if (level == null) return;
        for (int slot = 0; slot < items.getSlots(); slot++) {
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
                    items.getStackInSlot(slot));
        }
        clearContent();
    }

    /** Sable calls this on the original block when it moves the weapon into a ship. Otherwise its items would double. */
    @Override
    public void clearContent() {
        for (int slot = 0; slot < items.getSlots(); slot++) items.setStackInSlot(slot, ItemStack.EMPTY);
    }

    // Goggles

    /** The line of the goggle tooltip that says what firing costs. */
    protected abstract Component energyUse();

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.weapon.title").forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.weapon.energy").style(ChatFormatting.GRAY)
                .forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.weapon.energy_stored",
                        number(Math.max(shownEnergy, 0)), number(ENERGY_CAPACITY))
                .style(ChatFormatting.AQUA).forGoggles(tooltip, 1);
        Lang.builder(ReconstructingScience.MODID).add(energyUse()).style(ChatFormatting.DARK_GRAY)
                .forGoggles(tooltip, 1);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.weapon.storage").style(ChatFormatting.GRAY)
                .forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.weapon.slots", shownSlots, SLOTS)
                .style(shownSlots < SLOTS ? ChatFormatting.AQUA : ChatFormatting.GOLD).forGoggles(tooltip, 1);
        if (shownOverflowing) {
            Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.weapon.overflowing")
                    .style(ChatFormatting.RED).forGoggles(tooltip, 1);
        }
        return true;
    }

    protected static String number(int value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    // Saving and syncing

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(TAG_ENERGY, getEnergy());
        tag.put(TAG_ITEMS, items.serializeNBT(registries));
        if (redstone != null) tag.putBoolean(TAG_REDSTONE, redstone);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains(TAG_USED_SLOTS)) {
            // Update packet sent to the client.
            shownEnergy = tag.getInt(TAG_ENERGY);
            shownSlots = tag.getInt(TAG_USED_SLOTS);
            shownOverflowing = tag.getBoolean(TAG_OVERFLOWING);
            return;
        }
        battery.set(tag.getInt(TAG_ENERGY));
        items.deserializeNBT(registries, tag.getCompound(TAG_ITEMS));
        redstone = tag.contains(TAG_REDSTONE) ? tag.getBoolean(TAG_REDSTONE) : null;
    }

    /** Clients only need what the goggles show. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.putInt(TAG_ENERGY, getEnergy());
        tag.putInt(TAG_USED_SLOTS, usedSlots());
        tag.putBoolean(TAG_OVERFLOWING, shownOverflowing);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

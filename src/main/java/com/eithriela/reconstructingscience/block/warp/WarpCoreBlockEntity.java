package com.eithriela.reconstructingscience.block.warp;

import com.eithriela.reconstructingscience.block.ModBlocks;
import com.eithriela.reconstructingscience.block.control.TerminalDeviceBlockEntity;
import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.item.ModDataComponents;
import com.eithriela.reconstructingscience.item.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Holds the Warp Core's fuel and its selected destination, the space dimension of a star system. Both are saved with the
 * block, so they travel with the ship. Its link to a Control Terminal lets the pilot open its GUI from the Control Seat.
 * <p>
 * Fuel is Stabilised Metallic Hydrogen. As they are inserted ({@link #getItemHandler}), each item becomes one fuel point
 * and each compressed block {@link #COMPRESSED_FUEL}, up to {@link #getFuelCapacity}, and {@link com.eithriela.reconstructingscience.space.WarpDrive} uses more for each jump the
 * farther it goes. A jump that needs more than the capacity is out of range. The capacity starts at
 * {@link #BASE_FUEL_CAPACITY}, and each Fuel Tank Upgrade raises it by one for good, up to {@link #MAX_FUEL_CAPACITY}: the
 * core's item keeps it when the core is broken.
 */
public class WarpCoreBlockEntity extends TerminalDeviceBlockEntity implements Clearable {
    public static final int BASE_FUEL_CAPACITY = 100;
    public static final int MAX_FUEL_CAPACITY = 100_000;
    /** The fuel points of one block of Compressed Stabilised Metallic Hydrogen, made from as many items. */
    public static final int COMPRESSED_FUEL = 9;
    private static final String TAG_DESTINATION = "destination";
    private static final String TAG_FUEL = "fuel";
    private static final String TAG_FUEL_CAPACITY = "fuel_capacity";

    /**
     * What hoppers, funnels and chutes see: one slot that is always empty and takes fuel until the core is full. A
     * compressed block needs room for all of its fuel. Fuel cannot be taken out again.
     */
    private final IItemHandler fuelInput = new IItemHandler() {
        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            int value = fuelValue(stack);
            int accepted = value > 0 ? Math.min(stack.getCount(), (fuelCapacity - fuel) / value) : 0;
            if (accepted <= 0) return stack;
            if (!simulate) addFuel(accepted * value);
            return stack.copyWithCount(stack.getCount() - accepted);
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return fuelCapacity;
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return fuelValue(stack) > 0;
        }
    };
    private final WarpCorePeripheral peripheral = new WarpCorePeripheral(this);

    private int fuel;
    private int fuelCapacity = BASE_FUEL_CAPACITY;

    @Nullable
    private ResourceKey<Level> destination;

    public WarpCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WARP_CORE.get(), pos, state);
    }

    @Nullable
    public ResourceKey<Level> getDestination() {
        return destination;
    }

    public Optional<ResourceLocation> getDestinationId() {
        return Optional.ofNullable(destination).map(ResourceKey::location);
    }

    public void setDestination(@Nullable ResourceKey<Level> destination) {
        this.destination = destination;
        setChanged();
    }

    public int getFuel() {
        return fuel;
    }

    /** The fuel points one item of the stack gives, or 0 if it is not fuel. */
    private static int fuelValue(ItemStack stack) {
        if (stack.is(ModItems.STABILISED_METALLIC_HYDROGEN.get())) return 1;
        return stack.is(ModBlocks.COMPRESSED_STABILISED_METALLIC_HYDROGEN.asItem()) ? COMPRESSED_FUEL : 0;
    }

    /** The most fuel this core can hold. */
    public int getFuelCapacity() {
        return fuelCapacity;
    }

    /** Raises the fuel capacity, up to {@link #MAX_FUEL_CAPACITY}, and returns by how much. */
    public int upgradeFuelCapacity(int amount) {
        int added = Math.min(amount, MAX_FUEL_CAPACITY - fuelCapacity);
        if (added <= 0) return 0;
        fuelCapacity += added;
        setChanged();
        return added;
    }

    private void setFuelCapacity(int capacity) {
        fuelCapacity = Math.clamp(capacity, BASE_FUEL_CAPACITY, MAX_FUEL_CAPACITY);
    }

    /** Adds fuel, or takes it with a negative amount, within 0 and the capacity. */
    public void addFuel(int amount) {
        fuel = Math.clamp(fuel + amount, 0, fuelCapacity);
        setChanged();
    }

    /** The item capability on every side. */
    public IItemHandler getItemHandler() {
        return fuelInput;
    }

    public WarpCorePeripheral getPeripheral() {
        return peripheral;
    }

    /** The fuel drops as items when the core is broken. */
    void dropFuel() {
        if (level == null || fuel == 0) return;
        // Full stacks, not Containers.dropItemStack's piles of 10 to 30: an upgraded core can hold a great many items.
        ItemStack items = new ItemStack(ModItems.STABILISED_METALLIC_HYDROGEN.get(), fuel);
        while (!items.isEmpty()) {
            ItemEntity entity = new ItemEntity(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                    worldPosition.getZ() + 0.5, items.split(items.getMaxStackSize()));
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        clearContent();
    }

    /**
     * Sable calls this on the original block when it moves the core into a ship, before removing it. Without it, the
     * original would drop the fuel the moved core also has.
     */
    @Override
    public void clearContent() {
        fuel = 0;
    }

    /** What the core's item keeps, copied by the loot table. Cores without upgrades have nothing, so their items stack. */
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (fuelCapacity > BASE_FUEL_CAPACITY) components.set(ModDataComponents.FUEL_CAPACITY.get(), fuelCapacity);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        setFuelCapacity(input.getOrDefault(ModDataComponents.FUEL_CAPACITY.get(), fuelCapacity));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(TAG_FUEL, fuel);
        tag.putInt(TAG_FUEL_CAPACITY, fuelCapacity);
        if (destination != null) tag.putString(TAG_DESTINATION, destination.location().toString());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        // Cores saved before upgrades existed have no capacity: 0 becomes the base capacity.
        setFuelCapacity(tag.getInt(TAG_FUEL_CAPACITY));
        fuel = Math.clamp(tag.getInt(TAG_FUEL), 0, fuelCapacity);
        ResourceLocation id = tag.contains(TAG_DESTINATION) ? ResourceLocation.tryParse(tag.getString(TAG_DESTINATION)) : null;
        destination = id == null ? null : ResourceKey.create(Registries.DIMENSION, id);
    }
}

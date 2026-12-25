package com.eithriela.reconstructingscience.block.stabiliser;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.item.ModItems;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import dev.propulsionteam.propulsionsimulated.registries.PropulsionItems;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * Runs one of its {@link #PROCESSES} on one item every {@link #PROCESS_TICKS} ticks (8 s): Metallic Hydrogen into
 * Stabilised Metallic Hydrogen, Create Propulsion's crushed raw platinum into a platinum ingot and one raw iridium, or
 * Substrate Precursor into Substrate.
 * It needs at least {@link #REQUIRED_STABILISERS} powered Magnetic Particle Stabilisers around it: each two blocks away
 * (one block of gap) on a different one of its six sides. Without them, or without room for everything the process
 * makes, it pauses.
 * <p>
 * It has an input slot (materials of a process only), an output slot and a byproduct slot. Its item capability
 * ({@link #getItemHandler}), the same on every side, only lets materials into the input and only lets the products out,
 * so hoppers, funnels and chutes can never pull unprocessed material.
 */
public class PressureStabilisationChamberBlockEntity extends BlockEntity implements IHaveGoggleInformation, Clearable {
    public static final int PROCESS_TICKS = 8 * 20;
    public static final int REQUIRED_STABILISERS = 4;
    /** How far the stabilisers are from the chamber: one block of gap between them. */
    public static final int STABILISER_DISTANCE = 2;
    private static final int INPUT = 0;
    private static final int OUTPUT = 1;
    private static final int BYPRODUCT = 2;
    private static final int SLOTS = 3;
    private static final String TAG_INVENTORY = "inventory";
    private static final String TAG_PROGRESS = "progress";

    /** One item of {@code input} becomes one of {@code product} and, if there is one, one of {@code byproduct}. */
    private record Process(Supplier<Item> input, Supplier<Item> product, @Nullable Supplier<Item> byproduct) {
        ItemStack makeProduct() {
            return new ItemStack(product.get());
        }

        ItemStack makeByproduct() {
            return byproduct == null ? ItemStack.EMPTY : new ItemStack(byproduct.get());
        }
    }

    private static final List<Process> PROCESSES = List.of(
            new Process(ModItems.METALLIC_HYDROGEN, ModItems.STABILISED_METALLIC_HYDROGEN, null),
            new Process(PropulsionItems.CRUSHED_RAW_PLATINUM, PropulsionItems.PLATINUM_INGOT, ModItems.RAW_IRIDIUM),
            new Process(ModItems.SUBSTRATE_PRECURSOR, ModItems.SUBSTRATE, null));

    private final ItemStackHandler inventory = new ItemStackHandler(SLOTS) {
        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            // Only the chamber itself puts items into the other slots.
            return slot != INPUT || isInput(stack);
        }

        /** Chambers saved before the byproduct slot existed have two slots, and loading them would remove the third. */
        @Override
        public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
            CompoundTag resized = tag.copy();
            resized.putInt("Size", SLOTS);
            super.deserializeNBT(registries, resized);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            // Clients show the contents on the goggles.
            if (level != null && !level.isClientSide) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
            }
        }
    };

    /** What hoppers, funnels and chutes see: insert into the input, extract the products, nothing else. */
    private final IItemHandler automation = new IItemHandler() {
        @Override
        public int getSlots() {
            return SLOTS;
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            return inventory.getStackInSlot(slot);
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return slot == INPUT ? inventory.insertItem(INPUT, stack, simulate) : stack;
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return slot == INPUT ? ItemStack.EMPTY : inventory.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return inventory.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return slot == INPUT && isInput(stack);
        }
    };

    private int progress;

    public PressureStabilisationChamberBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PRESSURE_STABILISATION_CHAMBER.get(), pos, state);
    }

    /** Whether the chamber accepts {@code stack} for processing. */
    public static boolean isInput(ItemStack stack) {
        return processFor(stack) != null;
    }

    @Nullable
    private static Process processFor(ItemStack stack) {
        for (Process process : PROCESSES) {
            if (stack.is(process.input().get())) return process;
        }
        return null;
    }

    /** The item capability on every side. */
    public IItemHandler getItemHandler() {
        return automation;
    }

    /** Puts as much of {@code stack} into the input as fits; returns the rest. */
    ItemStack insertInput(ItemStack stack) {
        return inventory.insertItem(INPUT, stack, false);
    }

    /** Takes out the product and the byproduct; either can be empty. */
    List<ItemStack> takeOutputs() {
        return List.of(inventory.extractItem(OUTPUT, inventory.getSlotLimit(OUTPUT), false),
                inventory.extractItem(BYPRODUCT, inventory.getSlotLimit(BYPRODUCT), false));
    }

    ItemStack takeInput() {
        ItemStack taken = inventory.extractItem(INPUT, inventory.getSlotLimit(INPUT), false);
        if (inventory.getStackInSlot(INPUT).isEmpty()) progress = 0;
        return taken;
    }

    void dropContents() {
        if (level == null) return;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
                    inventory.getStackInSlot(slot));
        }
    }

    /**
     * Sable calls this on the original block when it moves the chamber into a ship, before removing it. Without it, the
     * original would drop the items the moved chamber also has.
     */
    @Override
    public void clearContent() {
        for (int slot = 0; slot < inventory.getSlots(); slot++) inventory.setStackInSlot(slot, ItemStack.EMPTY);
    }

    /**
     * How many powered stabilisers stand two blocks away on a side. Read from block states only, so it works on the
     * client too (for the goggles).
     */
    public static int countPoweredStabilisers(BlockGetter level, BlockPos pos) {
        int count = 0;
        for (Direction side : Direction.values()) {
            BlockState state = level.getBlockState(pos.relative(side, STABILISER_DISTANCE));
            if (state.getBlock() instanceof MagneticParticleStabiliserBlock
                    && state.getValue(MagneticParticleStabiliserBlock.POWERED)) {
                count++;
            }
        }
        return count;
    }

    void serverTick() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        Process process = processFor(inventory.getStackInSlot(INPUT));
        if (process == null) {
            if (progress != 0) {
                progress = 0;
                setChanged();
            }
            return;
        }
        ItemStack product = process.makeProduct();
        ItemStack byproduct = process.makeByproduct();
        boolean hasRoom = inventory.insertItem(OUTPUT, product, true).isEmpty()
                && inventory.insertItem(BYPRODUCT, byproduct, true).isEmpty();
        if (!hasRoom || countPoweredStabilisers(serverLevel, worldPosition) < REQUIRED_STABILISERS) return;

        progress++;
        if (progress >= PROCESS_TICKS) {
            progress = 0;
            inventory.extractItem(INPUT, 1, false);
            inventory.insertItem(OUTPUT, product, false);
            inventory.insertItem(BYPRODUCT, byproduct, false);
        }
        setChanged();
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        if (level == null) return false;
        int stabilisers = countPoweredStabilisers(level, worldPosition);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.chamber.title").forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.chamber.stabilisers").style(ChatFormatting.GRAY)
                .forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID).text(stabilisers + " / " + REQUIRED_STABILISERS)
                .style(stabilisers >= REQUIRED_STABILISERS ? ChatFormatting.AQUA : ChatFormatting.RED)
                .forGoggles(tooltip, 1);
        addSlotToTooltip(tooltip, "gui.goggles.chamber.input", INPUT);
        addSlotToTooltip(tooltip, "gui.goggles.chamber.output", OUTPUT);
        if (!inventory.getStackInSlot(BYPRODUCT).isEmpty()) {
            addSlotToTooltip(tooltip, "gui.goggles.chamber.byproduct", BYPRODUCT);
        }
        return true;
    }

    private void addSlotToTooltip(List<Component> tooltip, String key, int slot) {
        ItemStack stack = inventory.getStackInSlot(slot);
        Component contents = stack.isEmpty()
                ? Component.translatable("reconstructingscience.gui.goggles.chamber.empty")
                : Component.translatable("reconstructingscience.gui.goggles.chamber.stack", stack.getCount(),
                        stack.getHoverName());
        Lang.builder(ReconstructingScience.MODID).translate(key, contents).style(ChatFormatting.GRAY).forGoggles(tooltip);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put(TAG_INVENTORY, inventory.serializeNBT(registries));
        tag.putInt(TAG_PROGRESS, progress);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains(TAG_INVENTORY)) inventory.deserializeNBT(registries, tag.getCompound(TAG_INVENTORY));
        progress = tag.getInt(TAG_PROGRESS);
    }

    /** Clients need the contents for the goggles. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.put(TAG_INVENTORY, inventory.serializeNBT(registries));
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

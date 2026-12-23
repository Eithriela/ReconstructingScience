package com.eithriela.reconstructingscience.block.stabiliser;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.item.ModItems;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Processes one Metallic Hydrogen into one Stabilised Metallic Hydrogen every {@link #PROCESS_TICKS} ticks (8 s), while
 * at least {@link #REQUIRED_STABILISERS} powered Magnetic Particle Stabilisers stand around it: each two blocks away
 * (one block of gap) on a different one of its six sides. Without them, or with the output full, it pauses.
 * <p>
 * It has an input slot (Metallic Hydrogen only) and an output slot. Its item capability ({@link #getItemHandler}), the
 * same on every side, only lets Metallic Hydrogen into the input and only lets the output out, so hoppers, funnels and
 * chutes can never pull unprocessed hydrogen.
 */
public class PressureStabilisationChamberBlockEntity extends BlockEntity implements IHaveGoggleInformation, Clearable {
    public static final int PROCESS_TICKS = 8 * 20;
    public static final int REQUIRED_STABILISERS = 4;
    /** How far the stabilisers are from the chamber: one block of gap between them. */
    public static final int STABILISER_DISTANCE = 2;
    private static final int INPUT = 0;
    private static final int OUTPUT = 1;
    private static final String TAG_INVENTORY = "inventory";
    private static final String TAG_PROGRESS = "progress";

    private final ItemStackHandler inventory = new ItemStackHandler(2) {
        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return slot == INPUT ? isInput(stack) : stack.is(ModItems.STABILISED_METALLIC_HYDROGEN.get());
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

    /** What hoppers, funnels and chutes see: insert into the input, extract from the output, nothing else. */
    private final IItemHandler automation = new IItemHandler() {
        @Override
        public int getSlots() {
            return 2;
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
            return slot == OUTPUT ? inventory.extractItem(OUTPUT, amount, simulate) : ItemStack.EMPTY;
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

    /** Whether the chamber accepts {@code stack} for processing: Metallic Hydrogen only. */
    public static boolean isInput(ItemStack stack) {
        return stack.is(ModItems.METALLIC_HYDROGEN.get());
    }

    /** The item capability on every side. */
    public IItemHandler getItemHandler() {
        return automation;
    }

    /** Puts as much of {@code stack} into the input as fits; returns the rest. */
    ItemStack insertInput(ItemStack stack) {
        return inventory.insertItem(INPUT, stack, false);
    }

    ItemStack takeOutput() {
        return inventory.extractItem(OUTPUT, inventory.getSlotLimit(OUTPUT), false);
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
        ItemStack input = inventory.getStackInSlot(INPUT);
        if (input.isEmpty()) {
            if (progress != 0) {
                progress = 0;
                setChanged();
            }
            return;
        }
        ItemStack product = new ItemStack(ModItems.STABILISED_METALLIC_HYDROGEN.get());
        boolean outputHasRoom = inventory.insertItem(OUTPUT, product, true).isEmpty();
        if (!outputHasRoom || countPoweredStabilisers(serverLevel, worldPosition) < REQUIRED_STABILISERS) return;

        progress++;
        if (progress >= PROCESS_TICKS) {
            progress = 0;
            inventory.extractItem(INPUT, 1, false);
            inventory.insertItem(OUTPUT, product, false);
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
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.chamber.input",
                        inventory.getStackInSlot(INPUT).getCount())
                .style(ChatFormatting.GRAY).forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.chamber.output",
                        inventory.getStackInSlot(OUTPUT).getCount())
                .style(ChatFormatting.GRAY).forGoggles(tooltip);
        return true;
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

package com.eithriela.reconstructingscience.block.collider;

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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Runs one of its {@link #COLLISIONS} every {@link #PROCESS_TICKS} ticks (10 s): one of each of two items becomes one
 * other item. It needs a powered Particle Collider Section on each of its four horizontal sides, two blocks away (where
 * their models close into a ring) and facing it. Without them, or without room for the result, it pauses.
 * <p>
 * It holds up to 64 of each of two different items, and separately up to 64 results. Only items of a collision go in,
 * and next to one item only those that collide with it, so an item that could never be used cannot block it. Its item
 * capability ({@link #getItemHandler}), the same on every side, only gives out results.
 */
public class ParticleColliderInterfaceBlockEntity extends BlockEntity implements IHaveGoggleInformation, Clearable {
    public static final int PROCESS_TICKS = 10 * 20;
    public static final int REQUIRED_SECTIONS = 4;
    /** How far the sections are from the interface: one block of gap between them. */
    public static final int SECTION_DISTANCE = 2;
    private static final int CAPACITY = 64;
    private static final int INPUTS = 2; // slots 0 and 1
    private static final int OUTPUT = 2;
    private static final int SLOTS = 3;
    private static final String TAG_INVENTORY = "inventory";
    private static final String TAG_PROGRESS = "progress";

    /** One {@code first} and one {@code second} become one {@code result}. */
    private record Collision(Supplier<Item> first, Supplier<Item> second, Supplier<Item> result) {
        boolean uses(ItemStack stack) {
            return stack.is(first.get()) || stack.is(second.get());
        }

        boolean matches(ItemStack a, ItemStack b) {
            return a.is(first.get()) && b.is(second.get()) || a.is(second.get()) && b.is(first.get());
        }
    }

    private static final List<Collision> COLLISIONS = List.of(
            new Collision(ModItems.STABILISED_METALLIC_HYDROGEN, ModItems.IRIDIUM_INGOT, ModItems.HELIUM_3),
            new Collision(ModItems.ILIRIUM_ALLOY_INGOT, ModItems.PHOSPHOPHYLLITE_CRYSTAL, ModItems.COMPOSITE_CRYSTAL_LATTICE),
            new Collision(ModItems.SUBSTRATE, ModItems.COMPOSITE_CRYSTAL_LATTICE, () -> Items.ENDER_PEARL),
            new Collision(ModItems.STABILISED_METALLIC_HYDROGEN, ModItems.HELIUM_3, ModItems.ANTIMATTER),
            new Collision(ModItems.STABILISED_METALLIC_HYDROGEN, ModItems.ANTIMATTER, ModItems.HIGGS_BOSON));

    private final ItemStackHandler inventory = new ItemStackHandler(SLOTS) {
        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            if (slot == OUTPUT) return true; // Only the interface itself reaches this slot.
            ItemStack other = getStackInSlot(1 - slot);
            return other.isEmpty() ? isInput(stack) : collisionOf(stack, other) != null;
        }

        /** 64 of any item, also of ender pearls, which otherwise stack to 16. */
        @Override
        protected int getStackLimit(int slot, @NotNull ItemStack stack) {
            return CAPACITY;
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            // Clients show the contents on the goggles.
            if (level != null && !level.isClientSide) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    };

    /** What hoppers, funnels and chutes see: insert into the inputs, extract the results, nothing else. */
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
            return slot < INPUTS ? inventory.insertItem(slot, stack, simulate) : stack;
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return slot == OUTPUT ? inventory.extractItem(OUTPUT, amount, simulate) : ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return CAPACITY;
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return slot < INPUTS && inventory.isItemValid(slot, stack);
        }
    };

    private int progress;
    /** The sound instance playing for this interface. Only used on the client, by {@code client.ColliderSound}. */
    @Nullable
    public Object clientSound;

    public ParticleColliderInterfaceBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PARTICLE_COLLIDER_INTERFACE.get(), pos, state);
    }

    /** Whether {@code stack} is part of any collision. */
    public static boolean isInput(ItemStack stack) {
        return COLLISIONS.stream().anyMatch(collision -> collision.uses(stack));
    }

    @Nullable
    private static Collision collisionOf(ItemStack a, ItemStack b) {
        for (Collision collision : COLLISIONS) {
            if (collision.matches(a, b)) return collision;
        }
        return null;
    }

    /** The item capability on every side. */
    public IItemHandler getItemHandler() {
        return automation;
    }

    /** Puts as much of {@code stack} into the inputs as fits; returns the rest. */
    ItemStack insertInput(ItemStack stack) {
        for (int slot = 0; slot < INPUTS; slot++) stack = inventory.insertItem(slot, stack, false);
        return stack;
    }

    List<ItemStack> takeOutput() {
        List<ItemStack> taken = new ArrayList<>();
        takeAll(OUTPUT, taken);
        return taken;
    }

    List<ItemStack> takeInputs() {
        List<ItemStack> taken = new ArrayList<>();
        for (int slot = 0; slot < INPUTS; slot++) takeAll(slot, taken);
        progress = 0;
        return taken;
    }

    /** Empties a slot into {@code taken}, in stacks no larger than the item allows. */
    private void takeAll(int slot, List<ItemStack> taken) {
        while (!inventory.getStackInSlot(slot).isEmpty()) taken.add(inventory.extractItem(slot, CAPACITY, false));
    }

    void dropContents() {
        if (level == null) return;
        List<ItemStack> contents = takeInputs();
        contents.addAll(takeOutput());
        for (ItemStack stack : contents) {
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
        }
    }

    /**
     * Sable calls this on the original block when it moves the interface into a ship, before removing it. Without it,
     * the original would drop the items the moved interface also has.
     */
    @Override
    public void clearContent() {
        for (int slot = 0; slot < SLOTS; slot++) inventory.setStackInSlot(slot, ItemStack.EMPTY);
    }

    /**
     * How many powered sections stand two blocks away on a horizontal side and face the interface. Read from block
     * states only, so it works on the client too (for the goggles).
     */
    public static int countPoweredSections(BlockGetter level, BlockPos pos) {
        int count = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState state = level.getBlockState(pos.relative(side, SECTION_DISTANCE));
            if (state.getBlock() instanceof ParticleColliderSectionBlock
                    && state.getValue(ParticleColliderSectionBlock.FACING) == side.getOpposite()
                    && state.getValue(ParticleColliderSectionBlock.POWERED)) {
                count++;
            }
        }
        return count;
    }

    void serverTick() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        boolean active = process(serverLevel);
        BlockState state = getBlockState();
        if (state.getValue(ParticleColliderInterfaceBlock.ACTIVE) != active) {
            serverLevel.setBlock(worldPosition, state.setValue(ParticleColliderInterfaceBlock.ACTIVE, active),
                    Block.UPDATE_CLIENTS);
        }
    }

    /** One tick of work; whether there was any to do. */
    private boolean process(ServerLevel serverLevel) {
        Collision collision = collisionOf(inventory.getStackInSlot(0), inventory.getStackInSlot(1));
        if (collision == null) {
            if (progress != 0) {
                progress = 0;
                setChanged();
            }
            return false;
        }
        ItemStack result = new ItemStack(collision.result().get());
        if (!inventory.insertItem(OUTPUT, result, true).isEmpty()
                || countPoweredSections(serverLevel, worldPosition) < REQUIRED_SECTIONS) {
            return false;
        }
        progress++;
        if (progress >= PROCESS_TICKS) {
            progress = 0;
            for (int slot = 0; slot < INPUTS; slot++) inventory.extractItem(slot, 1, false);
            inventory.insertItem(OUTPUT, result, false);
        }
        setChanged();
        return true;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        if (level == null) return false;
        int sections = countPoweredSections(level, worldPosition);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.collider.title").forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.collider.sections").style(ChatFormatting.GRAY)
                .forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID).text(sections + " / " + REQUIRED_SECTIONS)
                .style(sections >= REQUIRED_SECTIONS ? ChatFormatting.AQUA : ChatFormatting.RED).forGoggles(tooltip, 1);
        for (int slot = 0; slot < INPUTS; slot++) addSlotToTooltip(tooltip, "gui.goggles.chamber.input", slot);
        addSlotToTooltip(tooltip, "gui.goggles.chamber.output", OUTPUT);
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

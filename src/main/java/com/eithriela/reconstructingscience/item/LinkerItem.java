package com.eithriela.reconstructingscience.item;

import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import com.eithriela.reconstructingscience.block.control.TerminalDeviceBlockEntity;
import com.eithriela.reconstructingscience.block.weapon.WeaponBlockEntity;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import dev.ryanhcode.sable.Sable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Binds devices to a Control Terminal. Right-click thrusters, weapons, a Control Seat and a Warp Core to select them
 * (again to deselect), then right-click the terminal to bind them all. Selecting a device that is already bound to
 * that terminal unbinds it instead. Sneak-right-click the air to clear the selection.
 * <p>
 * The selection is kept in the stack's custom data: the selected positions and the dimension they are in.
 */
public class LinkerItem extends Item {
    private static final String TAG_SELECTION = "selection";
    private static final String TAG_DIMENSION = "dimension";

    public LinkerItem(Properties properties) {
        super(properties);
    }

    private static boolean isDevice(BlockEntity be) {
        return ThrusterDriver.isThruster(be) || be instanceof TerminalDeviceBlockEntity;
    }

    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    private static List<BlockPos> selection(ItemStack stack, Level level) {
        CompoundTag tag = data(stack);
        List<BlockPos> positions = new ArrayList<>();
        if (!level.dimension().location().toString().equals(tag.getString(TAG_DIMENSION))) return positions;
        for (long pos : tag.getLongArray(TAG_SELECTION)) positions.add(BlockPos.of(pos));
        return positions;
    }

    private static void setSelection(ItemStack stack, Level level, List<BlockPos> positions) {
        if (positions.isEmpty()) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                tag.remove(TAG_SELECTION);
                tag.remove(TAG_DIMENSION);
            });
            return;
        }
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.put(TAG_SELECTION, new LongArrayTag(positions.stream().mapToLong(BlockPos::asLong).toArray()));
            tag.putString(TAG_DIMENSION, level.dimension().location().toString());
        });
    }

    private static int selectionSize(ItemStack stack) {
        return data(stack).getLongArray(TAG_SELECTION).length;
    }

    /** Handles the Linker's clicks on devices and terminals before the blocks' own right-click behaviour. */
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof LinkerItem)) return;
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockEntity be = ThrusterDriver.blockEntityAt(level, pos);
        boolean terminal = be instanceof ControlTerminalBlockEntity;
        if (!terminal && !isDevice(be)) return;

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (level.isClientSide) return;

        Player player = event.getEntity();
        if (terminal) {
            bind(stack, level, (ControlTerminalBlockEntity) be, player);
        } else {
            toggleSelected(stack, level, pos, be, player);
        }
    }

    private static void toggleSelected(ItemStack stack, Level level, BlockPos pos, BlockEntity be, Player player) {
        List<BlockPos> selected = selection(stack, level);
        if (selected.remove(pos)) {
            setSelection(stack, level, selected);
            message(player, Component.translatable("message.reconstructingscience.linker.deselected",
                    deviceName(be), selected.size()));
            return;
        }
        // Only one seat and one Warp Core per terminal: a newly selected one replaces any other selected one.
        if (be instanceof TerminalDeviceBlockEntity && !(be instanceof WeaponBlockEntity)) {
            selected.removeIf(other -> be.getClass().isInstance(ThrusterDriver.blockEntityAt(level, other)));
        }
        selected.add(pos);
        setSelection(stack, level, selected);
        message(player, Component.translatable("message.reconstructingscience.linker.selected",
                deviceName(be), selected.size()));
    }

    private static void bind(ItemStack stack, Level level, ControlTerminalBlockEntity terminal, Player player) {
        List<BlockPos> selected = selection(stack, level);
        if (selected.isEmpty()) {
            message(player, Component.translatable("message.reconstructingscience.linker.nothing_selected"));
            return;
        }
        BlockPos terminalPos = terminal.getBlockPos();
        Object ship = Sable.HELPER.getContaining(level, terminalPos);
        int bound = 0, unbound = 0, skipped = 0;
        for (BlockPos pos : selected) {
            BlockEntity be = ThrusterDriver.blockEntityAt(level, pos);
            // Devices must be on the same ship (or all on the ground), since the terminal flies its own ship.
            if (!isDevice(be) || Sable.HELPER.getContaining(level, pos) != ship) {
                skipped++;
                continue;
            }
            if (be instanceof TerminalDeviceBlockEntity device) {
                if (terminal.isDeviceBound(device)) {
                    terminal.unbindDevice(device);
                    unbound++;
                } else {
                    terminal.bindDevice(device);
                    bound++;
                }
            } else if (terminal.isThrusterBound(pos)) {
                terminal.unbindThruster(pos);
                unbound++;
            } else {
                terminal.bindThruster(pos);
                bound++;
            }
        }
        setSelection(stack, level, List.of());
        message(player, Component.translatable("message.reconstructingscience.linker.bound", bound, unbound));
        if (skipped > 0) {
            player.displayClientMessage(Component.translatable("message.reconstructingscience.linker.skipped", skipped)
                    .withStyle(ChatFormatting.RED), false);
        }
    }

    private static Component deviceName(BlockEntity be) {
        return be instanceof TerminalDeviceBlockEntity ? be.getBlockState().getBlock().getName()
                : Component.translatable("message.reconstructingscience.linker.thruster");
    }

    private static void message(Player player, Component text) {
        player.displayClientMessage(text, true);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown() || selectionSize(stack) == 0) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) {
            setSelection(stack, level, List.of());
            message(player, Component.translatable("message.reconstructingscience.linker.cleared"));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return selectionSize(stack) > 0;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        int count = selectionSize(stack);
        if (count > 0) {
            tooltip.add(Component.translatable("item.reconstructingscience.linker.selection", count)
                    .withStyle(ChatFormatting.AQUA));
        }
        tooltip.add(Component.translatable("item.reconstructingscience.linker.tooltip").withStyle(ChatFormatting.GRAY));
    }
}

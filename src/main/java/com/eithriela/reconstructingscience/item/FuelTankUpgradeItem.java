package com.eithriela.reconstructingscience.item;

import com.eithriela.reconstructingscience.block.warp.WarpCoreBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Right-clicking a Warp Core with it uses one up and raises the core's fuel capacity by one. Sneaking uses the whole
 * stack, or as much of it as the core can still take.
 */
public class FuelTankUpgradeItem extends Item {
    public FuelTankUpgradeItem(Properties properties) {
        super(properties);
    }

    /** Runs before the Warp Core's own click, which opens its GUI, and also while sneaking, which skips that click. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        if (!(level.getBlockEntity(context.getClickedPos()) instanceof WarpCoreBlockEntity core)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            Player player = context.getPlayer();
            int used = core.upgradeFuelCapacity(context.isSecondaryUseActive() ? stack.getCount() : 1);
            stack.consume(used, player);
            if (player != null) {
                player.displayClientMessage(Component.translatable(used > 0
                        ? "message.reconstructingscience.warp_core.fuel_capacity"
                        : "message.reconstructingscience.warp_core.fuel_capacity_max", core.getFuelCapacity()), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.reconstructingscience.fuel_tank_upgrade.tooltip")
                .withStyle(ChatFormatting.GRAY));
    }
}

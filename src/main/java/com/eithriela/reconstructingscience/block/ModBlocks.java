package com.eithriela.reconstructingscience.block;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.control.ControlSeatBlock;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlock;
import com.eithriela.reconstructingscience.block.holo.HoloprojectorBlock;
import com.eithriela.reconstructingscience.block.monitor.FlatscreenMonitorBlock;
import com.eithriela.reconstructingscience.item.ModItems;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;

import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ReconstructingScience.MODID);
    public static final DeferredBlock<Block> SLAG_BRICKS = registerBlock("slag_bricks",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(4f).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE_BRICKS)));

    public static final DeferredBlock<Block> SLAG_SMALL_BRICKS = registerBlock("slag_small_bricks",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(4f).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE_BRICKS)));
    public static final DeferredBlock<Block> MAGNESIUM_BRICKS = registerBlock("magnesium_bricks",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(4f).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE_BRICKS)));

    public static final DeferredBlock<Block> MAGNESIUM_SMALL_BRICKS = registerBlock("magnesium_small_bricks",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(4f).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE_BRICKS)));

    public static final DeferredBlock<FlatscreenMonitorBlock> FLATSCREEN_MONITOR = registerBlock("flatscreen_monitor",
            () -> new FlatscreenMonitorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY).strength(2f).sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<HoloprojectorBlock> HOLOPROJECTOR = registerBlock("holoprojector",
            () -> new HoloprojectorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(2f).sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<ControlTerminalBlock> CONTROL_TERMINAL = registerBlock("control_terminal",
            () -> new ControlTerminalBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(2f).sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<ControlSeatBlock> CONTROL_SEAT = registerBlock("control_seat",
            () -> new ControlSeatBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY).strength(1.5f).sound(SoundType.METAL).noOcclusion()));

    private static <T extends Block> DeferredBlock<T> registerBlock(String name, Supplier<T> block) {
        DeferredBlock<T> toReturn = BLOCKS.register(name, block);
        registerBlockItem(name, toReturn);
        return toReturn;
    }
    private static <T extends Block> void registerBlockItem(String name, DeferredBlock<T> block) {
        ModItems.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }
    public static void register(IEventBus eventBus) {
        BLOCKS.register(eventBus);
    }
}

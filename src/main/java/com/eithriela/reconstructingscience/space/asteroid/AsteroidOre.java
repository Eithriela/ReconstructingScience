package com.eithriela.reconstructingscience.space.asteroid;

import com.eithriela.reconstructingscience.block.ModBlocks;
import com.simibubi.create.AllBlocks;
import dev.propulsionteam.propulsionsimulated.registries.PropulsionBlocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Supplier;

/**
 * The ore an asteroid's veins are made of: an ore block and, where the ore has one, a raw ore block, which then makes
 * up most of the vein. Ores without a raw ore block (gems, redstone, ancient debris) come as the ore block alone.
 */
public enum AsteroidOre {
    IRON(() -> Blocks.IRON_ORE, () -> Blocks.RAW_IRON_BLOCK),
    LAPIS(() -> Blocks.LAPIS_ORE),
    COPPER(() -> Blocks.COPPER_ORE, () -> Blocks.RAW_COPPER_BLOCK),
    ZINC(() -> AllBlocks.ZINC_ORE.get(), () -> AllBlocks.RAW_ZINC_BLOCK.get()),

    GOLD(() -> Blocks.DEEPSLATE_GOLD_ORE, () -> Blocks.RAW_GOLD_BLOCK),
    DIAMOND(() -> Blocks.DEEPSLATE_DIAMOND_ORE),
    REDSTONE(() -> Blocks.DEEPSLATE_REDSTONE_ORE),

    TITANIUM(() -> ModBlocks.TITANIUM_ORE.get(), () -> ModBlocks.RAW_TITANIUM_BLOCK.get()),
    PLATINUM(() -> PropulsionBlocks.DEEPSLATE_PLATINUM_ORE.get(), () -> PropulsionBlocks.RAW_PLATINUM_BLOCK.get()),
    EMERALD(() -> Blocks.DEEPSLATE_EMERALD_ORE),
    NETHERITE(() -> Blocks.ANCIENT_DEBRIS);

    private final Supplier<? extends Block> ore;
    private final Supplier<? extends Block> rawBlock;

    AsteroidOre(Supplier<? extends Block> ore) {
        this(ore, ore);
    }

    AsteroidOre(Supplier<? extends Block> ore, Supplier<? extends Block> rawBlock) {
        this.ore = ore;
        this.rawBlock = rawBlock;
    }

    BlockState ore() {
        return ore.get().defaultBlockState();
    }

    /** The raw ore block, or the ore itself if it has none. */
    BlockState rawBlock() {
        return rawBlock.get().defaultBlockState();
    }
}

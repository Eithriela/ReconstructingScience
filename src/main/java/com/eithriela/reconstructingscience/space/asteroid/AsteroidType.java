package com.eithriela.reconstructingscience.space.asteroid;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * What an asteroid is made of, and how common that is at different distances from the star. The three chances are
 * percentages for the zone closer than {@link #INNER_ZONE_END}, the one up to {@link #MIDDLE_ZONE_END} and everything
 * beyond; each column adds up to 100.
 */
public enum AsteroidType {
    STONE(5, 65, 30, () -> Blocks.STONE, () -> Blocks.COBBLESTONE,
            AsteroidOre.IRON, AsteroidOre.LAPIS, AsteroidOre.COPPER, AsteroidOre.ZINC),
    DEEPSLATE(40, 30, 0, () -> Blocks.DEEPSLATE, () -> Blocks.TUFF,
            AsteroidOre.GOLD, AsteroidOre.DIAMOND, AsteroidOre.REDSTONE),
    BLACKSTONE(55, 5, 10, () -> Blocks.BLACKSTONE, () -> Blocks.BASALT,
            AsteroidOre.TITANIUM, AsteroidOre.PLATINUM, AsteroidOre.EMERALD, AsteroidOre.NETHERITE),
    /** Has no ore blocks. One of its chunks has a Create: Ore Excavation vein (see {@link Asteroid#veinChunk()}). */
    ICE(0, 0, 60, () -> Blocks.BLUE_ICE, () -> Blocks.SNOW_BLOCK);

    /** Zone borders around a G-type star, in blocks. {@link AsteroidField} scales them to other stars. */
    static final double INNER_ZONE_END = 10_000.0;
    static final double MIDDLE_ZONE_END = 50_000.0;

    private final int innerChance;
    private final int middleChance;
    private final int outerChance;
    private final Supplier<Block> rock;
    private final Supplier<Block> patches;
    private final List<AsteroidOre> ores;

    AsteroidType(int innerChance, int middleChance, int outerChance, Supplier<Block> rock, Supplier<Block> patches,
                 AsteroidOre... ores) {
        this.innerChance = innerChance;
        this.middleChance = middleChance;
        this.outerChance = outerChance;
        this.rock = rock;
        this.patches = patches;
        this.ores = List.of(ores);
    }

    /**
     * Picks a type for an asteroid.
     *
     * @param distance distance from the star, scaled to a G-type star
     */
    static AsteroidType pick(double distance, RandomSource random) {
        int roll = random.nextInt(100);
        for (AsteroidType type : values()) {
            roll -= type.chanceAt(distance);
            if (roll < 0) {
                return type;
            }
        }
        throw new IllegalStateException("Asteroid type chances add up to less than 100 at distance " + distance);
    }

    int chanceAt(double distance) {
        return distance < INNER_ZONE_END ? innerChance : distance < MIDDLE_ZONE_END ? middleChance : outerChance;
    }

    /** The ore of one asteroid of this type, each equally likely, or {@code null} if the type has none. */
    @Nullable
    AsteroidOre pickOre(RandomSource random) {
        return ores.isEmpty() ? null : ores.get(random.nextInt(ores.size()));
    }

    /** The main block. */
    BlockState rock() {
        return rock.get().defaultBlockState();
    }

    /** The block that is interspersed with {@link #rock()} in patches. */
    BlockState patches() {
        return patches.get().defaultBlockState();
    }
}

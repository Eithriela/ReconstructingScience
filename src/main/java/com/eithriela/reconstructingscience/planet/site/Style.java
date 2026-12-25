package com.eithriela.reconstructingscience.planet.site;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.planet.PlanetBlocks;
import com.eithriela.reconstructingscience.planet.PlanetClimate;
import com.eithriela.reconstructingscience.planet.PlanetPalette;
import com.eithriela.reconstructingscience.planet.PlanetRandom;
import com.eithriela.reconstructingscience.planet.PlanetType;
import com.eithriela.reconstructingscience.planet.Rgb;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootTable;

import java.util.ArrayList;
import java.util.List;

/**
 * How one culture on one planet builds: its materials, colours, favourite shapes and proportions, and what has become
 * of it. Every site of the culture shares its style, and no two planets share one.
 *
 * @param ruin    0 (as new) to 1 (little is left)
 * @param living  whether someone still lives there
 * @param twist   how far towers turn on their way up, in radians
 * @param grandeur scales the size of buildings
 */
record Style(PlanetBlocks.Material main, PlanetBlocks.Material second, PlanetBlocks.Material roof, BlockState glow,
             BlockState glass, BlockState floor, BlockState path, BlockState banner, BlockState leaves, Shape shape,
             Roof roofShape, double ruin, boolean living, boolean life, double twist, double grandeur, int storey,
             int windowRhythm, int variant, EntityType<?> guard, ResourceKey<LootTable> loot, long seed) {
    enum Roof { FLAT, BATTLEMENTS, CONE, SPIRE, DOME, ONION, STEPPED, PAGODA }

    static Style create(SiteKind kind, PlanetClimate climate, PlanetBlocks blocks, PlanetPalette palette, PlanetRandom r) {
        PlanetType type = climate.type();
        String theme = r.pick(kind.themes);
        // Half of the cultures build with stone that looks like the ground they stand on.
        Rgb wanted = r.chance(0.5) ? PlanetPalette.pickColour(climate.swatches(), r)
                : Rgb.hsv(r.next(), r.range(0.05, 0.6), r.range(0.3, 0.95));
        PlanetBlocks.Material main = material(blocks, theme, wanted, type, r, 0.0);
        PlanetBlocks.Material second = material(blocks, theme, Rgb.hsv(r.next(), r.range(0.05, 0.5), r.range(0.2, 0.9)), type, r, 0.0);
        PlanetBlocks.Material roof = material(blocks, r.chance(0.6) ? theme : r.pick("medieval", "alien"),
                Rgb.hsv(r.next(), r.range(0.35, 0.9), r.range(0.25, 0.75)), type, r, 0.12);
        BlockState glow = r.pick(blocks.role("glow")).state();
        if (glow.is(Blocks.MAGMA_BLOCK) && type.habitable()) glow = Blocks.SHROOMLIGHT.defaultBlockState();
        boolean scifi = theme.equals("scifi");
        boolean living = type.habitable() && r.chance(switch (kind) {
            case VILLAGE -> 0.85;
            case CASTLE -> 0.45;
            case CITY -> 0.25;
            case DOMES -> 0.35;
            default -> 0.0;
        });
        double ruin = living ? 0.0 : switch (kind) {
            case CITY -> r.range(0.3, 0.8);
            case OUTPOST, DOMES -> r.range(0.05, 0.5);
            case WRECK -> r.range(0.25, 0.5);
            case PROBE -> 0.0;
            default -> r.range(0.05, 0.6);
        };
        EntityType<?> guard = switch (type) {
            case ICY, SNOWY, FROZEN_OCEAN -> r.pick(EntityType.STRAY, EntityType.STRAY, EntityType.SKELETON);
            case ARID, SAVANNA -> r.pick(EntityType.HUSK, EntityType.SPIDER, EntityType.SKELETON);
            case VOLCANIC, TOXIC -> r.pick(EntityType.MAGMA_CUBE, EntityType.BLAZE, EntityType.WITHER_SKELETON);
            case SWAMP -> r.pick(EntityType.BOGGED, EntityType.SPIDER, EntityType.CAVE_SPIDER);
            default -> r.pick(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER, EntityType.CAVE_SPIDER);
        };
        String loot = switch (kind) {
            case CITY -> scifi ? "scifi" : "city";
            case VILLAGE -> "village";
            case CASTLE, SPIRE -> "castle";
            case TEMPLE, MONOLITHS -> "temple";
            default -> "scifi";
        };
        BlockState leaves = blocks.role("leaves").isEmpty() ? Blocks.OAK_LEAVES.defaultBlockState()
                : com.eithriela.reconstructingscience.planet.Voxels.persistent(PlanetPalette.match(blocks.role("leaves"),
                Rgb.of(climate.colours().foliage()), 4, r, e -> true));
        return new Style(main, second, roof, glow, r.pick(blocks.role("glass")).state(),
                (r.chance(0.5) ? second : main).wall().getFirst().defaultBlockState(),
                PlanetPalette.match(blocks.roles("rock", "soil"), r.chance(0.5) ? second.color() : main.color(), 8, r, e -> true),
                PlanetPalette.match(blocks.role("wool"), Rgb.hsv(r.next(), 0.8, 0.8), 3, r, e -> true), leaves,
                scifi ? r.pick(Shape.ROUND, Shape.SQUARE, Shape.OCTAGON, Shape.HEXAGON) : r.pick(Shape.values()),
                r.pick(Roof.values()), ruin, living, type.habitable(), r.chance(0.3) ? r.range(-1.6, 1.6) : 0.0,
                r.range(0.75, 1.45), r.range(4, 6), r.range(2, 5), r.nextInt(1000), guard,
                ResourceKey.create(Registries.LOOT_TABLE, ReconstructingScience.id("chests/planet/" + loot)), r.nextLong());
    }

    private static PlanetBlocks.Material material(PlanetBlocks blocks, String theme, Rgb wanted, PlanetType type,
                                                  PlanetRandom r, double saturation) {
        List<PlanetBlocks.Material> fitting = new ArrayList<>();
        for (PlanetBlocks.Material material : blocks.materials()) {
            // Wood only where trees grow.
            if (material.has(theme) && (type.habitable() || !material.name().startsWith("wood"))
                    && material.color().saturation() >= saturation) {
                fitting.add(material);
            }
        }
        if (fitting.isEmpty()) return blocks.materials().getFirst();
        return r.weighted(fitting, m -> Math.exp(-m.color().distance(wanted) * 7.0) + 0.004);
    }

    private static long at(long seed, int x, int y, int z) {
        return PlanetRandom.hash(seed, x, y, z);
    }

    /** A wall block, weathered as much as the ruin is old. */
    BlockState wall(PlanetBlocks.Material material, int x, int y, int z) {
        long hash = at(seed, x, y, z);
        List<Block> from = PlanetRandom.unit(hash) < ruin * 0.75 ? material.worn() : material.wall();
        return from.get((int) Math.floorMod(PlanetRandom.mix(hash), (long) from.size())).defaultBlockState();
    }

    /** One of a few variations of this style, for the buildings of a city. */
    Style varied(PlanetRandom r) {
        boolean swap = r.chance(0.35);
        return new Style(swap ? second : main, swap ? main : second, roof, glow, glass, floor, path, banner, leaves,
                r.chance(0.6) ? shape : r.pick(Shape.values()), r.chance(0.6) ? roofShape : r.pick(Roof.values()),
                ruin, living, life, r.chance(0.7) ? twist : 0.0, grandeur, storey, windowRhythm, variant, guard, loot,
                r.nextLong());
    }
}

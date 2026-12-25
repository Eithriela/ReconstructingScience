package com.eithriela.reconstructingscience.planet;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The rocks, dust, ice and glowing blocks one planet is made of. They are matched to the main colours of its texture,
 * so the planet looks from the ground as it did from space, with enough chance in the choice that two planets with the
 * same texture still differ.
 */
public final class PlanetPalette {
    /** The ground of one kind of place: a surface block, what is under it, and how deep that goes. */
    public record Ground(BlockState top, BlockState under, int depth, BlockState patch) {
    }

    private final BlockState rock;
    private final BlockState deepRock;
    private final List<BlockState> strata;
    private final boolean banded;
    private final double bandHeight;
    private final List<Ground> grounds;
    private final BlockState ice;
    private final BlockState accent;
    private final BlockState glow;

    PlanetPalette(PlanetClimate climate, PlanetBlocks blocks, PlanetRandom random) {
        PlanetType type = climate.type();
        List<TexturePalette.Swatch> swatches = climate.swatches();
        boolean cold = climate.temperature() < 265.0;
        Rgb main = pickColour(swatches, random);

        List<PlanetBlocks.Entry> rocks = blocks.role("rock");
        List<PlanetBlocks.Entry> loose = new ArrayList<>(blocks.role("loose"));
        // Concrete powder turns into concrete next to water.
        boolean wet = type.habitable() || type == PlanetType.ICY;
        if (wet) loose.removeIf(entry -> entry.state().getBlock() instanceof net.minecraft.world.level.block.ConcretePowderBlock);
        List<PlanetBlocks.Entry> hard = new ArrayList<>(rocks);
        switch (type) {
            case VOLCANIC -> {
                hard.removeIf(entry -> entry.color().luma() > 0.62);
                hard.addAll(blocks.role("deep"));
            }
            case ICY -> hard.addAll(blocks.role("deep"));
            default -> { }
        }

        this.rock = type.habitable() && random.chance(0.5) ? Blocks.STONE.defaultBlockState()
                : match(hard, type == PlanetType.ICY ? main.scale(0.75) : main, 5, random, e -> true);
        Rgb rockColour = colourOf(rocks, rock, main);
        this.deepRock = type.habitable() && random.chance(0.4) ? Blocks.DEEPSLATE.defaultBlockState()
                : match(blocks.role("deep"), rockColour.scale(0.35), 4, random, e -> e.state() != rock);
        this.banded = random.chance(type == PlanetType.ARID || type == PlanetType.MARTIAN ? 0.8 : type.habitable() ? 0.2 : 0.45);
        this.bandHeight = random.range(3.0, 11.0);
        List<BlockState> layers = new ArrayList<>();
        int layerCount = random.range(banded ? 3 : 2, banded ? 7 : 4);
        for (int i = 0; i < layerCount; i++) {
            Rgb target = i % 2 == 0 ? rockColour.scale(random.range(0.75, 1.3)) : pickColour(swatches, random);
            layers.add(match(hard, target, 5, random, e -> true));
        }
        this.strata = List.copyOf(layers);
        this.ice = random.pick(Blocks.PACKED_ICE, Blocks.PACKED_ICE, Blocks.BLUE_ICE).defaultBlockState();
        this.accent = match(blocks.role("exotic"), type.habitable() ? Rgb.hsv(random.next(), 0.6, 0.7) : pickColour(swatches, random),
                6, random, e -> true);
        this.glow = type == PlanetType.VOLCANIC || type == PlanetType.TOXIC
                ? Blocks.MAGMA_BLOCK.defaultBlockState()
                : random.pick(blocks.role("glow")).state();

        // One ground per main colour of the texture, so the planet's different regions show up on the surface.
        List<Ground> result = new ArrayList<>();
        int count = random.range(4, 6);
        for (int i = 0; i < count; i++) {
            Rgb colour = i < swatches.size() && random.chance(0.7) ? swatches.get(i).color() : pickColour(swatches, random);
            colour = jitter(colour, random);
            result.add(ground(type, cold, blocks, hard, loose, colour, i, random));
        }
        this.grounds = List.copyOf(result);
    }

    private Ground ground(PlanetType type, boolean cold, PlanetBlocks blocks, List<PlanetBlocks.Entry> hard,
                          List<PlanetBlocks.Entry> loose, Rgb colour, int index, PlanetRandom random) {
        BlockState solid = match(hard, colour, 4, random, e -> true);
        BlockState dust = match(loose, colour, 4, random, e -> true);
        BlockState snow = Blocks.SNOW_BLOCK.defaultBlockState();
        return switch (type) {
            case ICY -> {
                BlockState frozen = colour.luma() > 0.6 || random.chance(0.45)
                        ? random.pick(snow, snow, ice, Blocks.PACKED_ICE.defaultBlockState()) : solid;
                yield new Ground(frozen, random.pick(ice, snow, solid), random.range(2, 9), random.pick(solid, ice, dust));
            }
            case VOLCANIC, TOXIC -> new Ground(random.chance(0.35) ? dust : solid, solid, random.range(1, 5),
                    index % 3 == 0 ? glow : random.pick(accent, deepRock, dust));
            case MARTIAN -> new Ground(random.chance(0.7) ? dust : solid, random.pick(dust, solid), random.range(2, 6),
                    cold && random.chance(0.35) ? snow : solid);
            case ROCKY -> new Ground(random.chance(0.45) ? dust : solid, random.pick(dust, solid), random.range(1, 6),
                    cold && random.chance(0.45) ? random.pick(snow, ice) : random.pick(solid, accent, strata.getFirst()));
            // The custom biomes of planets with life: living ground, or bare in dry biomes.
            default -> {
                BlockState living = match(blocks.role("moss"), colour, 5, random, e -> true);
                yield new Ground(index % 3 == 2 ? dust : living, random.pick(Blocks.DIRT.defaultBlockState(),
                        Blocks.ROOTED_DIRT.defaultBlockState(), match(blocks.role("soil"), colour, 3, random, e -> true)),
                        random.range(2, 5), random.pick(dust, solid, accent));
            }
        };
    }

    /** A main colour of the texture, more likely the more of the planet it covers. */
    public static Rgb pickColour(List<TexturePalette.Swatch> swatches, PlanetRandom random) {
        TexturePalette.Swatch swatch = random.weighted(swatches, s -> Math.sqrt(s.share()));
        return jitter(swatch == null ? swatches.getFirst().color() : swatch.color(), random);
    }

    private static Rgb jitter(Rgb colour, PlanetRandom random) {
        double light = Math.exp(random.gaussian() * 0.12);
        return new Rgb(colour.r() * light * Math.exp(random.gaussian() * 0.05), colour.g() * light * Math.exp(random.gaussian() * 0.05),
                colour.b() * light * Math.exp(random.gaussian() * 0.05));
    }

    /** One of the {@code among} blocks closest in colour, more likely the closer it is. */
    public static BlockState match(List<PlanetBlocks.Entry> entries, Rgb colour, int among, PlanetRandom random,
                            Predicate<PlanetBlocks.Entry> filter) {
        List<PlanetBlocks.Entry> sorted = new ArrayList<>(entries.stream().filter(filter).toList());
        if (sorted.isEmpty()) return Blocks.STONE.defaultBlockState();
        sorted.sort(java.util.Comparator.comparingDouble(e -> e.color().distance(colour)));
        List<PlanetBlocks.Entry> nearest = sorted.subList(0, Math.min(among, sorted.size()));
        double best = nearest.getFirst().color().distance(colour);
        return random.weighted(nearest, e -> Math.exp(-(e.color().distance(colour) - best) * 22.0)).state();
    }

    private static Rgb colourOf(List<PlanetBlocks.Entry> entries, BlockState state, Rgb fallback) {
        for (PlanetBlocks.Entry entry : entries) if (entry.state() == state) return entry.color();
        return fallback;
    }

    public BlockState rock() {
        return rock;
    }

    public BlockState deepRock() {
        return deepRock;
    }

    /** Rocks found in layers (if {@link #banded}) or patches inside the main rock. */
    public List<BlockState> strata() {
        return strata;
    }

    public boolean banded() {
        return banded;
    }

    public double bandHeight() {
        return bandHeight;
    }

    public List<Ground> grounds() {
        return grounds;
    }

    public Ground ground(int index) {
        return grounds.get(Math.floorMod(index, grounds.size()));
    }

    public BlockState ice() {
        return ice;
    }

    public BlockState accent() {
        return accent;
    }

    public BlockState glow() {
        return glow;
    }
}

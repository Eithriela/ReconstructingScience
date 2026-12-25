package com.eithriela.reconstructingscience.planet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The plants that evolved on one planet: a few species of trees, each with its own way of growing, wood and leaves,
 * and a few smaller plants. They grow in this mod's own biomes; on the stranger planets also among the plants of
 * other biomes.
 */
public final class PlanetFlora {
    public enum Trunk { STRAIGHT, LEANING, FORKED, SPIRAL, SWOLLEN, STILTS }

    public enum Crown { BALL, CONE, UMBRELLA, DISCS, WEEPING, BULB, CAP, FRONDS, TUFTS, BARE, SPONGE }

    /** One species of tree. */
    public record Species(Trunk trunk, Crown crown, BlockState wood, BlockState leaves, BlockState fruit, int minHeight,
                          int maxHeight, double thickness, double spread, double fruitChance, double density) {
        @Override
        public String toString() {
            return trunk + "/" + crown + " " + minHeight + "-" + maxHeight;
        }
    }

    /** What grows in one biome. */
    private record Growth(List<Species> trees, double treesPerChunk, List<BlockState> plants, int patches) {
    }

    private final List<Species> species = new ArrayList<>();
    private final Map<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>, Growth> growth = new HashMap<>();

    PlanetFlora(PlanetClimate climate, PlanetBiomes biomes, PlanetBlocks blocks, PlanetRandom random) {
        if (!climate.type().habitable()) return;
        Rgb leafColour = Rgb.of(climate.colours().foliage());
        int count = random.range(2, 6);
        for (int i = 0; i < count; i++) species.add(species(climate, blocks, leafColour, random.fork("species" + i)));
        List<PlanetBlocks.Entry> plantBlocks = blocks.role("plants");
        List<BlockState> plants = new ArrayList<>();
        double plantHue = random.next();
        if (!plantBlocks.isEmpty()) {
            for (int i = 0, n = random.range(4, 9); i < n; i++) {
                // Mostly one range of colours a planet.
                Rgb wanted = Rgb.hsv(plantHue + random.gaussian() * 0.12, 0.6, 0.65);
                plants.add(PlanetPalette.match(plantBlocks, wanted, 9, random, e -> true));
            }
        }
        for (PlanetBiomes.Slot slot : biomes.land()) {
            PlanetRandom r = random.fork("growth/" + slot.biome().getRegisteredName());
            double trees;
            int patches;
            if (slot.custom() != null) {
                trees = switch (slot.custom()) {
                    case FUNGAL_FOREST, TENDRIL_WOODS, FROZEN_CANOPY -> r.range(3.0, 9.0);
                    case CRYSTAL_GROVE, GLOW_MARSH -> r.range(1.2, 4.0);
                    case ALIEN_MEADOW, SPORE_PLAINS -> r.range(0.1, 0.9);
                    case PETRIFIED_REEF -> r.range(0.8, 3.0);
                    default -> r.range(0.0, 0.08);
                };
                patches = switch (slot.custom()) {
                    case SALT_FLATS, GLASS_DESERT, BONE_DESERT -> r.range(0, 1);
                    case ALIEN_MEADOW, GLOW_MARSH, SPORE_PLAINS -> r.range(6, 14);
                    default -> r.range(3, 8);
                };
            } else {
                double strange = Math.max(0.0, biomes.alienness() - 0.2);
                if (!r.chance(strange * 1.2)) continue;
                trees = r.range(0.1, 1.6) * strange;
                patches = r.range(0, 3);
            }
            List<Species> here = r.sample(species, r.range(1, Math.min(3, species.size())), Species::density);
            List<BlockState> small = plants.isEmpty() ? List.of() : r.sample(plants, r.range(2, 4), p -> 1.0);
            growth.put(slot.biome(), new Growth(here, trees, small, patches));
        }
    }

    private static Species species(PlanetClimate climate, PlanetBlocks blocks, Rgb leafColour, PlanetRandom r) {
        Crown crown = r.weighted(List.of(Crown.values()), c -> switch (c) {
            case CAP -> climate.type() == PlanetType.SWAMP ? 3.0 : 1.5;
            case CONE -> climate.type().frozen() || climate.type() == PlanetType.ALPINE ? 4.0 : 0.8;
            case UMBRELLA, FRONDS -> climate.type() == PlanetType.SAVANNA || climate.type() == PlanetType.TROPICAL
                    || climate.type() == PlanetType.ARID ? 2.5 : 1.0;
            case BARE -> 0.5;
            default -> 1.0;
        });
        Trunk trunk = crown == Crown.CAP ? r.pick(Trunk.STRAIGHT, Trunk.LEANING, Trunk.SWOLLEN)
                : crown == Crown.CONE ? Trunk.STRAIGHT : r.pick(Trunk.values());
        boolean fleshy = crown == Crown.CAP || crown == Crown.SPONGE || r.chance(0.22);
        Rgb wanted = Rgb.hsv(leafColour.hue() + r.gaussian() * (r.chance(0.4) ? 0.25 : 0.05),
                Mth.clamp(leafColour.saturation() + r.range(-0.1, 0.3), 0.2, 0.95), r.range(0.35, 0.85));
        BlockState leaves = fleshy
                ? PlanetPalette.match(blocks.roles("exotic", "wool"), wanted, 5, r, e -> !e.state().is(net.minecraft.tags.BlockTags.CORAL_BLOCKS))
                : Voxels.persistent(PlanetPalette.match(blocks.role("leaves"), wanted, 6, r, e -> true));
        BlockState wood = PlanetPalette.match(blocks.role("log"), Rgb.hsv(r.next(), r.range(0.1, 0.6), r.range(0.2, 0.85)), 8, r, e -> true);
        BlockState fruit = r.pick(blocks.role("glow")).state();
        if (fruit.is(Blocks.MAGMA_BLOCK)) fruit = Blocks.SHROOMLIGHT.defaultBlockState();
        // Weak gravity lets plants grow taller.
        double tall = Mth.clamp(Math.pow(Math.max(climate.gravity(), 0.2), -0.6), 0.85, 1.7) * (r.chance(0.18) ? r.range(1.6, 2.4) : 1.0);
        int min = (int) (r.range(4, 9) * tall);
        int max = Math.min(34, (int) (min * r.range(1.3, 2.2)) + 1);
        double thickness = max > 18 ? r.range(1.2, 2.2) : r.chance(0.25) ? r.range(0.9, 1.6) : 0.5;
        double spread = Mth.clamp(max * r.range(0.22, 0.42), 2.0, 8.0);
        return new Species(trunk, crown, wood, leaves, fruit, min, max, thickness, spread,
                r.chance(0.35) ? r.range(0.01, 0.06) : 0.0, r.range(0.4, 2.0));
    }

    public List<Species> species() {
        return species;
    }

    /** Plants one chunk. */
    void generate(Site site, PlanetRandom random) {
        Growth centre = growth.get(site.biomeAt(8, 8));
        if (growth.isEmpty()) return;
        double most = centre == null ? 0.0 : centre.treesPerChunk;
        for (int[] corner : new int[][]{{0, 0}, {15, 0}, {0, 15}, {15, 15}}) {
            Growth other = growth.get(site.biomeAt(corner[0], corner[1]));
            if (other != null) most = Math.max(most, other.treesPerChunk);
        }
        int trees = (int) most + (random.chance(most - Math.floor(most)) ? 1 : 0);
        for (int i = 0; i < trees; i++) {
            int dx = random.nextInt(16);
            int dz = random.nextInt(16);
            Growth here = growth.get(site.biomeAt(dx, dz));
            if (here == null || here.trees.isEmpty() || !random.chance(here.treesPerChunk / most)) continue;
            BlockPos ground = site.ground(dx, dz);
            if (ground == null || !site.steady(dx, dz, 3)) continue;
            grow(random.weighted(here.trees, Species::density), ground, site.voxels(), random);
        }
        if (centre == null || centre.plants.isEmpty()) return;
        for (int i = 0; i < centre.patches; i++) {
            BlockState plant = random.pick(centre.plants);
            int cx = random.nextInt(16);
            int cz = random.nextInt(16);
            for (int j = 0, n = random.range(3, 14); j < n; j++) {
                int dx = cx + (int) Math.round(random.gaussian() * 2.6);
                int dz = cz + (int) Math.round(random.gaussian() * 2.6);
                if ((dx | dz) < 0 || dx > 15 || dz > 15) continue;
                BlockPos ground = site.ground(dx, dz);
                if (ground != null) plant(site.level(), ground.above(), plant);
            }
        }
    }

    static void plant(WorldGenLevel level, BlockPos pos, BlockState plant) {
        if (!level.isEmptyBlock(pos)) return;
        Optional<BlockState> fitted = fit(level, pos, plant);
        if (fitted.isEmpty()) return;
        level.setBlock(pos, fitted.get(), 2);
        if (plant.getBlock() instanceof DoublePlantBlock && level.isEmptyBlock(pos.above())) {
            level.setBlock(pos.above(), plant.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), 2);
        }
    }

    private static Optional<BlockState> fit(WorldGenLevel level, BlockPos pos, BlockState plant) {
        BlockState state = plant;
        if (state.hasProperty(BlockStateProperties.WATERLOGGED)) state = state.setValue(BlockStateProperties.WATERLOGGED, false);
        if (state.hasProperty(BlockStateProperties.FACING)) state = state.setValue(BlockStateProperties.FACING, Direction.UP);
        if (state.getBlock() instanceof DoublePlantBlock && !level.isEmptyBlock(pos.above())) return Optional.empty();
        return state.canSurvive(level, pos) ? Optional.of(state) : Optional.empty();
    }

    /** Grows one tree on top of {@code ground}. */
    public static void grow(Species s, BlockPos ground, Voxels v, PlanetRandom r) {
        double x = ground.getX();
        double y = ground.getY() + 1.0;
        double z = ground.getZ();
        int height = r.range(s.minHeight, s.maxHeight);
        double angle = r.range(0.0, Mth.TWO_PI);
        double spread = s.spread * r.range(0.75, 1.2) * Math.min(1.0, 0.45 + 0.55 * height / s.maxHeight);
        double thick = s.thickness;
        switch (s.trunk) {
            case STRAIGHT -> {
                v.limb(x, y - 1.0, z, x, y + height, z, thick, thick * 0.6, s.wood);
                crown(s, v, x, y + height, z, spread, height, r);
            }
            case LEANING -> {
                double lean = height * r.range(0.2, 0.45);
                double mx = x + Math.cos(angle) * lean * 0.3;
                double mz = z + Math.sin(angle) * lean * 0.3;
                double tx = x + Math.cos(angle) * lean;
                double tz = z + Math.sin(angle) * lean;
                v.limb(x, y - 1.0, z, mx, y + height * 0.55, mz, thick, thick * 0.8, s.wood);
                v.limb(mx, y + height * 0.55, mz, tx, y + height, tz, thick * 0.8, thick * 0.6, s.wood);
                crown(s, v, tx, y + height, tz, spread, height, r);
            }
            case FORKED -> {
                double fork = height * r.range(0.3, 0.6);
                v.limb(x, y - 1.0, z, x, y + fork, z, thick, thick * 0.8, s.wood);
                int arms = r.range(2, 4);
                for (int i = 0; i < arms; i++) {
                    double a = angle + Mth.TWO_PI * i / arms + r.range(-0.4, 0.4);
                    double reach = Math.min(6.0, height * r.range(0.25, 0.45));
                    double top = fork + (height - fork) * r.range(0.7, 1.0);
                    double tx = x + Math.cos(a) * reach;
                    double tz = z + Math.sin(a) * reach;
                    v.limb(x, y + fork, z, tx, y + top, tz, thick * 0.7, 0.5, s.wood);
                    crown(s, v, tx, y + top, tz, spread * 0.65, height * 0.7, r);
                }
            }
            case SPIRAL -> {
                double radius = r.range(1.0, 2.2);
                double turns = r.range(0.8, 1.8);
                double px = x;
                double pz = z;
                int steps = Math.max(6, height);
                for (int i = 1; i <= steps; i++) {
                    double t = (double) i / steps;
                    double grown = radius * Math.sin(t * Math.PI * 0.9 + 0.1);
                    double nx = x + Math.cos(angle + t * turns * Mth.TWO_PI) * grown;
                    double nz = z + Math.sin(angle + t * turns * Mth.TWO_PI) * grown;
                    v.limb(px, y + height * (t - 1.0 / steps) - (i == 1 ? 1.0 : 0.0), pz, nx, y + height * t, nz, thick, thick * 0.9, s.wood);
                    px = nx;
                    pz = nz;
                }
                crown(s, v, px, y + height, pz, spread, height, r);
            }
            case SWOLLEN -> {
                double belly = Math.max(1.4, thick * 1.9);
                v.limb(x, y - 1.0, z, x, y + height * 0.35, z, belly * 0.8, belly, s.wood);
                v.limb(x, y + height * 0.35, z, x, y + height, z, belly, 0.6, s.wood);
                crown(s, v, x, y + height, z, spread, height, r);
            }
            case STILTS -> {
                double knee = Math.max(2.0, height * r.range(0.25, 0.4));
                int legs = r.range(3, 5);
                for (int i = 0; i < legs; i++) {
                    double a = angle + Mth.TWO_PI * i / legs;
                    double reach = r.range(1.6, 3.2);
                    v.limb(x + Math.cos(a) * reach, y - 2.0, z + Math.sin(a) * reach, x, y + knee, z, 0.5, 0.5, s.wood);
                }
                v.limb(x, y + knee, z, x, y + height, z, thick, thick * 0.6, s.wood);
                crown(s, v, x, y + height, z, spread, height, r);
            }
        }
    }

    private static void crown(Species s, Voxels v, double x, double y, double z, double spread, double height,
                              PlanetRandom r) {
        BlockState leaves = s.leaves;
        switch (s.crown) {
            case BALL -> v.ellipsoid(x, y, z, spread, spread * 0.8, spread, 0.5, r, leaves);
            case BULB -> {
                v.ellipsoid(x, y, z, spread * 0.8, spread * 0.8, spread * 0.8, 0.0, r, leaves);
                v.limb(x, y + spread * 0.6, z, x, y + spread * 1.7, z, spread * 0.4, 0.4, leaves);
            }
            case CONE -> {
                double top = y + 2.0;
                double bottom = y - height * 0.75;
                for (int cy = Mth.floor(top); cy >= bottom; cy--) {
                    double t = (top - cy) / (top - bottom);
                    double tier = 1.0 - 0.45 * ((top - cy) % 3.0) / 3.0;
                    v.disc(x, cy, z, spread * 0.9 * t * tier + 0.4, leaves);
                }
            }
            case UMBRELLA -> {
                v.disc(x, Mth.floor(y) + 1, z, spread * 0.65, leaves);
                v.disc(x, Mth.floor(y), z, spread * 1.25, leaves);
                for (int i = 0; i < 5; i++) {
                    double a = Mth.TWO_PI * i / 5.0 + 0.3;
                    v.limb(x, y - 2.0, z, x + Math.cos(a) * spread * 0.8, y - 0.6, z + Math.sin(a) * spread * 0.8, 0.5, 0.5, s.wood);
                }
            }
            case DISCS -> {
                int layers = Math.max(2, (int) (height / 4.0));
                for (int i = 0; i < layers; i++) {
                    v.disc(x, Mth.floor(y - i * 3.0), z, spread * (0.55 + 0.5 * i / layers) * r.range(0.85, 1.1), leaves);
                }
            }
            case WEEPING -> {
                v.ellipsoid(x, y, z, spread, spread * 0.45, spread, 0.3, r, leaves);
                int strands = (int) (spread * 5.0);
                for (int i = 0; i < strands; i++) {
                    double a = r.range(0.0, Mth.TWO_PI);
                    double d = spread * r.range(0.6, 1.0);
                    double length = r.range(2.0, Math.max(3.0, height * 0.7));
                    v.limb(x + Math.cos(a) * d, y, z + Math.sin(a) * d, x + Math.cos(a) * d, y - length, z + Math.sin(a) * d, 0.5, 0.5, leaves);
                }
            }
            case CAP -> {
                double deep = spread * r.range(0.45, 0.9);
                for (int dy = 0; dy <= deep; dy++) {
                    double radius = spread * 1.15 * Math.sqrt(1.0 - Mth.square(dy / (deep + 0.6)));
                    double inner = dy + 1 > deep ? -1.0 : spread * 1.15 * Math.sqrt(1.0 - Mth.square((dy + 1.0) / (deep + 0.6))) - 1.0;
                    int cy = Mth.floor(y) - 1 + dy;
                    for (int bx = Mth.floor(x - radius); bx <= x + radius; bx++) {
                        for (int bz = Mth.floor(z - radius); bz <= z + radius; bz++) {
                            double d = Math.sqrt(Mth.square(bx - x) + Mth.square(bz - z));
                            if (d <= radius && d > inner) v.set(bx, cy, bz, r.chance(0.07) ? s.fruit : leaves);
                        }
                    }
                }
            }
            case FRONDS -> {
                int fronds = r.range(5, 8);
                for (int i = 0; i < fronds; i++) {
                    double a = Mth.TWO_PI * i / fronds + r.range(-0.2, 0.2);
                    double reach = spread * r.range(1.0, 1.35);
                    double mx = x + Math.cos(a) * reach * 0.55;
                    double mz = z + Math.sin(a) * reach * 0.55;
                    v.limb(x, y, z, mx, y + 1.6, mz, 0.5, 0.5, leaves);
                    v.limb(mx, y + 1.6, mz, x + Math.cos(a) * reach, y - 1.2, z + Math.sin(a) * reach, 0.5, 0.5, leaves);
                }
            }
            case TUFTS -> {
                int tufts = r.range(4, 8);
                for (int i = 0; i < tufts; i++) {
                    double a = r.range(0.0, Mth.TWO_PI);
                    double at = y - r.range(0.0, height * 0.6);
                    double reach = spread * r.range(0.5, 1.1);
                    double tx = x + Math.cos(a) * reach;
                    double tz = z + Math.sin(a) * reach;
                    v.limb(x, at - 1.0, z, tx, at + 1.0, tz, 0.5, 0.5, s.wood);
                    v.ellipsoid(tx, at + 1.5, tz, 1.9, 1.3, 1.9, 0.3, r, leaves);
                }
            }
            case BARE -> {
                for (int i = 0, n = r.range(3, 7); i < n; i++) {
                    double a = r.range(0.0, Mth.TWO_PI);
                    double at = y - r.range(0.0, height * 0.5);
                    double reach = spread * r.range(0.5, 1.1);
                    v.limb(x, at, z, x + Math.cos(a) * reach, at + reach * r.range(0.3, 1.0), z + Math.sin(a) * reach, 0.5, 0.5, s.wood);
                }
            }
            case SPONGE -> {
                for (int i = 0, n = r.range(5, 9); i < n; i++) {
                    v.ellipsoid(x + r.gaussian() * spread * 0.45, y + r.gaussian() * spread * 0.4, z + r.gaussian() * spread * 0.45,
                            spread * r.range(0.25, 0.5), spread * r.range(0.25, 0.5), spread * r.range(0.25, 0.5), 0.0, r, leaves);
                }
            }
        }
        if (s.fruitChance > 0.0) {
            for (int i = 0, n = (int) (spread * spread * spread * s.fruitChance) + 1; i < n; i++) {
                double a = r.range(0.0, Mth.TWO_PI);
                double d = spread * r.range(0.3, 0.9);
                v.set(Mth.floor(x + Math.cos(a) * d), Mth.floor(y - r.range(0.0, spread * 0.8)), Mth.floor(z + Math.sin(a) * d), s.fruit);
            }
        }
    }

    static boolean isGround(BlockState state) {
        Block block = state.getBlock();
        return !state.isAir() && state.getFluidState().isEmpty() && state.blocksMotion() && block != Blocks.BEDROCK
                && !state.is(net.minecraft.tags.BlockTags.LEAVES) && !state.is(net.minecraft.tags.BlockTags.LOGS);
    }
}

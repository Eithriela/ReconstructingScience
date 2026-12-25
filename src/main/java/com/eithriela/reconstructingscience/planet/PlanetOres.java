package com.eithriela.reconstructingscience.planet;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which ores a planet has, and how much of each. Every planet lacks some, and one to three are its specialty: common
 * there even if they are rare elsewhere. How far it is from its star matters too: metals gather close to a star,
 * diamond and lapis far from it.
 */
public final class PlanetOres {
    /**
     * An ore as it is on this planet.
     *
     * @param richness compared to an average planet (1)
     */
    public record Deposit(PlanetBlocks.Ore ore, double veins, int size, int low, int high, double richness,
                          boolean specialty) {
    }

    private final List<Deposit> deposits;
    private final List<String> missing;
    private final Set<BlockState> hosts = new HashSet<>();
    private final PlanetPalette palette;

    PlanetOres(PlanetClimate climate, PlanetBlocks blocks, PlanetPalette palette, PlanetRandom random) {
        this.palette = palette;
        boolean life = climate.type().habitable();
        List<PlanetBlocks.Ore> possible = blocks.ores().stream()
                .filter(ore -> !(ore.habitableOnly() && !life) && !(ore.barrenOnly() && life)).toList();
        int specialties = random.weighted(List.of(1, 2, 3), n -> 4.0 - n);
        List<PlanetBlocks.Ore> special = random.sample(possible, specialties,
                ore -> (ore.precious() ? 1.6 : 1.0) * Math.exp(ore.heat() * Math.log(Math.max(climate.starlight(), 0.02)) * 0.5));
        List<Deposit> present = new ArrayList<>();
        List<String> absent = new ArrayList<>();
        // Lifeless planets have less variety but more of it, which makes them worth the trip.
        double wealth = (life ? 1.0 : 1.35) * Math.exp(random.gaussian() * 0.25);
        for (PlanetBlocks.Ore ore : possible) {
            boolean specialty = special.contains(ore);
            double sun = Math.exp(ore.heat() * Mth.clamp(Math.log(Math.max(climate.starlight(), 0.02)), -2.5, 2.5));
            double richness = wealth * sun * Math.exp(random.gaussian() * 0.75);
            boolean none = !specialty && random.chance(ore.precious() ? 0.45 : ore.name().equals("iron") ? 0.06 : 0.24);
            if (specialty) richness = Math.max(richness, 1.0) * random.range(ore.precious() ? 5.0 : 3.0, ore.precious() ? 14.0 : 6.0);
            if (none || richness < 0.08) {
                absent.add(ore.name());
                continue;
            }
            richness = Math.min(richness, ore.precious() ? 18.0 : 7.0);
            // A richer deposit has both more and larger veins.
            double sizeFactor = Math.pow(richness, 0.35) * random.range(0.8, 1.25);
            int size = Mth.clamp((int) Math.round(ore.size() * sizeFactor), 2, 40);
            double veins = Math.min(ore.veins() * richness / Math.max(0.5, sizeFactor), 46.0);
            int shift = (int) Math.round(random.gaussian() * 22.0);
            int spread = specialty ? 30 : 0;
            present.add(new Deposit(ore, veins, size, Math.max(PlanetTerrain.MIN_Y + 2, ore.low() + shift - spread),
                    Math.min(250, ore.high() + shift + spread), richness, specialty));
        }
        this.deposits = List.copyOf(present);
        this.missing = List.copyOf(absent);
        hosts.add(palette.rock());
        hosts.add(palette.deepRock());
        hosts.addAll(palette.strata());
    }

    public List<Deposit> deposits() {
        return deposits;
    }

    /** Ores this planet could have had but does not. */
    public List<String> missing() {
        return missing;
    }

    /** Puts the ores into one chunk. */
    void generate(WorldGenLevel level, ChunkAccess chunk, PlanetRandom random) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX();
        int z0 = chunk.getPos().getMinBlockZ();
        for (Deposit deposit : deposits) {
            int count = (int) deposit.veins + (random.chance(deposit.veins - Math.floor(deposit.veins)) ? 1 : 0);
            for (int i = 0; i < count; i++) {
                // Most common in the middle of its range.
                double t = (random.next() + random.next()) * 0.5;
                int y = (int) Mth.lerp(t, deposit.low, deposit.high);
                vein(chunk, pos, x0 + random.nextInt(16), y, z0 + random.nextInt(16), deposit, random);
            }
        }
    }

    /** A lump of ore, stretched in a random direction, that stays inside the chunk. */
    private void vein(ChunkAccess chunk, BlockPos.MutableBlockPos pos, int x, int y, int z, Deposit deposit,
                      PlanetRandom random) {
        double radius = Math.cbrt(deposit.size * 0.35);
        double stretch = random.range(1.0, 2.2);
        double angle = random.range(0.0, Math.PI);
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        int reach = (int) Math.ceil(radius * stretch);
        int placed = 0;
        for (int dy = -(int) Math.ceil(radius); dy <= radius && placed < deposit.size; dy++) {
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    double along = (dx * cos + dz * sin) / stretch;
                    double across = dz * cos - dx * sin;
                    double d = (along * along + across * across + dy * dy) / (radius * radius);
                    if (d > 1.0 || random.next() < d * 0.6) continue;
                    if ((x + dx) >> 4 != chunk.getPos().x || (z + dz) >> 4 != chunk.getPos().z) continue;
                    pos.set(x + dx, y + dy, z + dz);
                    if (chunk.isOutsideBuildHeight(pos)) continue;
                    BlockState state = chunk.getBlockState(pos);
                    boolean deep = deposit.ore.deepslate() != null
                            && (state == palette.deepRock() || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES));
                    if (!deep && !hosts.contains(state) && !state.is(BlockTags.STONE_ORE_REPLACEABLES)) continue;
                    chunk.setBlockState(pos, deep ? deposit.ore.deepslate() : deposit.ore.stone(), false);
                    if (++placed >= deposit.size) return;
                }
            }
        }
    }
}

package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.space.CelestialBody;
import com.eithriela.reconstructingscience.space.ModSpace;
import com.eithriela.reconstructingscience.planet.site.Sites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;

import java.util.List;

/**
 * Everything the generator decided about one planet. Made from the planet's celestial body (its {@code worldgen} seed,
 * texture, temperature and atmosphere) and the world's seed, always with the same result, so nothing about a planet
 * needs to be saved. Creating one takes some tens of milliseconds and is safe on any thread.
 */
public final class PlanetProfile {
    public static final ResourceKey<DimensionType> PLANET = type("planet");
    public static final ResourceKey<DimensionType> PLANET_HOT = type("planet_hot");
    public static final ResourceKey<DimensionType> PLANET_BARREN = type("planet_barren");
    public static final ResourceKey<DimensionType> PLANET_HOT_BARREN = type("planet_hot_barren");

    private final ResourceKey<CelestialBody> body;
    private final ResourceKey<Level> dimension;
    private final PlanetClimate climate;
    private final long levelSeed;
    private final PlanetTerrain terrain;
    private final PlanetPalette palette;
    private final PlanetBiomes biomes;
    private final PlanetOres ores;
    private final PlanetFlora flora;
    private final PlanetFormations formations;
    private final Sites sites;
    private final PlanetChunkGenerator generator;
    private final BlockPos landingSite;

    private PlanetProfile(RegistryAccess registries, PlanetBlocks blocks, long worldSeed, ResourceKey<CelestialBody> key) {
        Registry<CelestialBody> bodies = registries.registryOrThrow(ModSpace.CELESTIAL_BODY);
        this.body = key;
        this.dimension = bodies.getOrThrow(key).surface().orElseThrow().dimension();
        this.climate = PlanetClimate.of(bodies, key);
        PlanetRandom character = new PlanetRandom(climate.seed());
        this.levelSeed = PlanetRandom.mix(PlanetRandom.mix(climate.seed()) ^ worldSeed);
        PlanetRandom position = new PlanetRandom(levelSeed);

        this.terrain = new PlanetTerrain(climate, character.fork("terrain"), position.fork("terrain"));
        this.palette = new PlanetPalette(climate, blocks, character.fork("palette"));
        this.biomes = new PlanetBiomes(climate, terrain, registries.lookupOrThrow(Registries.BIOME),
                character.fork("biomes"), position.fork("biomes"));
        this.ores = new PlanetOres(climate, blocks, palette, character.fork("ores"));
        SurfacePainter painter = new SurfacePainter(climate, terrain, palette, biomes, character.fork("surface"),
                position.fork("surface"));
        this.flora = new PlanetFlora(climate, biomes, blocks, character.fork("flora"));
        this.formations = new PlanetFormations(climate, palette, biomes, blocks, character.fork("formations"));
        this.sites = new Sites(climate, terrain, flora, palette, blocks, character.fork("sites"), position.fork("sites").seed());
        terrain.setShaper(sites);
        PlanetDecorator decorator = new PlanetDecorator(this);
        this.generator = PlanetChunkGenerator.create(this, registries, painter, decorator);
        this.landingSite = findLandingSite(position.fork("landing"));
    }

    public static PlanetProfile create(RegistryAccess registries, PlanetBlocks blocks, long worldSeed,
                                       ResourceKey<CelestialBody> body) {
        long start = System.nanoTime();
        PlanetProfile profile = new PlanetProfile(registries, blocks, worldSeed, body);
        ReconstructingScience.LOGGER.debug("Worked out planet {} in {} ms", body.location(),
                (System.nanoTime() - start) / 1_000_000);
        return profile;
    }

    private static ResourceKey<DimensionType> type(String name) {
        return ResourceKey.create(Registries.DIMENSION_TYPE, ReconstructingScience.id(name));
    }

    /** Solid, fairly level, dry ground: often within sight of a site, otherwise near the middle of the map. */
    private BlockPos findLandingSite(PlanetRandom random) {
        BlockPos centre = BlockPos.ZERO;
        List<Sites.Plan> nearby = sites.nearest(BlockPos.ZERO, 2);
        if (!nearby.isEmpty() && random.chance(0.65)) {
            Sites.Plan plan = nearby.getFirst();
            double angle = random.range(0.0, Math.PI * 2.0);
            double distance = plan.radius() * 1.5 + 60.0;
            centre = new BlockPos((int) (plan.x() + Math.cos(angle) * distance), 0, (int) (plan.z() + Math.sin(angle) * distance));
        }
        BlockPos best = centre;
        double bestScore = Double.MAX_VALUE;
        for (int radius = 0; radius <= 2400; radius += 160) {
            int steps = Math.max(1, radius / 40);
            for (int i = 0; i < steps; i++) {
                double angle = Math.PI * 2.0 * i / steps;
                int x = centre.getX() + (int) (Math.cos(angle) * radius);
                int z = centre.getZ() + (int) (Math.sin(angle) * radius);
                PlanetTerrain.Column column = terrain.column(x, z);
                double height = column.height;
                double rough = 0.0;
                for (int[] offset : new int[][]{{24, 0}, {-24, 0}, {0, 24}, {0, -24}}) {
                    rough = Math.max(rough, Math.abs(terrain.column(x + offset[0], z + offset[1]).height - height));
                }
                double score = rough + column.warp + radius * 0.012 + (column.volcano > 0.0 ? 40.0 : 0.0)
                        + column.site * 60.0;
                if (terrain.sea() != PlanetTerrain.Sea.NONE && height < PlanetTerrain.SEA_LEVEL + 1) score += 200.0;
                if (score < bestScore) {
                    bestScore = score;
                    best = new BlockPos(x, (int) height, z);
                }
            }
            if (bestScore < 6.0) break;
        }
        return best;
    }

    public ResourceKey<CelestialBody> body() {
        return body;
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    public ResourceKey<DimensionType> dimensionType() {
        if (climate.type() == PlanetType.VOLCANIC || climate.type() == PlanetType.TOXIC || climate.temperature() > 375.0) {
            return climate.airless() ? PLANET_HOT_BARREN : PLANET_HOT;
        }
        return climate.airless() ? PLANET_BARREN : PLANET;
    }

    public PlanetClimate climate() {
        return climate;
    }

    /** The seed of the planet's dimension: different for every planet and every world. */
    public long levelSeed() {
        return levelSeed;
    }

    public PlanetTerrain terrain() {
        return terrain;
    }

    public PlanetPalette palette() {
        return palette;
    }

    public PlanetBiomes biomes() {
        return biomes;
    }

    public PlanetOres ores() {
        return ores;
    }

    public PlanetFlora flora() {
        return flora;
    }

    public PlanetFormations formations() {
        return formations;
    }

    public Sites sites() {
        return sites;
    }

    public PlanetChunkGenerator generator() {
        return generator;
    }

    /** Where ships come down that have not been to this planet before. */
    public BlockPos landingSite() {
        return landingSite;
    }
}

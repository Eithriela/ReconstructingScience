package com.eithriela.reconstructingscience.planet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns the plain rock of a planet's terrain into its ground: the surface of each biome from the planet's palette,
 * layers and patches of other rocks below, lava lakes in volcanoes, frozen seas and the bedrock floor. Columns of
 * vanilla's and other mods' overworld biomes already have their surface from the overworld's surface rules by then;
 * there this only changes the rock underneath.
 */
final class SurfacePainter {
    private static final int MIN_Y = PlanetTerrain.MIN_Y;

    private final PlanetTerrain terrain;
    private final PlanetPalette palette;
    private final PlanetType type;
    private final Map<Holder<Biome>, PlanetPalette.Ground> grounds = new HashMap<>();
    private final BlockState rock;
    private final BlockState deepRock;
    private final Fbm patches;
    private final Fbm speckle;
    private final Fbm seams;
    private final double patchThreshold;
    private final double seamThreshold;
    private final double bandWarp;
    private final int deepLevel;
    private final int cliff;
    private final long bandSeed;
    private final long seed;
    private final boolean freezes;
    private final int iceThickness;

    SurfacePainter(PlanetClimate climate, PlanetTerrain terrain, PlanetPalette palette, PlanetBiomes biomes,
                   PlanetRandom random, PlanetRandom position) {
        this.terrain = terrain;
        this.palette = palette;
        this.type = climate.type();
        this.rock = palette.rock();
        this.deepRock = palette.deepRock();
        for (PlanetBiomes.Slot slot : biomes.land()) {
            if (slot.ground() >= 0) grounds.put(slot.biome(), groundOf(slot));
        }
        this.patches = new Fbm(position.fork("patches"), random.range(26.0, 80.0), 3, 0.55);
        this.speckle = new Fbm(position.fork("speckle"), random.range(9.0, 22.0), 2, 0.6);
        this.seams = new Fbm(position.fork("seams"), random.range(28.0, 60.0), 1, 0.5);
        this.patchThreshold = random.range(0.15, 0.6);
        this.seamThreshold = random.range(0.35, 0.8);
        this.bandWarp = random.range(2.0, 16.0);
        this.deepLevel = random.range(-20, 24);
        this.cliff = random.range(3, 5);
        this.bandSeed = random.fork("bands").seed();
        this.seed = position.seed();
        this.freezes = type == PlanetType.ICY;
        this.iceThickness = random.range(2, 9);
    }

    /** The palette's ground for a biome; the Nether's biomes keep the blocks their plants need. */
    private PlanetPalette.Ground groundOf(PlanetBiomes.Slot slot) {
        PlanetPalette.Ground ground = palette.ground(slot.ground());
        String path = slot.biome().unwrapKey().map(key -> key.location().getPath()).orElse("");
        return switch (path) {
            case "crimson_forest" -> new PlanetPalette.Ground(Blocks.CRIMSON_NYLIUM.defaultBlockState(),
                    Blocks.NETHERRACK.defaultBlockState(), 5, Blocks.NETHER_WART_BLOCK.defaultBlockState());
            case "warped_forest" -> new PlanetPalette.Ground(Blocks.WARPED_NYLIUM.defaultBlockState(),
                    Blocks.NETHERRACK.defaultBlockState(), 5, Blocks.WARPED_WART_BLOCK.defaultBlockState());
            case "basalt_deltas" -> new PlanetPalette.Ground(Blocks.BLACKSTONE.defaultBlockState(),
                    Blocks.BASALT.defaultBlockState(), 5, Blocks.BASALT.defaultBlockState());
            case "soul_sand_valley" -> new PlanetPalette.Ground(Blocks.SOUL_SAND.defaultBlockState(),
                    Blocks.SOUL_SOIL.defaultBlockState(), 4, Blocks.SOUL_SOIL.defaultBlockState());
            default -> ground;
        };
    }

    /** Whether any biome in the chunk needs the overworld's surface rules. */
    boolean needsRules(ChunkAccess chunk) {
        boolean[] found = {false};
        for (LevelChunkSection section : chunk.getSections()) {
            section.getBiomes().getAll(biome -> found[0] |= !grounds.containsKey(biome));
            if (found[0]) return true;
        }
        return false;
    }

    void paint(WorldGenRegion region, ChunkAccess chunk) {
        BiomeManager biomes = region.getBiomeManager();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX();
        int z0 = chunk.getPos().getMinBlockZ();
        int[] heights = new int[256];
        for (int i = 0; i < 256; i++) heights[i] = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, i & 15, i >> 4);
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int x = x0 + dx;
                int z = z0 + dz;
                PlanetTerrain.Column column = terrain.column(x & ~3, z & ~3);
                int height = heights[dz << 4 | dx];
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, dx, dz);
                PlanetPalette.Ground ground = grounds.get(biomes.getBiome(pos.set(x, Math.max(height, PlanetTerrain.SEA_LEVEL), z)));
                paintColumn(chunk, pos, x, z, top, steepness(heights, dx, dz), ground, column);
                if (!Double.isNaN(column.pool)) fillPool(chunk, pos, x, z, height, (int) column.pool);
                if (freezes && terrain.sea() == PlanetTerrain.Sea.WATER) freeze(chunk, pos, x, z, height);
            }
        }
    }

    private void paintColumn(ChunkAccess chunk, BlockPos.MutableBlockPos pos, int x, int z, int top, int steepness,
                             @Nullable PlanetPalette.Ground ground, PlanetTerrain.Column column) {
        double patch = patches.at(x, z);
        double fine = speckle.at(x, z);
        double seam = seams.at(x, z);
        boolean bare = steepness >= cliff;
        // The upper slopes of volcanoes are burnt black, with glowing cracks near the rim.
        boolean burnt = column.volcano + fine * 0.12 > 0.5;
        int warp = palette.banded() ? (int) Math.round(seam * bandWarp) : 0;
        int deep = deepLevel + (int) (patch * 7.0 + fine * 3.0);
        int depth = 0;
        boolean open = true;
        boolean wet = false;
        int bedrock = MIN_Y + 1 + (int) (PlanetRandom.hash(seed, x, z) & 3);
        LevelChunkSection section = null;
        int sectionY = Integer.MIN_VALUE;
        for (int y = top; y >= MIN_Y; y--) {
            if (y >> 4 != sectionY) {
                sectionY = y >> 4;
                section = chunk.getSection(chunk.getSectionIndex(y));
                if (section.hasOnlyAir()) {
                    y = sectionY << 4;
                    depth = 0;
                    open = true;
                    wet = false;
                    continue;
                }
            }
            BlockState old = section.getBlockState(x & 15, y & 15, z & 15);
            if (y < bedrock) {
                section.setBlockState(x & 15, y & 15, z & 15, Blocks.BEDROCK.defaultBlockState(), false);
                continue;
            }
            if (old.isAir()) {
                depth = 0;
                open = true;
                wet = false;
                continue;
            }
            if (!old.getFluidState().isEmpty()) {
                depth = 0;
                open = true;
                wet = true;
                continue;
            }
            BlockState now = null;
            if (ground != null) {
                // Only the outside gets the biome's ground; caves are bare rock.
                boolean outside = y > column.height - column.warp - 14.0 || column.islandThickness > 0.0 && y > column.islandY - 30.0;
                if (open && outside) now = surface(ground, y, depth, patch, fine, bare, burnt, wet);
                if (now == null) now = rock(x, y, z, deep, warp, seam);
            } else if (old == rock || old.is(Blocks.DEEPSLATE)) {
                now = burnt && depth < 3 ? burnt(fine) : rock(x, y, z, deep, warp, seam);
            }
            if (now != null && now != old) section.setBlockState(x & 15, y & 15, z & 15, now, false);
            if (++depth > 12) open = false;
        }
    }

    @Nullable
    private BlockState surface(PlanetPalette.Ground ground, int y, int depth, double patch, double fine, boolean bare,
                               boolean burnt, boolean wet) {
        if (burnt) return depth < 4 ? burnt(fine) : null;
        if (terrain.sea() == PlanetTerrain.Sea.LAVA && y <= PlanetTerrain.SEA_LEVEL + 1 + fine * 2.0) {
            return depth < 3 ? (fine > 0.3 ? Blocks.MAGMA_BLOCK.defaultBlockState() : deepRock) : null;
        }
        if (bare) return null;
        if (patch + fine * 0.25 > patchThreshold) {
            if (ground.patch().is(Blocks.MAGMA_BLOCK) && fine < 0.35) return depth < ground.depth() ? ground.under() : null;
            return depth < Math.min(2, ground.depth()) ? ground.patch() : null;
        }
        if (depth == 0) return wet ? ground.under() : ground.top();
        return depth < ground.depth() + (int) (fine * 2.0) ? ground.under() : null;
    }

    private BlockState burnt(double fine) {
        if (fine > 0.62) return Blocks.MAGMA_BLOCK.defaultBlockState();
        return fine > 0.1 ? Blocks.BLACKSTONE.defaultBlockState() : fine > -0.4 ? Blocks.BASALT.defaultBlockState() : deepRock;
    }

    /** The rock inside the planet. */
    private BlockState rock(int x, int y, int z, int deep, int warp, double seam) {
        if (y < deep) return deepRock;
        List<BlockState> strata = palette.strata();
        if (palette.banded()) {
            int band = Math.floorDiv(y + warp, (int) palette.bandHeight());
            long hash = PlanetRandom.hash(bandSeed, band, 0);
            int pick = (int) Long.remainderUnsigned(hash, strata.size() + 1L);
            return pick == strata.size() ? rock : strata.get(pick);
        }
        double noise = seams.at(x, y * 1.6, z);
        if (Math.abs(noise) < seamThreshold) return rock;
        int pick = noise > 0.0 ? 0 : 1;
        return strata.get(Math.min(pick + (seam > 0.5 && strata.size() > 2 ? 2 : 0), strata.size() - 1));
    }

    /** Height difference to the lowest neighbour in the chunk, over two blocks. */
    private static int steepness(int[] heights, int dx, int dz) {
        int own = heights[dz << 4 | dx];
        int lowest = own;
        if (dx > 1) lowest = Math.min(lowest, heights[dz << 4 | dx - 2]);
        if (dx < 14) lowest = Math.min(lowest, heights[dz << 4 | dx + 2]);
        if (dz > 1) lowest = Math.min(lowest, heights[(dz - 2) << 4 | dx]);
        if (dz < 14) lowest = Math.min(lowest, heights[(dz + 2) << 4 | dx]);
        return own - lowest;
    }

    private static void fillPool(ChunkAccess chunk, BlockPos.MutableBlockPos pos, int x, int z, int floor, int level) {
        for (int y = floor; y <= level; y++) {
            pos.set(x, y, z);
            if (chunk.getBlockState(pos).isAir()) chunk.setBlockState(pos, Blocks.LAVA.defaultBlockState(), false);
        }
    }

    /** Covers the sea with ice, thinner in a few places. */
    private void freeze(ChunkAccess chunk, BlockPos.MutableBlockPos pos, int x, int z, int floor) {
        int surface = PlanetTerrain.SEA_LEVEL - 1;
        if (floor > surface || !chunk.getBlockState(pos.set(x, surface, z)).is(Blocks.WATER)) return;
        double noise = patches.at(x, z);
        double crack = Math.abs(speckle.at(x * 0.4, z * 0.4));
        int thickness = Math.max(1, (int) (iceThickness + noise * 3.0));
        for (int i = 0; i < thickness && surface - i >= floor; i++) {
            BlockState ice = crack < 0.035 ? Blocks.ICE.defaultBlockState()
                    : i == 0 && noise > 0.25 ? Blocks.SNOW_BLOCK.defaultBlockState()
                    : crack < 0.09 ? Blocks.BLUE_ICE.defaultBlockState() : palette.ice();
            chunk.setBlockState(pos.set(x, surface - i, z), ice, false);
        }
    }
}

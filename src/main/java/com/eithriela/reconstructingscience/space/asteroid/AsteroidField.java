package com.eithriela.reconstructingscience.space.asteroid;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.space.BodyAppearance;
import com.eithriela.reconstructingscience.space.CelestialBody;
import com.eithriela.reconstructingscience.space.GravityField;
import com.eithriela.reconstructingscience.space.SpaceChunkGenerator;
import com.eithriela.reconstructingscience.space.WarpDrive;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the asteroids of one star system are. They are ordinary blocks, placed by {@link SpaceChunkGenerator}: they
 * never move, and they have no gravity.
 *
 * <p>The parent star is the system's most massive one ({@link GravityField#mainStar}); a system without a star has no
 * asteroids. One or two belts surround it, flat and level with it. Distances are written for a G-type star, the Sun,
 * and multiplied by the square root of the star's luminosity for any other. That keeps the starlight, and so the
 * temperature, the same at the scaled distance, which is what decides where rock and ice are found.
 *
 * <p>The dimension is divided into square cells of {@link #CELL_CHUNKS} chunks. An asteroid is entirely inside its cell,
 * so a chunk only has to look at its own cell. In a belt, a cell has {@link #BELT_LAYERS} layers, and most layers have
 * one asteroid each, entirely inside the layer, so asteroids never overlap. Everywhere else, one cell out of every
 * {@link #SCATTER_CELLS} x {@link #SCATTER_CELLS} has a single asteroid.
 */
public final class AsteroidField {
    /** Cell size: in belts, about the distance between asteroids. 80 blocks. */
    private static final int CELL_CHUNKS = 5;
    private static final int CELL_SIZE = CELL_CHUNKS * 16;
    private static final double CELL_HALF_DIAGONAL = CELL_SIZE * Math.sqrt(0.5);
    /** Layers of a cell in a belt, one above the other. Each is as high as a cell is wide. */
    private static final int BELT_LAYERS = 4;
    /** Outside belts, one cell in a square this many cells wide has an asteroid: one every 10,000 blocks. */
    private static final int SCATTER_CELLS = 125;
    /** Room between an asteroid and the edge of its cell or layer, in blocks. */
    private static final double CELL_MARGIN = 4.0;

    /** Smallest width of an asteroid, in blocks: 10, plus a little for rounding to whole blocks. */
    private static final double MIN_WIDTH = 11.0;

    /** Belts lie between these distances from a G-type star. */
    private static final double BELT_MIN_DISTANCE = 5_000.0;
    private static final double BELT_MAX_DISTANCE = 100_000.0;
    /** Narrowest belt, in blocks. Only matters for stars much dimmer than the Sun. */
    private static final double BELT_MIN_WIDTH = 1_200.0;
    private static final double SECOND_BELT_CHANCE = 0.6;
    /** Share of layers with an asteroid in the middle of a belt. It drops toward the edges. */
    private static final double BELT_DENSITY = 0.9;
    /** How much of that density is left at the very edge. With less, some asteroids there have no other within 100 blocks. */
    private static final double BELT_EDGE_THINNING = 0.65;

    /** How far above or below the star an asteroid may reach, in blocks. */
    private static final double BELT_HALF_HEIGHT = BELT_LAYERS * CELL_SIZE / 2.0;
    private static final double SCATTER_HALF_HEIGHT = 240.0;
    /** Kept free between an asteroid and the top and bottom of the dimension, in blocks. */
    private static final double HEIGHT_MARGIN = 16.0;

    /**
     * Kept free of asteroids around every body, in blocks: outside a planet's atmosphere and the point where ships
     * arrive from its surface, and outside the point where warping ships arrive at a star.
     */
    private static final double BODY_CLEARANCE = 500.0;

    /** Cells whose asteroids are kept in memory. Each is needed by all the chunks of the cell. */
    private static final int CACHE_SIZE = 1024;

    private static final long CELL_SALT = 0x5A3C_91E7_0D42_B86FL;
    private static final long SCATTER_SALT = 0x1F86_D24B_73A9_5CE0L;

    private final long seed;
    private final List<CelestialBody> bodies;
    private final CelestialBody star;
    /** Real distance per G-type distance: the square root of the star's luminosity. */
    private final double scale;
    private final double minY;
    private final double maxY;
    private final List<Belt> belts;
    private final Asteroid.Noises noises;
    /** By cell, packed like a chunk position. Without the asteroids that would be too close to a body. */
    private final LoadingCache<Long, List<Asteroid>> asteroids =
            CacheBuilder.newBuilder().maximumSize(CACHE_SIZE).build(CacheLoader.from(this::generate));

    /** A belt, from {@code inner} to {@code outer} blocks from the star. */
    private record Belt(double inner, double outer) {
        /** Share of layers with an asteroid at this distance from the star. */
        private double densityAt(double distance) {
            double fromMiddle = Math.abs(distance - (inner + outer) / 2.0) / ((outer - inner) / 2.0);
            return BELT_DENSITY * Mth.clampedMap(fromMiddle, 0.6, 1.0, 1.0, BELT_EDGE_THINNING);
        }

        private boolean containsCell(double distance) {
            return distance - CELL_HALF_DIAGONAL >= inner && distance + CELL_HALF_DIAGONAL <= outer;
        }

        /** Whether any part of the cell is in the belt. */
        private boolean touchesCell(double distance) {
            return distance + CELL_HALF_DIAGONAL >= inner && distance - CELL_HALF_DIAGONAL <= outer;
        }
    }

    /** Room for one asteroid, somewhere between two heights, and the random numbers to make it with. */
    private record Slot(RandomSource random, double bottom, double top) {
    }

    AsteroidField(long seed, List<CelestialBody> bodies, CelestialBody star, LevelHeightAccessor height) {
        this.seed = seed;
        this.bodies = bodies;
        this.star = star;
        this.scale = Math.sqrt(star.luminosity());
        this.minY = height.getMinBuildHeight() + HEIGHT_MARGIN;
        this.maxY = height.getMaxBuildHeight() - HEIGHT_MARGIN;
        RandomSource random = new XoroshiroRandomSource(RandomSupport.mixStafford13(seed));
        this.noises = Asteroid.Noises.create(random.nextLong(), random);
        this.belts = placeBelts(random);
    }

    /** Gives every space dimension's generator its asteroids, before it generates any chunk. */
    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(level.getChunkSource().getGenerator() instanceof SpaceChunkGenerator generator)) {
            return;
        }
        List<CelestialBody> bodies = GravityField.bodiesIn(level);
        AsteroidField field = GravityField.mainStar(bodies)
                .map(star -> new AsteroidField(seedFor(level), bodies, star, level))
                .orElse(null);
        generator.setAsteroids(field);
        if (field != null) {
            for (Belt belt : field.belts) {
                ReconstructingScience.LOGGER.info("Asteroid belt in {}: {} to {} blocks from the star at {}",
                        level.dimension().location(), Math.round(belt.inner), Math.round(belt.outer), field.star.position());
            }
        }
    }

    /** The world seed, made different for each dimension. */
    private static long seedFor(ServerLevel level) {
        return RandomSupport.mixStafford13(level.getSeed() ^ level.dimension().location().toString().hashCode() * 0x9E37_79B9_7F4A_7C15L);
    }

    /** The asteroids of {@code level}, or {@code null} if it has none. */
    @Nullable
    public static AsteroidField of(ServerLevel level) {
        return level.getChunkSource().getGenerator() instanceof SpaceChunkGenerator generator ? generator.asteroids() : null;
    }

    /** One or two belts that do not touch each other, or none if there is no room between the star and the outer limit. */
    private List<Belt> placeBelts(RandomSource random) {
        double min = Math.max(BELT_MIN_DISTANCE * scale, clearRadius(star));
        double max = BELT_MAX_DISTANCE * scale;
        List<Belt> placed = new ArrayList<>();
        if (max - min < BELT_MIN_WIDTH) {
            return placed;
        }
        int count = random.nextDouble() < SECOND_BELT_CHANCE ? 2 : 1;
        // A second belt that does not fit next to the first after this many tries is left out.
        for (int attempt = 0; attempt < 32 && placed.size() < count; attempt++) {
            // Evenly spread over the logarithm of the distance, so near and far belts are equally common.
            double middle = min * Math.pow(max / min, random.nextDouble());
            double width = Math.max(middle * Mth.lerp(random.nextDouble(), 0.12, 0.25), BELT_MIN_WIDTH);
            double inner = Mth.clamp(middle - width / 2.0, min, max - width);
            Belt belt = new Belt(inner, inner + width);
            if (placed.stream().allMatch(other -> belt.inner > other.outer + width || belt.outer < other.inner - width)) {
                placed.add(belt);
            }
        }
        return List.copyOf(placed);
    }

    /** Distance from a body's centre within which no asteroid may reach. */
    private static double clearRadius(CelestialBody body) {
        double top = body.kind() == CelestialBody.Kind.STAR ? WarpDrive.ARRIVAL_DISTANCE : 0.0;
        top = Math.max(top, body.surface().map(CelestialBody.Surface::spaceMargin).orElse(0.0));
        top = Math.max(top, body.appearance().flatMap(BodyAppearance::atmosphere)
                .map(BodyAppearance.Atmosphere::height).orElse(0.0));
        return body.radius() + top + BODY_CLEARANCE;
    }

    /** The asteroids a cell gets, before those too close to a body are left out. Quick, unlike {@link #generate}. */
    private List<Slot> slots(int cellX, int cellZ) {
        RandomSource random = randomAt(cellX, cellZ, CELL_SALT);
        double distance = Math.hypot((cellX + 0.5) * CELL_SIZE - star.position().x, (cellZ + 0.5) * CELL_SIZE - star.position().z);
        for (Belt belt : belts) {
            if (belt.touchesCell(distance)) {
                return belt.containsCell(distance) ? beltSlots(random, belt.densityAt(distance)) : List.of();
            }
        }
        RandomSource scatter = randomAt(Math.floorDiv(cellX, SCATTER_CELLS), Math.floorDiv(cellZ, SCATTER_CELLS), SCATTER_SALT);
        boolean chosen = scatter.nextInt(SCATTER_CELLS) == Math.floorMod(cellX, SCATTER_CELLS)
                & scatter.nextInt(SCATTER_CELLS) == Math.floorMod(cellZ, SCATTER_CELLS);
        if (!chosen) {
            return List.of();
        }
        double bottom = bottomOf(SCATTER_HALF_HEIGHT);
        return List.of(new Slot(random, bottom, bottom + 2.0 * SCATTER_HALF_HEIGHT));
    }

    private List<Slot> beltSlots(RandomSource random, double density) {
        List<Slot> slots = new ArrayList<>(BELT_LAYERS);
        double bottom = bottomOf(BELT_HALF_HEIGHT);
        for (int layer = 0; layer < BELT_LAYERS; layer++) {
            RandomSource own = random.fork();
            if (own.nextDouble() < density) {
                slots.add(new Slot(own, bottom + layer * CELL_SIZE, bottom + (layer + 1) * CELL_SIZE));
            }
        }
        return slots;
    }

    /** Lowest height of a flat region around the star, moved up or down if it would reach out of the dimension. */
    private double bottomOf(double halfHeight) {
        return Mth.clamp(star.position().y - halfHeight, minY, maxY - 2.0 * halfHeight);
    }

    private RandomSource randomAt(int x, int z, long salt) {
        return new XoroshiroRandomSource(RandomSupport.mixStafford13(seed ^ salt ^ RandomSupport.mixStafford13(ChunkPos.asLong(x, z))));
    }

    private List<Asteroid> generate(long cell) {
        int cellX = ChunkPos.getX(cell);
        int cellZ = ChunkPos.getZ(cell);
        List<Asteroid> generated = new ArrayList<>();
        for (Slot slot : slots(cellX, cellZ)) {
            Asteroid asteroid = generate(cellX, cellZ, slot);
            if (asteroid != null) {
                generated.add(asteroid);
            }
        }
        return List.copyOf(generated);
    }

    /** Makes one asteroid, or returns {@code null} if it would be too close to a body. */
    @Nullable
    private Asteroid generate(int cellX, int cellZ, Slot slot) {
        RandomSource random = slot.random;
        // Small asteroids are more common than large ones.
        AsteroidShape shape = new AsteroidShape(random, Mth.lerp(Math.pow(random.nextDouble(), 1.5), MIN_WIDTH, AsteroidShape.MAX_SIZE));
        Vec3 centre = new Vec3(
                place(cellX * CELL_SIZE, (cellX + 1.0) * CELL_SIZE, shape.halfSize().x, random),
                place(slot.bottom, slot.top, shape.halfSize().y, random),
                place(cellZ * CELL_SIZE, (cellZ + 1.0) * CELL_SIZE, shape.halfSize().z, random));
        double reach = shape.halfSize().length();
        for (CelestialBody body : bodies) {
            if (body.position().distanceTo(centre) < clearRadius(body) + reach) {
                return null;
            }
        }
        double distance = Math.hypot(centre.x - star.position().x, centre.z - star.position().z);
        double scaledDistance = scale > 0.0 ? distance / scale : Double.MAX_VALUE;
        return new Asteroid(AsteroidType.pick(scaledDistance, random), shape, centre, noises, random);
    }

    /** A random coordinate for the centre of an asteroid along one axis, with all of it between two limits. */
    private static double place(double from, double to, double halfSize, RandomSource random) {
        double room = (to - from) / 2.0 - CELL_MARGIN - halfSize;
        return (from + to) / 2.0 + (random.nextDouble() * 2.0 - 1.0) * room;
    }

    /** Whether the cell of this chunk may have asteroids. Quick, for skipping the empty chunks, which are nearly all. */
    public boolean mayHaveAsteroid(ChunkPos chunk) {
        return !slots(Math.floorDiv(chunk.x, CELL_CHUNKS), Math.floorDiv(chunk.z, CELL_CHUNKS)).isEmpty();
    }

    /** The asteroids in the cell of this chunk. They need not touch the chunk. */
    private List<Asteroid> asteroidsNear(ChunkPos chunk) {
        long cell = ChunkPos.asLong(Math.floorDiv(chunk.x, CELL_CHUNKS), Math.floorDiv(chunk.z, CELL_CHUNKS));
        return mayHaveAsteroid(chunk) ? asteroids.getUnchecked(cell) : List.of();
    }

    private List<Asteroid> asteroidsNear(int x, int z) {
        return asteroidsNear(new ChunkPos(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z)));
    }

    /** Places the asteroid blocks in {@code chunk}, if there are any. */
    public void fill(ChunkAccess chunk) {
        for (Asteroid asteroid : asteroidsNear(chunk.getPos())) {
            asteroid.fill(chunk);
        }
    }

    /** Height of the topmost asteroid block in a column, plus one, or {@code fallback} if the column is empty. */
    public int topOfColumn(int x, int z, Heightmap.Types type, int fallback) {
        int top = fallback;
        for (Asteroid asteroid : asteroidsNear(x, z)) {
            top = Math.max(top, asteroid.topOfColumn(x, z, type, fallback));
        }
        return top;
    }

    /** Puts the asteroid blocks of one column into {@code column}, whose first entry is at height {@code bottom}. */
    public void fillColumn(int x, int z, int bottom, BlockState[] column) {
        for (Asteroid asteroid : asteroidsNear(x, z)) {
            for (int y = Math.max(asteroid.minY(), bottom); y <= Math.min(asteroid.maxY(), bottom + column.length - 1); y++) {
                BlockState state = asteroid.blockAt(x, y, z);
                if (state != null) {
                    column[y - bottom] = state;
                }
            }
        }
    }

    /** Whether {@code chunk} is the one chunk of an ice asteroid that has the metallic hydrogen vein. */
    public boolean hasHydrogenVein(ChunkPos chunk) {
        return asteroidsNear(chunk).stream().anyMatch(asteroid -> chunk.equals(asteroid.veinChunk()));
    }
}

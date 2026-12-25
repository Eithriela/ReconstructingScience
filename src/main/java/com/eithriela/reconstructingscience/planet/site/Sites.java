package com.eithriela.reconstructingscience.planet.site;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.planet.PlanetBlocks;
import com.eithriela.reconstructingscience.planet.PlanetClimate;
import com.eithriela.reconstructingscience.planet.PlanetFlora;
import com.eithriela.reconstructingscience.planet.PlanetPalette;
import com.eithriela.reconstructingscience.planet.PlanetRandom;
import com.eithriela.reconstructingscience.planet.PlanetTerrain;
import com.eithriela.reconstructingscience.planet.PlanetType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The places on one planet that someone built: which cultures there were, how they built, and where. The planet is
 * divided into square cells, each with at most one site, entirely inside its cell. The terrain asks here how the ground
 * is shaped at a site ({@link #shape}), so cities stand on level ground and wrecks lie at the end of their furrow.
 *
 * <p>These are not vanilla structures: those reach at most 8 chunks from where they start, and only bend the ground a
 * few blocks around them.
 */
public final class Sites implements PlanetTerrain.Shaper {
    /** People who built one kind of place on this planet. */
    public record Culture(SiteKind kind, Style style, double weight) {
        @Override
        public String toString() {
            return kind + " of " + style.main().name() + "+" + style.second().name() + " " + style.shape() + "/" + style.roofShape()
                    + (style.living() ? " living" : String.format(java.util.Locale.ROOT, " ruin %.2f", style.ruin()));
        }
    }

    /** One site. */
    public static final class Plan {
        private final Culture culture;
        private final int x;
        private final int z;
        private final double radius;
        private final int base;
        private final boolean marine;
        private final double angle;
        private final long seed;
        private SoftReference<Canvas> canvas = new SoftReference<>(null);

        private Plan(Culture culture, int x, int z, double radius, int base, boolean marine, double angle, long seed) {
            this.culture = culture;
            this.x = x;
            this.z = z;
            this.radius = radius;
            this.base = base;
            this.marine = marine;
            this.angle = angle;
            this.seed = seed;
        }

        public Culture culture() {
            return culture;
        }

        public int x() {
            return x;
        }

        public int z() {
            return z;
        }

        public double radius() {
            return radius;
        }

        /** The height of the ground, or of the platform at sea. */
        public int base() {
            return base;
        }

        /** Built on stilts in the sea. */
        boolean marine() {
            return marine;
        }

        double angle() {
            return angle;
        }

        long seed() {
            return seed;
        }
    }

    private final PlanetTerrain terrain;
    private final PlanetFlora flora;
    private final List<Culture> cultures = new ArrayList<>();
    private final int cell;
    private final double presence;
    private final long seed;
    private final double hill;
    private final ConcurrentHashMap<Long, Optional<Plan>> plans = new ConcurrentHashMap<>();

    public Sites(PlanetClimate climate, PlanetTerrain terrain, PlanetFlora flora, PlanetPalette palette, PlanetBlocks blocks,
                 PlanetRandom random, long positionSeed) {
        this.terrain = terrain;
        this.flora = flora;
        this.seed = PlanetRandom.mix(positionSeed ^ 0x517E5L);
        PlanetType type = climate.type();
        int count = type.habitable() ? random.weighted(List.of(0, 1, 2, 3), n -> new double[]{0.12, 0.4, 0.33, 0.15}[n])
                : random.weighted(List.of(0, 1, 2), n -> new double[]{0.5, 0.37, 0.13}[n]);
        for (SiteKind kind : random.sample(List.of(SiteKind.values()), count, kind -> kind.weight(type))) {
            PlanetRandom r = random.fork("culture/" + kind);
            // Big places are rarer than small ones.
            cultures.add(new Culture(kind, Style.create(kind, climate, blocks, palette, r), r.range(0.4, 1.6)));
        }
        int largest = cultures.stream().mapToInt(c -> c.kind.maxRadius).max().orElse(40);
        int spacing = type.habitable() ? random.range(26, 44) : random.range(40, 80);
        this.cell = Math.max(spacing * 16, (int) (largest * 1.45) * 2 + 32);
        this.presence = cultures.isEmpty() ? 0.0 : type.habitable() ? random.range(0.45, 0.95) : random.range(0.3, 0.75);
        this.hill = random.chance(0.6) ? random.range(6.0, 22.0) : 0.0;
    }

    public List<Culture> cultures() {
        return cultures;
    }

    /** The site whose cell contains the position, or {@code null}. */
    @Nullable
    public Plan near(int x, int z) {
        if (cultures.isEmpty()) return null;
        int cx = Math.floorDiv(x, cell);
        int cz = Math.floorDiv(z, cell);
        long key = (long) cx << 32 | cz & 0xFFFFFFFFL;
        Optional<Plan> plan = plans.get(key);
        if (plan == null) {
            plan = plan(cx, cz);
            plans.put(key, plan);
        }
        return plan.orElse(null);
    }

    private Optional<Plan> plan(int cx, int cz) {
        PlanetRandom r = new PlanetRandom(PlanetRandom.hash(seed, cx, cz));
        if (!r.chance(presence)) return Optional.empty();
        Culture culture = r.weighted(cultures, Culture::weight);
        SiteKind kind = culture.kind;
        double radius = Math.min(r.range((double) kind.minRadius, kind.maxRadius) * Math.min(1.15, Math.max(0.85, culture.style.grandeur())), kind.maxRadius);
        int margin = (int) (radius * 1.42) + 8;
        int room = cell - 2 * margin;
        long siteSeed = r.nextLong();
        int bestX = 0;
        int bestZ = 0;
        double best = Double.MAX_VALUE;
        double bestHeight = 0.0;
        boolean sea = terrain.sea() != PlanetTerrain.Sea.NONE;
        boolean seafarers = kind == SiteKind.VILLAGE && terrain.sea() == PlanetTerrain.Sea.WATER;
        boolean marine = false;
        for (int attempt = 0; attempt < 14; attempt++) {
            int x = cx * cell + margin + r.nextInt(Math.max(1, room));
            int z = cz * cell + margin + r.nextInt(Math.max(1, room));
            double low = Double.MAX_VALUE;
            double high = -Double.MAX_VALUE;
            double sum = 0.0;
            boolean bad = false;
            for (int i = 0; i < 9 && !bad; i++) {
                double a = Mth.TWO_PI * i / 8.0;
                double d = i == 8 ? 0.0 : radius * (i % 2 == 0 ? 0.9 : 0.5);
                PlanetTerrain.Column column = terrain.raw(Mth.floor(x + Math.cos(a) * d), Mth.floor(z + Math.sin(a) * d));
                low = Math.min(low, column.height());
                high = Math.max(high, column.height());
                sum += column.height();
                bad = column.volcanic() || column.islandAbove() && kind != SiteKind.PROBE;
            }
            if (bad) continue;
            double height = sum / 9.0;
            double score = high - low;
            boolean wet = sea && low < PlanetTerrain.SEA_LEVEL + 1.0;
            if (wet) {
                if (!seafarers || high > PlanetTerrain.SEA_LEVEL - 3.0 || low < PlanetTerrain.SEA_LEVEL - 40.0) continue;
                score = 30.0;
            }
            if (score < best) {
                best = score;
                bestX = x;
                bestZ = z;
                bestHeight = height;
                marine = wet;
            }
        }
        if (best > kind.slope * 2.6) return Optional.empty();
        double base = marine ? PlanetTerrain.SEA_LEVEL + 2.0 : bestHeight + (kind == SiteKind.CASTLE || kind == SiteKind.TEMPLE && hill > 15.0 ? hill : 0.0);
        if (sea) base = Math.max(base, PlanetTerrain.SEA_LEVEL + 1.0);
        return Optional.of(new Plan(culture, bestX, bestZ, radius, (int) Math.round(Math.min(base, 180.0)), marine,
                r.range(0.0, Mth.TWO_PI), siteSeed));
    }

    @Override
    public void shape(PlanetTerrain.Column column, int x, int z) {
        Plan plan = near(x, z);
        if (plan == null || plan.marine) return;
        double dx = x - plan.x;
        double dz = z - plan.z;
        double d = Math.sqrt(dx * dx + dz * dz) / plan.radius;
        if (d >= 1.4) return;
        switch (plan.culture.kind) {
            // Paths follow the land there; the houses only want it gentle.
            case VILLAGE -> column.level(Mth.lerp(0.3, plan.base, Mth.clamp(column.height(), plan.base - 9.0, plan.base + 9.0)), ramp(1.4, 0.9, d));
            case WRECK -> {
                double along = (dx * Math.cos(plan.angle) + dz * Math.sin(plan.angle)) / plan.radius;
                double side = (-dx * Math.sin(plan.angle) + dz * Math.cos(plan.angle)) / plan.radius;
                double furrow = ramp(0.34, 0.12, Math.abs(side)) * ramp(-1.3, -0.5, along) * ramp(0.95, 0.6, along);
                double bank = ramp(0.55, 0.36, Math.abs(side)) * (1.0 - ramp(0.34, 0.2, Math.abs(side))) * ramp(-1.2, -0.4, along) * ramp(1.05, 0.7, along);
                column.level(Mth.lerp(0.35, plan.base, column.height()) - 7.0 * furrow + 3.5 * bank, ramp(1.35, 0.8, d));
            }
            default -> column.level(plan.base + 0.5, ramp(1.38, 1.02, d));
        }
    }

    private static double ramp(double from, double to, double value) {
        double t = Mth.clamp((value - from) / (to - from), 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    private Canvas canvas(Plan plan) {
        // One thread builds a site; others that need it wait for it.
        synchronized (plan) {
            Canvas canvas = plan.canvas.get();
            if (canvas == null) {
                long start = System.nanoTime();
                canvas = new Canvas(terrain);
                try {
                    new Builders(plan, canvas, flora).build();
                } catch (RuntimeException e) {
                    ReconstructingScience.LOGGER.error("Could not finish the {} at {}, {}", plan.culture, plan.x, plan.z, e);
                }
                plan.canvas = new SoftReference<>(canvas);
                ReconstructingScience.LOGGER.debug("Laid out the {} at {}, {} in {} ms", plan.culture, plan.x, plan.z,
                        (System.nanoTime() - start) / 1_000_000);
            }
            return canvas;
        }
    }

    /** The sites with a part in this chunk. */
    private Collection<Plan> in(ChunkAccess chunk) {
        Set<Plan> found = new HashSet<>();
        int x = chunk.getPos().getMinBlockX();
        int z = chunk.getPos().getMinBlockZ();
        for (int i = 0; i < 4; i++) {
            Plan plan = near(x + (i & 1) * 15, z + (i >> 1) * 15);
            if (plan != null && Math.max(Math.abs(plan.x - x - 8), Math.abs(plan.z - z - 8)) < plan.radius * 1.42 + 32.0) found.add(plan);
        }
        return found;
    }

    /** Puts the parts of sites in this chunk into the world, and returns those sites' blocks. */
    public List<Canvas> stamp(WorldGenLevel level, ChunkAccess chunk) {
        if (cultures.isEmpty()) return List.of();
        List<Canvas> result = new ArrayList<>();
        for (Plan plan : in(chunk)) {
            Canvas canvas = canvas(plan);
            canvas.stamp(level, chunk);
            result.add(canvas);
        }
        return result;
    }

    /** The sites closest to a position, nearest first, within {@code cells} cells. */
    public List<Plan> nearest(BlockPos from, int cells) {
        List<Plan> found = new ArrayList<>();
        for (int dx = -cells; dx <= cells; dx++) {
            for (int dz = -cells; dz <= cells; dz++) {
                Plan plan = near(from.getX() + dx * cell, from.getZ() + dz * cell);
                if (plan != null) found.add(plan);
            }
        }
        found.sort((a, b) -> Double.compare(from.distSqr(new BlockPos(a.x, from.getY(), a.z)), from.distSqr(new BlockPos(b.x, from.getY(), b.z))));
        return found;
    }
}

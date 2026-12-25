package com.eithriela.reconstructingscience.planet;

import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The shape of a planet's ground. A planet mixes two to four landforms ({@link Form}), each with its own randomly
 * chosen proportions, in provinces a few hundred blocks wide. On top of those come oceans and rivers, craters,
 * volcanoes, floating islands and caves, depending on the {@link PlanetType}.
 *
 * <p>Two seeds are used: the planet's own decides which landforms it has and their proportions, so a planet has the
 * same character in every world; the terrain seed (which includes the world's seed) decides where they are.
 *
 * <p>Thread-safe. Most of the work is per column and cached per thread, because the noise generator, the biome source
 * and the decorator all ask for the same columns.
 */
public final class PlanetTerrain {
    public static final int MIN_Y = -64;
    public static final int HEIGHT = 384;
    /** Fluid surface on planets with seas (blocks below this y are filled). */
    public static final int SEA_LEVEL = 63;
    /** No landform reaches above this, which leaves room for trees and structures. */
    private static final double CEILING = 262.0;

    /** What fills the low ground. */
    public enum Sea { NONE, WATER, LAVA }

    /** A kind of landform. */
    public enum Form {
        PLAINS, HILLS, RANGES, MESAS, CANYONS, SPIRES, DUNES, COLUMNS, PLATES, OVERHANGS, DOMES, RINGS, MAZE, SINKHOLES,
        STEPS
    }

    /** One column of the terrain. */
    public static final class Column {
        /** The ground's height before the 3D noise. */
        double height;
        /** How far the 3D noise moves the ground, in blocks. */
        double warp;
        /** Middle of the floating island here, and its thickness (0 for none). */
        double islandY;
        double islandThickness;
        /** Lava fills this column up to here (a volcano's crater), or {@link Double#NaN}. */
        double pool = Double.NaN;
        /** -1 (coldest or driest places of the planet) to 1. */
        double temperature;
        double humidity;
        /** Above 0 on land, below 0 at sea. Always positive on planets without a sea. */
        double land = 1.0;
        /** 1 in the middle of a river, 0 outside its valley. */
        double river;
        Form form = Form.PLAINS;
        /** 0 at the foot of a volcano, 1 at its rim. */
        double volcano;
        /** 1 where a site has levelled the ground, 0 where the land is as it was. */
        double site;

        /** Moves the ground towards {@code height}, all the way where {@code strength} is 1. */
        public void level(double height, double strength) {
            if (strength <= 0.0) return;
            this.height = Mth.lerp(strength, this.height, height);
            warp *= 1.0 - strength;
            river *= 1.0 - strength;
            site = Math.max(site, strength);
            if (strength > 0.3) islandThickness = 0.0;
        }

        /** Whether a volcano shaped this column. */
        public boolean volcanic() {
            return volcano > 0.0 || !Double.isNaN(pool);
        }

        public boolean islandAbove() {
            return islandThickness > 0.0;
        }

        public double height() {
            return height;
        }

        public double temperature() {
            return temperature;
        }

        public double humidity() {
            return humidity;
        }

        public Form form() {
            return form;
        }
    }

    private final Sea sea;
    private final List<Province> provinces = new ArrayList<>();
    private final double sharpness;
    private final double baseLevel;
    private final double broadAmplitude;
    private final double landBias;
    private final Fbm broad;
    private final Fbm continents;
    private final Fbm warp;
    private final double warpStretch;
    private final Fbm temperature;
    private final Fbm humidity;
    private final Fbm bend;
    private final double bendAmount;
    private final List<CraterLayer> craters = new ArrayList<>();
    private final Volcanoes volcanoes;
    private final Fbm rivers;
    private final double riverWidth;
    private final Fbm islands;
    private final Fbm islandHeights;
    private final double islandThreshold;
    private final double islandLevel;
    private final Fbm cheese;
    private final Fbm wormA;
    private final Fbm wormB;
    private final double cheeseThreshold;
    private final double wormWidth;
    private final boolean openCaves;

    private final ThreadLocal<ColumnCache> cache = ThreadLocal.withInitial(ColumnCache::new);
    /** Changes the ground where something stands on it. */
    private volatile Shaper shaper = (column, x, z) -> {
    };

    /** Changes a finished column, for example to level the ground for a city. */
    public interface Shaper {
        void shape(Column column, int x, int z);
    }

    /**
     * @param character the planet's own stream, the same in every world
     * @param position  the stream that also depends on the world's seed
     */
    PlanetTerrain(PlanetClimate climate, PlanetRandom character, PlanetRandom position) {
        PlanetType type = climate.type();
        this.sea = chooseSea(climate, character.fork("sea"));
        PlanetRandom r = character.fork("layout");
        double airless = Mth.clamp(1.0 - climate.atmosphere() / 0.6, 0.0, 1.0);
        // Weak gravity lets mountains stand higher.
        double relief = r.range(0.75, 1.3) * Mth.clamp(Math.pow(Math.max(0.2, climate.gravity()), -0.35), 0.8, 1.45);

        int count = r.weighted(List.of(2, 3, 4), n -> n == 3 ? 3.0 : 2.0);
        List<Form> forms = r.sample(List.of(Form.values()), count, form -> weight(type, form));
        double provinceSize = r.range(320.0, 900.0);
        this.sharpness = r.range(5.0, 14.0);
        for (Form form : forms) {
            provinces.add(new Province(form, character.fork("form/" + form), position.fork("form/" + form), relief,
                    provinceSize, r.range(-0.25, 0.25)));
        }
        this.landBias = switch (type) {
            case OCEAN -> r.range(-0.42, -0.24);
            case FROZEN_OCEAN -> r.range(-0.35, -0.1);
            case TROPICAL -> r.range(-0.2, 0.1);
            case SWAMP -> r.range(-0.02, 0.15);
            case ARID -> r.range(0.45, 0.85);
            case SAVANNA -> r.range(0.25, 0.55);
            case ICY -> r.range(-0.1, 0.4);
            case VOLCANIC -> r.range(-0.05, 0.35);
            default -> r.range(-0.02, 0.32);
        };
        this.baseLevel = sea == Sea.NONE ? r.range(66.0, 100.0) : SEA_LEVEL + r.range(3.0, 8.0);
        this.broadAmplitude = sea == Sea.NONE ? r.range(8.0, 38.0) : r.range(4.0, 22.0);
        this.broad = new Fbm(position.fork("broad"), r.range(500.0, 1100.0), 3, 0.5);
        this.continents = new Fbm(position.fork("continents"),
                type == PlanetType.OCEAN ? r.range(260.0, 700.0) : r.range(600.0, 1500.0), 5, 0.5);
        this.bend = new Fbm(position.fork("bend"), r.range(120.0, 320.0), 2, 0.5);
        this.bendAmount = r.range(10.0, 70.0);
        double warpSize = r.range(38.0, 80.0);
        this.warp = new Fbm(position.fork("warp"), warpSize, 2, 0.45);
        this.warpStretch = r.range(0.6, 1.8);
        this.temperature = new Fbm(position.fork("temperature"), r.range(450.0, 1000.0), 3, 0.5);
        this.humidity = new Fbm(position.fork("humidity"), r.range(350.0, 850.0), 3, 0.5);

        PlanetRandom c = character.fork("craters");
        double craterChance = type == PlanetType.ROCKY || type == PlanetType.ICY || type == PlanetType.MARTIAN
                ? 0.35 + 0.6 * airless : type == PlanetType.VOLCANIC ? 0.35 * airless : 0.0;
        double[] sizes = {c.range(42.0, 75.0), c.range(130.0, 230.0), c.range(420.0, 760.0)};
        for (int i = 0; i < sizes.length; i++) {
            if (c.chance(craterChance)) {
                craters.add(new CraterLayer(new Cells(position.fork("craters" + i).seed(), sizes[i], 0.8),
                        c.range(0.35, 0.9), c.range(0.16, 0.34), c.range(0.1, 0.45)));
            }
        }

        PlanetRandom v = character.fork("volcanoes");
        double volcanoChance = switch (type) {
            case VOLCANIC -> 0.9;
            case TOXIC -> 0.55;
            case TROPICAL, OCEAN -> 0.3;
            case MARTIAN -> 0.25;
            case TERRESTRIAL, ALPINE, ROCKY -> 0.12;
            default -> 0.05;
        };
        this.volcanoes = v.chance(volcanoChance)
                ? new Volcanoes(new Cells(position.fork("volcanoes").seed(), v.range(430.0, 1000.0), 0.7), v) : null;

        PlanetRandom w = character.fork("rivers");
        boolean hasRivers = sea == Sea.WATER && type != PlanetType.ICY && w.chance(type == PlanetType.ARID ? 0.35 : 0.8);
        this.rivers = hasRivers ? new Fbm(position.fork("rivers"), w.range(480.0, 900.0), 3, 0.4) : null;
        this.riverWidth = w.range(0.018, 0.045);

        PlanetRandom f = character.fork("islands");
        double islandChance = type.habitable() ? 0.13 : type == PlanetType.ROCKY || type == PlanetType.ICY ? 0.08 : 0.05;
        boolean hasIslands = f.chance(islandChance);
        this.islands = hasIslands ? new Fbm(position.fork("islands"), f.range(90.0, 210.0), 3, 0.45) : null;
        this.islandHeights = hasIslands ? new Fbm(position.fork("islandHeights"), 340.0, 2, 0.5) : null;
        this.islandThreshold = f.range(0.18, 0.42);
        this.islandLevel = f.range(172.0, 215.0);

        PlanetRandom k = character.fork("caves");
        this.cheese = new Fbm(position.fork("cheese"), k.range(60.0, 130.0), 2, 0.5);
        double wormSize = k.range(70.0, 130.0);
        this.wormA = new Fbm(position.fork("wormA"), wormSize, 2, 0.4);
        this.wormB = new Fbm(position.fork("wormB"), wormSize, 2, 0.4);
        boolean riddled = k.chance(0.2);
        this.cheeseThreshold = riddled ? k.range(0.32, 0.45) : k.range(0.48, 0.95);
        this.wormWidth = riddled ? k.range(0.1, 0.15) : k.range(0.04, 0.1);
        this.openCaves = k.chance(0.35);
    }

    private static Sea chooseSea(PlanetClimate climate, PlanetRandom random) {
        double t = climate.temperature();
        return switch (climate.type()) {
            case VOLCANIC -> random.chance(t > 330.0 ? 0.75 : 0.45) ? Sea.LAVA : Sea.NONE;
            case TOXIC -> random.chance(0.25) ? Sea.LAVA : Sea.NONE;
            case ROCKY -> t > 480.0 && random.chance(0.4) ? Sea.LAVA : Sea.NONE;
            case MARTIAN -> Sea.NONE;
            // Frozen over: the painter turns its surface into ice.
            case ICY -> random.chance(0.55) ? Sea.WATER : Sea.NONE;
            default -> Sea.WATER;
        };
    }

    /** How much a planet of {@code type} favours a landform. */
    private static double weight(PlanetType type, Form form) {
        return switch (type) {
            case ICY -> switch (form) {
                case PLATES -> 5; case SPIRES -> 3; case PLAINS, HILLS, DUNES -> 2; case RANGES, CANYONS -> 2.5;
                case MESAS, OVERHANGS, DOMES, COLUMNS, STEPS, MAZE -> 1.2; case RINGS -> 0.8; case SINKHOLES -> 1;
            };
            case SNOWY, FROZEN_OCEAN -> switch (form) {
                case HILLS -> 4; case RANGES, PLAINS -> 3; case PLATES -> 1.5; case CANYONS, MESAS, OVERHANGS -> 1;
                case SPIRES, STEPS, SINKHOLES, DOMES -> 0.7; case DUNES, COLUMNS, MAZE, RINGS -> 0.3;
            };
            case ALPINE -> switch (form) {
                case RANGES -> 8; case HILLS -> 3; case CANYONS, OVERHANGS, SPIRES -> 1.5; case STEPS, MESAS -> 1;
                case PLAINS -> 1; default -> 0.3;
            };
            case TERRESTRIAL -> switch (form) {
                case HILLS, PLAINS -> 4; case RANGES -> 3; case CANYONS, MESAS, OVERHANGS -> 1.3;
                case SPIRES, SINKHOLES, STEPS, DOMES -> 0.9; case COLUMNS, MAZE, RINGS, PLATES, DUNES -> 0.4;
            };
            case OCEAN -> switch (form) {
                case HILLS -> 4; case PLAINS -> 2; case RANGES, SPIRES, OVERHANGS -> 1.5; case DOMES, SINKHOLES, COLUMNS -> 1;
                default -> 0.5;
            };
            case TROPICAL -> switch (form) {
                case HILLS -> 3; case SPIRES, SINKHOLES, OVERHANGS, RANGES -> 2; case PLAINS -> 2; case DOMES, MESAS, STEPS -> 1.3;
                default -> 0.5;
            };
            case SWAMP -> switch (form) {
                case PLAINS -> 8; case HILLS -> 3; case SINKHOLES -> 2; case SPIRES, DOMES, OVERHANGS -> 0.8; default -> 0.2;
            };
            case SAVANNA -> switch (form) {
                case PLAINS -> 5; case HILLS -> 3; case MESAS, CANYONS -> 2.2; case STEPS, SPIRES -> 1; default -> 0.4;
            };
            case ARID -> switch (form) {
                case DUNES -> 5; case MESAS, CANYONS -> 4; case PLAINS, HILLS -> 2; case MAZE, SPIRES, STEPS -> 1.8;
                case OVERHANGS, SINKHOLES -> 1; default -> 0.6;
            };
            case MARTIAN -> switch (form) {
                case DUNES, MESAS, CANYONS -> 4; case HILLS, PLAINS -> 3; case RANGES, STEPS -> 1.5; case MAZE -> 1.5;
                default -> 0.6;
            };
            case ROCKY -> switch (form) {
                case PLAINS, HILLS -> 3; case RANGES -> 2.2; case CANYONS, PLATES, DUNES -> 1.7;
                case SPIRES, COLUMNS, MESAS, STEPS, DOMES, OVERHANGS, MAZE, RINGS, SINKHOLES -> 1.3;
            };
            case VOLCANIC -> switch (form) {
                case PLATES, COLUMNS -> 3.5; case RANGES, HILLS -> 3; case SPIRES, OVERHANGS, PLAINS -> 2;
                case CANYONS, STEPS, MAZE -> 1.5; default -> 0.8;
            };
            case TOXIC -> switch (form) {
                case PLAINS, HILLS -> 3; case DOMES, CANYONS, SINKHOLES -> 2.5; case PLATES, RINGS, OVERHANGS, MESAS -> 2;
                default -> 1;
            };
        };
    }

    public Sea sea() {
        return sea;
    }

    public List<Form> forms() {
        return provinces.stream().map(p -> p.form).toList();
    }

    public boolean hasIslands() {
        return islands != null;
    }

    public boolean hasVolcanoes() {
        return volcanoes != null;
    }

    public int craterLayers() {
        return craters.size();
    }

    /** The column at a block position. The result is shared: do not change it. */
    public Column column(int x, int z) {
        return cache.get().get(this, x, z);
    }

    /** The column as nature made it, without what a {@link Shaper} does to it. Not cached. */
    public Column raw(int x, int z) {
        return compute(x, z);
    }

    /** Must be called before the terrain is used by other threads. */
    void setShaper(Shaper shaper) {
        this.shaper = shaper;
        cache.remove();
    }

    /** Positive inside the ground, negative in the air; within -1 to 1. */
    double density(Column column, int x, int y, int z) {
        double ground = column.height - y;
        if (column.warp > 0.5 && Math.abs(ground) < column.warp * 1.8) {
            ground += column.warp * warp.at(x, y * warpStretch, z);
        }
        double density = ground / 24.0;
        if (column.islandThickness > 0.0) {
            double above = y - column.islandY;
            // Flat on top, tapering towards a point below.
            double inside = above > 0.0 ? column.islandThickness * 0.22 - above
                    : column.islandThickness + above * (0.9 + 0.35 * warp.at(x, y, z));
            density = Math.max(density, inside / 24.0);
        }
        if (density <= 0.0) return Math.max(density, -1.0);
        if (y > MIN_Y + 8) density = Math.min(density, cave(column, x, y, z));
        return Math.min(density, 1.0);
    }

    /** Negative inside a cave. */
    private double cave(Column column, int x, int y, int z) {
        double depth = column.height - y;
        double seal = openCaves ? 0.0 : Math.max(0.0, 1.0 - depth / 14.0) * 0.5;
        // Never let the sea floor or a crater lake drain into a cave.
        if (column.land < 0.06 || column.river > 0.0 || !Double.isNaN(column.pool)) {
            seal = Math.max(seal, Math.max(0.0, 1.0 - depth / 22.0) * 2.0);
        }
        // Nor a city.
        if (column.site > 0.0) seal = Math.max(seal, column.site * Math.max(0.0, 1.0 - depth / 26.0) * 3.0);
        double hall = (cheeseThreshold - cheese.at(x, y * 1.7, z)) * 2.0 + seal;
        double worm = Math.max(Math.abs(wormA.at(x, y * 1.3, z)), Math.abs(wormB.at(x, y * 1.3, z)));
        double tunnel = (worm - wormWidth) * 3.0 + seal;
        return Math.min(hall, tunnel);
    }

    private Column compute(int blockX, int blockZ) {
        Column c = new Column();
        double bendX = bend.at(blockX, blockZ) * bendAmount;
        double bendZ = bend.at(blockX + 5000.0, blockZ - 5000.0) * bendAmount;
        double x = blockX + bendX;
        double z = blockZ + bendZ;
        c.temperature = Mth.clamp(temperature.at(blockX, blockZ), -1.0, 1.0);
        c.humidity = Mth.clamp(humidity.at(blockX, blockZ), -1.0, 1.0);

        double ground = baseLevel + broad.at(blockX, blockZ) * broadAmplitude;
        double relief = 1.0;
        if (sea != Sea.NONE) {
            c.land = continents.at(x, z) + landBias;
            if (c.land < 0.0) {
                double depth = Mth.clampedMap(c.land, -0.45, 0.0, 1.0, 0.0);
                ground = SEA_LEVEL - 2.0 - 40.0 * Math.pow(depth, 0.8) + broad.at(blockX, blockZ) * 8.0 * depth;
                relief = 0.25 * depth;
            } else {
                double inland = smooth(0.0, 0.2, c.land);
                ground = Mth.lerp(inland, SEA_LEVEL + 1.0, Math.max(SEA_LEVEL + 2.0, ground + 14.0 * Math.min(c.land, 1.0)));
                relief = 0.04 + 0.96 * inland;
            }
        }

        shape(c, x, z, blockX, blockZ, relief);
        c.height += ground;
        for (CraterLayer layer : craters) layer.apply(c, blockX, blockZ);
        if (volcanoes != null) volcanoes.apply(c, blockX, blockZ);
        if (rivers != null && c.land > 0.0 && Double.isNaN(c.pool)) river(c, x, z);
        if (c.height > CEILING - 50.0) {
            double over = c.height - (CEILING - 50.0);
            c.height = CEILING - 50.0 + 50.0 * (1.0 - Math.exp(-over / 50.0));
        }
        c.height = Math.max(c.height, MIN_Y + 14.0);
        if (islands != null) {
            double mask = islands.at(blockX, blockZ) - islandThreshold;
            if (mask > 0.0) {
                c.islandThickness = Math.min(58.0, mask * 130.0);
                c.islandY = islandLevel + islandHeights.at(blockX, blockZ) * 26.0;
                if (c.height > c.islandY - 45.0) c.islandThickness = 0.0;
            }
        }
        return c;
    }

    /** Mixes the planet's landforms by the province the position is in. */
    private void shape(Column c, double x, double z, int blockX, int blockZ, double relief) {
        double[] weights = new double[provinces.size()];
        double total = 0.0;
        double most = -1.0;
        for (int i = 0; i < weights.length; i++) {
            Province province = provinces.get(i);
            weights[i] = Math.exp(sharpness * (province.mask.at(blockX, blockZ) + province.bias));
            total += weights[i];
            if (weights[i] > most) {
                most = weights[i];
                c.form = province.form;
            }
        }
        double[] out = new double[2];
        for (int i = 0; i < weights.length; i++) {
            double weight = weights[i] / total;
            if (weight < 0.015) continue;
            provinces.get(i).shape(x, z, out);
            c.height += out[0] * weight * relief;
            c.warp += out[1] * weight * relief;
        }
    }

    private void river(Column c, double x, double z) {
        double distance = Math.abs(rivers.at(x, z));
        double valley = riverWidth * 4.5;
        if (distance > valley || c.height > SEA_LEVEL + 85.0) return;
        double strength = smooth(SEA_LEVEL + 85.0, SEA_LEVEL + 55.0, c.height);
        double bank = smooth(valley, riverWidth, distance) * strength;
        double level = SEA_LEVEL + 1.5;
        if (c.height > level) c.height = Mth.lerp(bank, c.height, level);
        c.warp *= 1.0 - bank;
        if (distance < riverWidth && strength > 0.95) {
            double bed = SEA_LEVEL - 2.0 - 6.0 * smooth(riverWidth, 0.0, distance);
            c.height = Math.min(c.height, Mth.lerp(smooth(riverWidth, riverWidth * 0.6, distance), c.height, bed));
            c.river = bank;
        }
    }

    /** 0 at {@code from}, 1 at {@code to}, smooth in between. {@code from} may be the larger one. */
    static double smooth(double from, double to, double value) {
        double t = Mth.clamp((value - from) / (to - from), 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    /** One landform with its proportions. */
    private static final class Province {
        final Form form;
        final Fbm mask;
        final double bias;
        private final Fbm main;
        private final Fbm detail;
        private final Cells cells;
        private final double height;
        private final double size;
        private final double shape;
        private final double overhang;
        private final double angle;

        Province(Form form, PlanetRandom r, PlanetRandom position, double relief, double provinceSize, double bias) {
            this.form = form;
            this.bias = bias;
            this.mask = new Fbm(position.fork("mask"), provinceSize, 2, 0.4);
            this.angle = position.fork("angle").range(0.0, Math.PI);
            this.shape = r.next();
            this.overhang = r.chance(0.3) ? r.range(6.0, 20.0) : 0.0;
            double h;
            double s;
            switch (form) {
                case PLAINS -> { h = r.range(4.0, 14.0); s = r.range(120.0, 260.0); }
                case HILLS -> { h = r.range(16.0, 42.0); s = r.range(110.0, 260.0); }
                case RANGES -> { h = r.range(75.0, 165.0); s = r.range(230.0, 520.0); }
                case MESAS -> { h = r.range(45.0, 110.0); s = r.range(130.0, 320.0); }
                case CANYONS -> { h = r.range(45.0, 95.0); s = r.range(150.0, 380.0); }
                case SPIRES -> { h = r.range(45.0, 135.0); s = r.range(28.0, 85.0); }
                case DUNES -> { h = r.range(9.0, 30.0); s = r.range(45.0, 120.0); }
                case COLUMNS -> { h = r.range(16.0, 60.0); s = r.range(7.0, 19.0); }
                case PLATES -> { h = r.range(22.0, 60.0); s = r.range(70.0, 210.0); }
                case OVERHANGS -> { h = r.range(24.0, 60.0); s = r.range(140.0, 300.0); }
                case DOMES -> { h = r.range(20.0, 70.0); s = r.range(60.0, 170.0); }
                case RINGS -> { h = r.range(16.0, 50.0); s = r.range(190.0, 420.0); }
                case MAZE -> { h = r.range(22.0, 60.0); s = r.range(40.0, 90.0); }
                case SINKHOLES -> { h = r.range(30.0, 75.0); s = r.range(60.0, 140.0); }
                default -> { h = r.range(40.0, 100.0); s = r.range(160.0, 360.0); }
            }
            this.height = h * relief;
            this.size = s;
            this.main = new Fbm(position.fork("main"), s, switch (form) {
                case RANGES -> 5;
                case DUNES, CANYONS, MAZE -> 2;
                default -> 4;
            }, 0.48);
            this.detail = new Fbm(position.fork("detail"), Math.max(24.0, s * 0.3), 3, 0.5);
            this.cells = new Cells(position.fork("cells").seed(), s, form == Form.COLUMNS ? 0.75 : 0.9);
        }

        /** Writes the height above the ground level to {@code out[0]} and the 3D noise strength to {@code out[1]}. */
        void shape(double x, double z, double[] out) {
            out[1] = overhang;
            switch (form) {
                case PLAINS -> {
                    out[0] = main.at(x, z) * height;
                    out[1] = 0.0;
                }
                case HILLS -> out[0] = (main.at(x, z) * 0.75 + 0.35) * height;
                case RANGES -> {
                    double ridge = main.ridged(x, z);
                    out[0] = Math.pow(ridge, 1.0 + shape * 1.2) * height * 1.35 + detail.at(x, z) * 5.0;
                }
                case MESAS -> {
                    // Flat steps with steep sides; the taller the step, the fewer of them.
                    double steps = 2.0 + Math.floor(shape * 4.0);
                    double level = Mth.clamp(main.at(x, z) * 0.75 + 0.4, 0.0, 1.0) * steps;
                    double step = Math.floor(level);
                    out[0] = (step + smooth(0.72, 0.98, level - step)) / steps * height + detail.at(x, z) * 2.5;
                }
                case CANYONS -> {
                    double river = Math.abs(main.at(x, z));
                    double width = 0.1 + shape * 0.12;
                    double wall = smooth(width * 0.35, width, river);
                    // Ledges half way up the walls.
                    double ledge = smooth(width, width * 2.2, river);
                    out[0] = (wall * 0.62 + ledge * 0.38) * height + detail.at(x, z) * 4.0;
                }
                case SPIRES -> {
                    Cells.Hit hit = cells.at(x, z);
                    double radius = size * (0.3 + 0.3 * hit.random(1));
                    double t = Math.max(0.0, 1.0 - hit.distance() / radius);
                    double tall = hit.random(2) < 0.75 ? 0.35 + 0.65 * hit.random(3) : 0.0;
                    out[0] = Math.pow(t, 0.55 + shape * 1.3) * tall * height * 1.25 + detail.at(x, z) * 5.0;
                }
                case DUNES -> {
                    double along = x * Math.cos(angle) + z * Math.sin(angle);
                    double phase = along / size + main.at(x * 0.45, z * 0.45) * 1.1;
                    double t = phase - Math.floor(phase);
                    // Gentle on the windward side, steep on the other.
                    double wave = t < 0.72 ? smooth(0.0, 0.72, t) : smooth(1.0, 0.72, t);
                    out[0] = wave * height * (0.65 + 0.35 * detail.at(x, z));
                    out[1] = 0.0;
                }
                case COLUMNS -> {
                    Cells.Hit hit = cells.at(x, z);
                    double broad = detail.at((x - hit.dx()) * 0.35, (z - hit.dz()) * 0.35) * 0.5 + 0.5;
                    double step = (broad * (0.4 + shape * 0.6) + hit.random(1) * (0.6 - shape * 0.4)) * height;
                    out[0] = Math.round(step / 3.0) * 3.0;
                    out[1] = 0.0;
                }
                case PLATES -> {
                    Cells.Hit hit = cells.at(x, z);
                    double edge = hit.edge() + detail.at(x, z) * 3.0;
                    double crack = 3.0 + shape * 9.0;
                    double plate = (hit.random(1) - 0.3) * height * 0.45 + hit.dx() * 0.05 * (hit.random(2) - 0.5);
                    double ridge = smooth(crack + 14.0, crack + 2.0, edge) * height * 0.16;
                    out[0] = Mth.lerp(smooth(crack, crack * 0.3, edge), plate + ridge, -height);
                    out[1] = 0.0;
                }
                case OVERHANGS -> {
                    out[0] = (main.at(x, z) * 0.7 + 0.5) * height;
                    out[1] = 14.0 + shape * 30.0;
                }
                case DOMES -> {
                    Cells.Hit hit = cells.at(x, z);
                    double radius = size * (0.28 + 0.3 * hit.random(1));
                    double t = hit.distance() / radius;
                    double dome = t < 1.0 ? Math.sqrt(1.0 - t * t) : 0.0;
                    out[0] = dome * height * (0.35 + 0.65 * hit.random(2)) + main.at(x, z) * 5.0;
                }
                case RINGS -> {
                    Cells.Hit hit = cells.at(x, z);
                    double t = hit.distance() / (13.0 + shape * 26.0) + hit.random(1);
                    double fade = smooth(size * 0.75, size * 0.35, hit.distance());
                    out[0] = (0.5 + 0.5 * Math.sin(t * Math.PI * 2.0)) * fade * height * 0.7 + main.at(x, z) * 8.0;
                }
                case MAZE -> {
                    double passage = Math.abs(main.at(x, z));
                    double wall = smooth(0.1, 0.2 + shape * 0.12, passage);
                    out[0] = wall * height * (0.75 + 0.25 * detail.at(x * 0.4, z * 0.4));
                }
                case SINKHOLES -> {
                    Cells.Hit hit = cells.at(x, z);
                    double radius = size * (0.18 + 0.22 * hit.random(1));
                    double hole = hit.random(2) < 0.7 ? smooth(radius, radius * 0.72, hit.distance()) : 0.0;
                    out[0] = height * 0.4 + main.at(x, z) * 9.0 - hole * height * (0.6 + 0.6 * hit.random(3));
                }
                case STEPS -> {
                    double rise = 3.0 + Math.floor(shape * 6.0);
                    double level = (main.at(x, z) * 0.6 + 0.55) * height;
                    double step = Math.floor(level / rise);
                    out[0] = (step + smooth(0.55, 1.0, level / rise - step)) * rise;
                }
            }
        }
    }

    /** Impact craters of one size. */
    private record CraterLayer(Cells cells, double chance, double depth, double rim) {
        void apply(Column c, int x, int z) {
            Cells.Hit hit = cells.at(x, z);
            if (hit.random(1) > chance) return;
            double radius = cells.size() * (0.14 + 0.24 * hit.random(2));
            double t = hit.distance() / radius;
            if (t > 1.6) return;
            double deep = Math.min(48.0, radius * depth * 1.5);
            double wall = deep * rim;
            double change;
            if (t < 1.0) {
                // A bowl; large craters have a flat floor and a central peak.
                double bowl = Math.pow(t, radius > 45.0 ? 4.0 : 2.2);
                change = Mth.lerp(bowl, -deep, wall);
                if (radius > 60.0) change += deep * 0.55 * Math.exp(-Mth.square(t * 6.5));
                c.warp *= t;
            } else {
                change = wall * Mth.square(1.0 - (t - 1.0) / 0.6);
            }
            c.height += change;
        }
    }

    /** Volcanoes with a lava lake in the crater. */
    private static final class Volcanoes {
        private final Cells cells;
        private final double chance;
        private final double height;
        private final double slope;
        private final double crater;
        private final boolean active;

        Volcanoes(Cells cells, PlanetRandom random) {
            this.cells = cells;
            this.chance = random.range(0.35, 0.9);
            this.height = random.range(65.0, 150.0);
            this.slope = random.range(1.2, 2.2);
            this.crater = random.range(0.09, 0.22);
            this.active = random.chance(0.8);
        }

        void apply(Column c, int x, int z) {
            Cells.Hit hit = cells.at(x, z);
            if (hit.random(1) > chance) return;
            double radius = Math.min(cells.size() * 0.42, 110.0 + 170.0 * hit.random(2));
            // The outline is not a perfect circle.
            double angle = Math.atan2(hit.dz(), hit.dx());
            double wobble = 1.0 + 0.07 * Math.sin(angle * 3.0 + hit.random(5) * 6.0) + 0.05 * Math.sin(angle * 5.0 + hit.random(6) * 6.0);
            double t = hit.distance() * wobble / radius;
            if (t >= 1.0) return;
            double foot = SEA_LEVEL + 6.0;
            double tall = height * (0.55 + 0.45 * hit.random(3));
            double inner = crater * (0.8 + 0.5 * hit.random(4));
            double rim = foot + tall * Math.pow(1.0 - inner, slope);
            double cone = foot + tall * Math.pow(1.0 - t, slope);
            double blend = smooth(1.0, 0.72, t);
            double gully = Math.abs(Math.sin(angle * 11.0 + hit.random(7) * 6.0)) * 5.0 * smooth(inner, 0.4, t) * (1.0 - t);
            if (t < inner) {
                double deep = Math.min(tall * 0.55, 14.0 + radius * inner * 0.6);
                double bowl = smooth(inner, inner * 0.55, t);
                c.height = rim - deep * bowl;
                c.warp = 0.0;
                if (active) c.pool = Math.floor(rim - deep * 0.45);
            } else {
                c.height = Mth.lerp(blend, c.height, Math.max(cone - gully, Mth.lerp(blend, c.height, cone - gully)));
                c.warp *= 1.0 - blend;
            }
            c.volcano = Mth.clamp((1.0 - t) / (1.0 - inner), 0.0, 1.0);
            c.land = Math.max(c.land, 0.3 * blend);
        }
    }

    /** The latest columns one thread asked for, by position. */
    private static final class ColumnCache {
        private static final int SIZE = 2048;
        private final long[] keys = new long[SIZE];
        private final Column[] columns = new Column[SIZE];

        Column get(PlanetTerrain terrain, int x, int z) {
            long key = (long) x << 32 | z & 0xFFFFFFFFL;
            int slot = (int) (PlanetRandom.mix(key) & SIZE - 1);
            Column column = columns[slot];
            if (column == null || keys[slot] != key) {
                column = terrain.compute(x, z);
                terrain.shaper.shape(column, x, z);
                keys[slot] = key;
                columns[slot] = column;
            }
            return column;
        }
    }
}

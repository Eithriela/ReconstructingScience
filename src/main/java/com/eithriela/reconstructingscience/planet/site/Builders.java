package com.eithriela.reconstructingscience.planet.site;

import com.eithriela.reconstructingscience.planet.PlanetFlora;
import com.eithriela.reconstructingscience.planet.PlanetRandom;
import com.eithriela.reconstructingscience.planet.PlanetTerrain;
import com.eithriela.reconstructingscience.planet.site.Kit.Body;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

/** Lays out each kind of site. Everything is worked out from the site's own random numbers and its culture's style. */
final class Builders {
    private final Kit k;
    private final Canvas c;
    private final PlanetRandom r;
    private final Style s;
    private final Sites.Plan plan;
    private final PlanetFlora flora;
    private final int base;

    Builders(Sites.Plan plan, Canvas canvas, PlanetFlora flora) {
        this.plan = plan;
        this.c = canvas;
        this.r = new PlanetRandom(plan.seed());
        this.s = plan.culture().style();
        this.k = new Kit(canvas, r, s);
        this.flora = flora;
        this.base = plan.base();
    }

    void build() {
        switch (plan.culture().kind()) {
            case CITY -> city();
            case VILLAGE -> village();
            case CASTLE -> castle();
            case OUTPOST -> outpost();
            case WRECK -> wreck();
            case TEMPLE -> temple();
            case MONOLITHS -> monoliths();
            case DOMES -> domes();
            case SPIRE -> spire();
            case PROBE -> probe(plan.x(), plan.z());
        }
    }

    // ---------------------------------------------------------------------------------------------------------- city

    private void city() {
        PlanetRandom look = new PlanetRandom(s.seed());
        int pitch = look.range(19, 30);
        int street = look.range(2, 3);
        boolean radial = look.chance(0.35);
        double tallest = look.range(4.0, 15.0) * s.grandeur();
        double falloff = look.range(0.8, 2.2);
        double radius = plan.radius();
        double plaza = pitch * look.range(0.7, 1.2);
        double turn = r.range(0.0, Mth.HALF_PI);
        double cos = radial ? 1.0 : Math.cos(turn);
        double sin = radial ? 0.0 : Math.sin(turn);
        List<double[]> lots = new ArrayList<>();
        if (radial) {
            for (int ring = 1; ring * pitch + plaza * 0.4 < radius; ring++) {
                double at = ring * pitch + plaza * 0.4;
                int count = Math.max(4, (int) (Mth.TWO_PI * at / pitch));
                double offset = r.next();
                for (int i = 0; i < count; i++) {
                    double a = Mth.TWO_PI * (i + offset) / count;
                    lots.add(new double[]{Math.cos(a) * at, Math.sin(a) * at, a});
                }
                circle(at + pitch * 0.5, street);
            }
            for (int i = 0, n = look.range(4, 8); i < n; i++) {
                double a = Mth.TWO_PI * i / n;
                k.path(plan.x(), plan.z(), plan.x() + Math.cos(a) * radius, plan.z() + Math.sin(a) * radius, street, 0.0, s.path());
            }
        } else {
            int n = (int) (radius / pitch);
            for (int i = -n; i <= n; i++) {
                for (int j = -n; j <= n; j++) {
                    double u = i * pitch;
                    double v = j * pitch;
                    double d = Math.hypot(u, v);
                    if (d > radius - pitch * 0.4 || d < plaza) continue;
                    lots.add(new double[]{u * cos - v * sin, u * sin + v * cos, turn});
                }
            }
            for (int i = -n; i < n; i++) {
                double u = (i + 0.5) * pitch;
                double half = Math.sqrt(Math.max(0.0, radius * radius - u * u));
                k.path(plan.x() + u * cos + half * sin, plan.z() + u * sin - half * cos, plan.x() + u * cos - half * sin,
                        plan.z() + u * sin + half * cos, street, 0.0, s.path());
                k.path(plan.x() - half * cos - u * sin, plan.z() - half * sin + u * cos, plan.x() + half * cos - u * sin,
                        plan.z() + half * sin + u * cos, street, 0.0, s.path());
            }
        }
        for (double[] lot : lots) {
            double d = Math.hypot(lot[0], lot[1]) / radius;
            if (r.chance(0.07 + 0.18 * d)) {
                if (s.life() && r.chance(0.5)) grove(plan.x() + lot[0], plan.z() + lot[1], pitch * 0.3);
                continue;
            }
            Style style = s.varied(r);
            Kit kit = k.with(style);
            double size = (pitch / 2.0 - street - 0.5) * r.range(0.72, 1.0);
            int storeys = Math.max(1, (int) Math.round(tallest * Math.pow(1.0 - d * 0.85, falloff) * r.range(0.35, 1.1)));
            storeys = Math.min(storeys, 150 / style.storey());
            Shape shape = style.shape();
            if (shape == Shape.ROUND || shape == Shape.STAR) size *= 1.05;
            double towards = Math.atan2(-lot[1], -lot[0]);
            // Doors open along one of the building's own sides.
            double door = lot[2] + Math.round((towards - lot[2]) / Mth.HALF_PI) * Mth.HALF_PI;
            double taper = r.chance(0.4) ? r.range(0.15, 0.55) : 0.0;
            int setbacks = r.range(1, 4);
            boolean stepped = r.chance(0.5);
            DoubleUnaryOperator profile = storeys < 3 ? t -> 1.0
                    : stepped ? t -> 1.0 - taper * Math.floor(t * 0.999 * (setbacks + 1)) / (setbacks + 1) : t -> 1.0 - taper * t;
            Style.Roof roof = storeys > 6 && r.chance(0.5) ? Style.Roof.FLAT : style.roofShape();
            kit.building(shape, plan.x() + lot[0] + 0.0, base, plan.z() + lot[1], storeys, size, 1.0, lot[2],
                    storeys > 5 ? style.twist() : 0.0, profile, r.range(0.5, 1.0), roof, door);
        }
        k.platform(s.shape(), plan.x(), base, plan.z(), plaza * 0.62, turn, s.floor(), Kit.trim(s.second()));
        monument(plan.x(), base, plan.z(), look.nextInt(4), s.grandeur() * r.range(0.8, 1.3));
        for (int i = 0; i < radius / 5.0; i++) {
            double a = r.range(0.0, Mth.TWO_PI);
            double d = radius * Math.sqrt(r.next());
            int x = Mth.floor(plan.x() + Math.cos(a) * d);
            int z = Mth.floor(plan.z() + Math.sin(a) * d);
            if (c.covered(x, z)) k.lamp(x, z, 3);
        }
        if (s.living()) villagers(r.range(10, 18), radius * 0.6);
        if (look.chance(0.3)) cityWall(radius + 6.0, look.range(5, 9), look.range(8, 14));
    }

    private void circle(double radius, double width) {
        int steps = (int) (radius * Mth.TWO_PI / 3.0);
        for (int i = 0; i < steps; i++) {
            double a = Mth.TWO_PI * i / steps;
            double b = Mth.TWO_PI * (i + 1) / steps;
            k.path(plan.x() + Math.cos(a) * radius, plan.z() + Math.sin(a) * radius, plan.x() + Math.cos(b) * radius,
                    plan.z() + Math.sin(b) * radius, width, 0.0, s.path());
        }
    }

    private void cityWall(double radius, int height, int corners) {
        double offset = r.next();
        for (int i = 0; i < corners; i++) {
            double a = Mth.TWO_PI * (i + offset) / corners;
            double b = Mth.TWO_PI * (i + 1 + offset) / corners;
            double x1 = plan.x() + Math.cos(a) * radius;
            double z1 = plan.z() + Math.sin(a) * radius;
            double x2 = plan.x() + Math.cos(b) * radius;
            double z2 = plan.z() + Math.sin(b) * radius;
            if (s.ruin() > 0.0 && r.next() < s.ruin() * 0.5) continue;
            // Leave a gate in the middle of every other stretch.
            double gate = i % 2 == 0 ? 0.42 : 0.5;
            k.rampart(x1, z1, Mth.lerp(gate, x1, x2), Mth.lerp(gate, z1, z2), base, height, 1.0);
            k.rampart(Mth.lerp(1.0 - gate, x1, x2), Mth.lerp(1.0 - gate, z1, z2), x2, z2, base, height, 1.0);
        }
    }

    /** Something to look at in the middle of a square. */
    private void monument(int x, int y, int z, int kind, double size) {
        switch (kind) {
            case 0 -> obelisk(x, y + 1, z, (int) (12 * size), 1.6);
            case 1 -> {
                k.platform(Shape.ROUND, x, y + 1, z, 4.5, 0.0, Blocks.WATER.defaultBlockState(), Kit.trim(s.main()));
                k.platform(Shape.ROUND, x, y, z, 4.5, 0.0, s.floor(), s.floor());
                c.limb(x, y + 1, z, x, y + 5 * size, z, 0.5, 0.5, s.main().pillar().defaultBlockState());
                c.set(x, y + (int) (5 * size) + 1, z, s.glow());
            }
            case 2 -> {
                // A figure of whoever built this.
                double h = 11 * size;
                BlockState stone = s.second().wall().getFirst().defaultBlockState();
                int limbs = 1 + s.variant() % 3;
                k.platform(Shape.SQUARE, x, y + 1, z, 3.5, 0.0, Kit.trim(s.main()), Kit.trim(s.main()));
                for (int side = -1; side <= 1; side += 2) {
                    c.limb(x + side * 1.6, y + 1, z, x + side * 1.0, y + h * 0.45, z, 0.9, 0.9, stone);
                    for (int i = 0; i < limbs; i++) {
                        double a = r.range(-0.6, 1.1);
                        c.limb(x + side * 1.6, y + h * (0.72 - i * 0.1), z, x + side * (1.6 + Math.cos(a) * h * 0.32),
                                y + h * (0.72 - i * 0.1) + Math.sin(a) * h * 0.32, z + r.range(-1.5, 1.5), 0.7, 0.5, stone);
                    }
                }
                c.ellipsoid(x, y + h * 0.6, z, 2.0, h * 0.2, 1.5, 0.0, r, stone);
                c.ellipsoid(x, y + h * 0.9, z, 1.4 + s.variant() % 2, 1.7, 1.5, 0.0, r, stone);
                c.set(x - 1, y + (int) (h * 0.92), z + 1, s.glow());
                c.set(x + 1, y + (int) (h * 0.92), z + 1, s.glow());
            }
            default -> {
                double lift = 9 * size;
                k.platform(s.shape(), x, y + 1, z, 3.0, 0.4, Kit.trim(s.second()), Kit.trim(s.main()));
                c.ellipsoid(x, y + lift, z, 2.8, 2.8, 2.8, 0.0, r, s.glass());
                c.ellipsoid(x, y + lift, z, 1.5, 1.5, 1.5, 0.0, r, s.glow());
                for (int i = 0; i < 3; i++) {
                    double a = Mth.TWO_PI * i / 3.0;
                    c.limb(x + Math.cos(a) * 3.0, y + 1, z + Math.sin(a) * 3.0, x + Math.cos(a) * 3.4, y + lift + 2, z + Math.sin(a) * 3.4, 0.5, 0.5, s.main().pillar().defaultBlockState());
                }
            }
        }
    }

    private void obelisk(int x, int y, int z, int height, double width) {
        k.shell(new Body(s.shape() == Shape.CROSS ? Shape.SQUARE : s.shape(), x, y, z, height, width + 0.6, 1.0, 0.0, 0.0, t -> t > 0.88 ? (1.0 - t) * 6.0 + 0.1 : 1.0 - t * 0.35),
                (bx, by, bz, h, along) -> h % 5 == 3 ? Kit.trim(s.second()) : k.wall(bx, by, bz), false);
        c.set(x, y + height, z, s.glow());
    }

    private void grove(double x, double z, double radius) {
        if (flora.species().isEmpty()) return;
        for (int i = 0, n = r.range(1, 3); i < n; i++) {
            int tx = Mth.floor(x + r.range(-radius, radius));
            int tz = Mth.floor(z + r.range(-radius, radius));
            PlanetFlora.grow(r.pick(flora.species()), new BlockPos(tx, c.ground(tx, tz), tz), c, r);
        }
    }

    private void villagers(int count, double radius) {
        for (int i = 0; i < count; i++) {
            for (int attempt = 0; attempt < 12; attempt++) {
                double a = r.range(0.0, Mth.TWO_PI);
                double d = radius * Math.sqrt(r.next());
                int x = Mth.floor(plan.x() + Math.cos(a) * d);
                int z = Mth.floor(plan.z() + Math.sin(a) * d);
                int y = c.ground(x, z);
                if (y < PlanetTerrain.SEA_LEVEL || c.solid(x, y + 1, z) || c.solid(x, y + 2, z)) continue;
                c.mob(x, y + 1, z, r.chance(0.06) ? EntityType.IRON_GOLEM : EntityType.VILLAGER);
                break;
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------- village

    private void village() {
        PlanetRandom look = new PlanetRandom(s.seed());
        int form = look.nextInt(7);
        double gap = look.range(13.0, 18.0);
        boolean stilts = plan.marine() || look.chance(0.25);
        int lift = plan.marine() ? 0 : stilts ? look.range(3, 7) : 0;
        List<double[]> houses = new ArrayList<>();
        int wanted = (int) (plan.radius() * plan.radius() / 190.0);
        for (int i = 0; i < wanted * 12 && houses.size() < wanted; i++) {
            double a = r.range(0.0, Mth.TWO_PI);
            double d = r.range(12.0, plan.radius() - 7.0);
            double x = Math.cos(a) * d;
            double z = Math.sin(a) * d;
            if (houses.stream().allMatch(h -> Math.hypot(h[0] - x, h[1] - z) > gap)) houses.add(new double[]{x, z});
        }
        for (double[] house : houses) {
            if (!plan.marine()) k.path(plan.x(), plan.z(), plan.x() + house[0], plan.z() + house[1], 1.1, 4.0, s.path());
        }
        for (double[] house : houses) {
            double x = plan.x() + house[0];
            double z = plan.z() + house[1];
            int y = plan.marine() ? base : c.ground(Mth.floor(x), Mth.floor(z)) + lift;
            double towards = Math.atan2(-house[1], -house[0]);
            if (plan.marine()) bridge(plan.x(), plan.z(), x, z, base);
            hut(form, x, y, z, towards, look, stilts, lift);
        }
        int y = plan.marine() ? base : c.ground(plan.x(), plan.z());
        k.platform(s.shape(), plan.x(), y, plan.z(), 6.0, 0.0, s.floor(), Kit.trim(s.second()));
        monument(plan.x(), y, plan.z(), look.nextInt(4), 0.65);
        if (!plan.marine()) {
            for (int i = 0, n = s.life() ? r.range(2, 5) : 0; i < n; i++) field(look);
            for (int i = 0; i < 9; i++) {
                double[] house = r.pick(houses.isEmpty() ? List.of(new double[]{8.0, 8.0}) : houses);
                k.lamp(Mth.floor(plan.x() + house[0] * 0.6 + r.range(-3.0, 3.0)), Mth.floor(plan.z() + house[1] * 0.6 + r.range(-3.0, 3.0)), 2);
            }
        }
        if (s.living()) {
            for (double[] house : houses) {
                int hx = Mth.floor(plan.x() + house[0]) + 1;
                int hz = Mth.floor(plan.z() + house[1]) - 1;
                int hy = plan.marine() ? base : c.ground(hx - 1, hz + 1) + lift;
                c.mob(hx, hy + 1, hz, EntityType.VILLAGER);
            }
            if (!plan.marine()) villagers(r.range(1, 4), plan.radius() * 0.5);
        }
    }

    private void bridge(double x1, double z1, double x2, double z2, int y) {
        double length = Math.hypot(x2 - x1, z2 - z1);
        for (double d = 0.0; d <= length; d += 0.5) {
            int x = Mth.floor(Mth.lerp(d / length, x1, x2));
            int z = Mth.floor(Mth.lerp(d / length, z1, z2));
            for (int ox = -1; ox <= 1; ox++) {
                for (int oz = -1; oz <= 1; oz++) {
                    if (!c.solid(x + ox, y, z + oz)) c.set(x + ox, y, z + oz, s.floor());
                }
            }
            if ((int) d % 7 == 0) c.footing(x, y - 1, z, s.main().pillar().defaultBlockState());
        }
    }

    /** One home in the village's own form: the form is the same for the whole village, its size is not. */
    private void hut(int form, double x, int y, double z, double door, PlanetRandom look, boolean stilts, int lift) {
        double size = r.range(3.6, 5.6) * Math.min(1.25, s.grandeur());
        Shape shape = form == 5 ? Shape.SQUARE : s.shape() == Shape.STAR || s.shape() == Shape.CROSS ? Shape.OCTAGON : s.shape();
        int height = (int) (size * 1.1) + 2;
        double angle = Math.round(door / 0.7854) * 0.7854;
        Kit kit = k.with(s.varied(r));
        Body body = switch (form) {
            // A drum with a roof.
            case 0, 5 -> new Body(shape, x, y, z, 5, size, form == 5 ? r.range(1.0, 1.5) : 1.0, angle, 0.0, t -> 1.0);
            // A pod, widest in the middle.
            case 1 -> new Body(Shape.ROUND, x, y, z, height + 3, size * 1.15, 1.0, angle, 0.0, t -> Math.sqrt(Math.max(0.0, 1.0 - Mth.square(t * 1.75 - 0.75) * 0.98)));
            // A mushroom: a stem and, below, its cap.
            case 2 -> new Body(Shape.ROUND, x, y, z, 6, size * 0.8, 1.0, angle, 0.0, t -> 1.0 - 0.25 * t);
            // A tent.
            case 3 -> new Body(shape, x, y, z, height + 4, size * 1.25, 1.0, angle, 0.0, t -> 1.0 - t * 0.96);
            // A burrow under a mound.
            case 4 -> new Body(Shape.ROUND, x, y, z, Math.max(4, (int) size), size * 1.2, 1.0, angle, 0.0, t -> Math.sqrt(1.0 - t * t * 0.99));
            // A hive.
            default -> new Body(shape, x, y, z, height + 6, size * 1.1, 1.0, angle, s.twist(), t -> (1.0 - Math.pow(t, 3.0)) * (0.88 + 0.12 * Math.cos(t * 22.0)) + 0.04);
        };
        kit.shell(body, form == 0 || form == 5 ? kit.walls(0.7) : form == 4 && s.life() ? (bx, by, bz, h, along) -> h == 0 ? kit.wall(bx, by, bz) : Blocks.MOSS_BLOCK.defaultBlockState()
                : (bx, by, bz, h, along) -> h == 3 && Math.floorMod((int) Math.floor(along), 5) == 0 ? s.glass() : h % 4 == 2 ? kit.second(bx, by, bz) : kit.wall(bx, by, bz), false);
        if (form == 0 || form == 5) kit.roof(body, s.roofShape());
        if (form == 2) {
            double cap = size * 1.7;
            kit.shell(new Body(Shape.ROUND, x, y + 6, z, (int) (cap * 0.7) + 1, cap, 1.0, 0.0, 0.0, t -> Math.sqrt(1.0 - t * t * 0.98)),
                    (bx, by, bz, h, along) -> PlanetRandom.unit(PlanetRandom.hash(s.seed(), bx >> 1, by >> 1, bz >> 1)) < 0.12 ? s.glow() : s.wall(s.roof(), bx, by, bz), false);
        }
        if (stilts && lift > 0) {
            // Only the legs reach the ground.
            for (int bx = Mth.floor(x - size * 2); bx <= x + size * 2; bx++) {
                for (int bz = Mth.floor(z - size * 2); bz <= z + size * 2; bz++) c.unfoot(bx, bz);
            }
            for (int i = 0; i < 4; i++) {
                double a = angle + Mth.HALF_PI * i + 0.785;
                c.footing(Mth.floor(x + Math.cos(a) * size * 0.7), y - 1, Mth.floor(z + Math.sin(a) * size * 0.7), s.main().pillar().defaultBlockState());
            }
            int lx = Mth.floor(x + Math.cos(door) * (body.radius() + 1.5) + 0.5);
            int lz = Mth.floor(z + Math.sin(door) * (body.radius() + 1.5) + 0.5);
            kit.door(body, door, 2);
            for (int h = c.ground(lx, lz) + 1; h <= y; h++) {
                c.set(lx, h, lz, s.main().pillar().defaultBlockState());
                c.set(lx, h, lz + 1, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
            }
        } else {
            kit.door(body, door, 2);
        }
        kit.furnish(body, 1);
        int bx = Mth.floor(x) - 1;
        int bz = Mth.floor(z);
        if (s.living() && body.inside(bx, 1, bz + 1) && !c.solid(bx, y + 1, bz) && !c.solid(bx, y + 1, bz + 1)) {
            BlockState bed = Blocks.CYAN_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.SOUTH);
            c.set(bx, y + 1, bz, bed);
            c.set(bx, y + 1, bz + 1, bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        }
        if (s.ruin() > 0.1) kit.decay(body, 14, s.ruin() * r.range(0.4, 1.0));
    }

    private void field(PlanetRandom look) {
        for (int attempt = 0; attempt < 14; attempt++) {
            double a = r.range(0.0, Mth.TWO_PI);
            double d = r.range(14.0, plan.radius());
            int x = Mth.floor(plan.x() + Math.cos(a) * d);
            int z = Mth.floor(plan.z() + Math.sin(a) * d);
            int w = r.range(3, 5);
            int y = c.ground(x, z);
            boolean free = y >= PlanetTerrain.SEA_LEVEL;
            for (int dx = -w; dx <= w && free; dx++) {
                for (int dz = -w; dz <= w && free; dz++) free = !c.taken(x + dx, z + dz) && Math.abs(c.ground(x + dx, z + dz) - y) <= 1;
            }
            if (!free) continue;
            BlockState crop = (switch (s.variant() % 4) {
                case 0 -> Blocks.WHEAT;
                case 1 -> Blocks.CARROTS;
                case 2 -> Blocks.BEETROOTS;
                default -> Blocks.POTATOES;
            }).defaultBlockState();
            for (int dx = -w; dx <= w; dx++) {
                for (int dz = -w; dz <= w; dz++) {
                    boolean edge = Math.abs(dx) == w || Math.abs(dz) == w;
                    boolean water = dx == 0;
                    c.set(x + dx, y, z + dz, edge ? s.second().wall().getFirst().defaultBlockState()
                            : water ? Blocks.WATER.defaultBlockState() : Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
                    c.footing(x + dx, y - 1, z + dz, Blocks.DIRT.defaultBlockState());
                    if (!edge && !water && s.living() && r.chance(0.85)) {
                        c.set(x + dx, y + 1, z + dz, crop.setValue(((CropBlock) crop.getBlock()) == Blocks.BEETROOTS ? net.minecraft.world.level.block.BeetrootBlock.AGE : CropBlock.AGE, r.range(1, 3)));
                    } else {
                        c.set(x + dx, y + 1, z + dz, Canvas.AIR);
                    }
                }
            }
            return;
        }
    }

    // -------------------------------------------------------------------------------------------------------- castle

    private void castle() {
        PlanetRandom look = new PlanetRandom(s.seed());
        int corners = look.range(4, 7);
        double radius = plan.radius() * 0.72;
        double turn = r.range(0.0, Mth.TWO_PI);
        int height = (int) (look.range(7, 12) * s.grandeur());
        Shape towers = look.pick(Shape.ROUND, Shape.ROUND, Shape.OCTAGON, Shape.SQUARE, Shape.HEXAGON);
        double thick = look.range(1.0, 2.0);
        double[] px = new double[corners];
        double[] pz = new double[corners];
        for (int i = 0; i < corners; i++) {
            double a = turn + Mth.TWO_PI * i / corners;
            double d = radius * r.range(0.86, 1.08);
            px[i] = plan.x() + Math.cos(a) * d;
            pz[i] = plan.z() + Math.sin(a) * d;
        }
        for (int i = 0; i < corners; i++) {
            int j = (i + 1) % corners;
            k.rampart(px[i], pz[i], px[j], pz[j], base, height, thick);
        }
        for (int i = 0; i < corners; i++) {
            double tr = look.range(3.6, 5.6) * Math.min(1.2, s.grandeur());
            int storeys = Math.max(2, (int) Math.ceil((height + r.range(4, 12)) / (double) s.storey()));
            k.building(towers, px[i], base, pz[i], storeys, tr, 1.0, turn, 0.0, t -> t > 0.86 ? 1.12 : 1.0, 0.4, s.roofShape(),
                    Math.atan2(plan.z() - pz[i], plan.x() - px[i]));
        }
        // The gate, in the middle of the first wall.
        double gx = (px[0] + px[1]) / 2.0;
        double gz = (pz[0] + pz[1]) / 2.0;
        double out = Math.atan2(gz - plan.z(), gx - plan.x());
        for (int side = -1; side <= 1; side += 2) {
            double tx = gx - Math.sin(out) * side * 5.5;
            double tz = gz + Math.cos(out) * side * 5.5;
            Body tower = new Body(towers, tx, base, tz, height + 6, 3.4, 1.0, turn, 0.0, t -> 1.0);
            k.shell(tower, k.walls(0.3), true);
            k.roof(tower, s.roofShape());
        }
        for (double d = -5.0; d <= 7.0; d += 0.5) {
            for (double w = -2.0; w <= 2.0; w += 0.5) {
                int x = Mth.floor(gx + Math.cos(out) * d - Math.sin(out) * w + 0.5);
                int z = Mth.floor(gz + Math.sin(out) * d + Math.cos(out) * w + 0.5);
                for (int h = 1; h <= 5; h++) {
                    if (h == 5 && Math.abs(w) > 1.2) continue;
                    if (Math.hypot(x - gx, z - gz) < 8.0 && c.solid(x, base + h, z)) c.set(x, base + h, z, Canvas.AIR);
                }
                c.set(x, base, z, s.path().isAir() ? s.floor() : s.path());
                if (d > 3.0) c.footing(x, base - 1, z, s.floor());
            }
        }
        ramp(gx, gz, out);
        k.path(gx, gz, plan.x(), plan.z(), 1.6, 1.0, s.path());
        // The keep: a great tower with smaller ones leaning on it.
        double keep = radius * look.range(0.28, 0.4);
        int storeys = (int) Math.round(look.range(4.0, 7.0) * s.grandeur()) + 1;
        Shape keepShape = look.pick(Shape.SQUARE, Shape.OCTAGON, Shape.ROUND, Shape.CROSS, s.shape());
        int turrets = look.range(2, 5);
        for (int i = 0; i < turrets; i++) {
            double a = out + Mth.PI + Mth.TWO_PI * (i + 0.5) / turrets;
            double tr = keep * r.range(0.32, 0.5);
            int th = Math.max(2, (int) (storeys * r.range(0.7, 1.5)));
            k.building(towers, plan.x() + Math.cos(a) * keep, base, plan.z() + Math.sin(a) * keep, th, Math.max(2.6, tr), 1.0, turn, 0.0, t -> 1.0, 0.4,
                    look.chance(0.6) ? Style.Roof.SPIRE : s.roofShape(), a);
        }
        k.building(keepShape, plan.x(), base, plan.z(), storeys, keep, 1.0, turn, 0.0, t -> 1.0 - 0.12 * Math.floor(t * 2.99) / 2.0, 0.7, s.roofShape(), out);
        k.chest(plan.x() + 2, base + 1, plan.z() + 2);
        // The yard.
        for (int i = 0, n = r.range(3, 6); i < n; i++) {
            double a = out + 1.0 + (Mth.TWO_PI - 2.0) * (i + 0.5) / n;
            double d = (radius + keep) * 0.55;
            double x = plan.x() + Math.cos(a) * d;
            double z = plan.z() + Math.sin(a) * d;
            if (r.chance(0.65)) k.building(Shape.SQUARE, x, base, z, 1, r.range(2.8, 4.0), 1.3, a, 0.0, t -> 1.0, 0.6, Style.Roof.CONE, a + Mth.PI);
            else if (s.life()) grove(x, z, 2.0);
        }
        if (s.living()) villagers(r.range(6, 12), radius * 0.8);
        else for (int i = 0; i < 3; i++) c.mob(plan.x() + r.range(-12, 12), base + 1, plan.z() + r.range(-12, 12), s.life() ? EntityType.VINDICATOR : s.guard());
    }

    /** A sloping road from a gate down (or up) to the land outside. */
    private void ramp(double gx, double gz, double out) {
        int y = base;
        for (double d = 7.0; d < 60.0; d += 0.5) {
            double cx = gx + Math.cos(out) * d;
            double cz = gz + Math.sin(out) * d;
            int ground = c.ground(Mth.floor(cx), Mth.floor(cz));
            if ((int) (d * 2) % 4 == 0) y += Integer.signum(ground - y);
            for (double w = -2.0; w <= 2.0; w += 0.5) {
                int x = Mth.floor(cx - Math.sin(out) * w + 0.5);
                int z = Mth.floor(cz + Math.cos(out) * w + 0.5);
                c.set(x, y, z, s.path());
                c.footing(x, y - 1, z, s.main().wall().getFirst().defaultBlockState());
                for (int h = 1; h <= 4; h++) c.set(x, y + h, z, Canvas.AIR);
            }
            if (y == ground && d > 12.0) return;
        }
    }

    // ------------------------------------------------------------------------------------------------------- outpost

    private void outpost() {
        PlanetRandom look = new PlanetRandom(s.seed());
        int modules = r.range(4, 7);
        double ring = plan.radius() * 0.55;
        double turn = r.range(0.0, Mth.TWO_PI);
        boolean domed = look.chance(0.4);
        DoubleUnaryOperator hull = domed ? t -> Math.sqrt(1.0 - t * t * 0.9) : t -> t > 0.8 ? 1.0 - (t - 0.8) * 1.6 : 1.0;
        for (int i = 0; i < modules; i++) {
            double a = turn + Mth.TWO_PI * i / modules;
            double x = plan.x() + Math.cos(a) * ring;
            double z = plan.z() + Math.sin(a) * ring;
            switch (i == 0 ? 0 : i == 1 ? 1 : r.range(2, 6)) {
                case 0 -> mine(x, z, look);
                case 1 -> pad(x, z);
                case 2 -> tanks(x, z, a);
                case 3 -> mast(Mth.floor(x), Mth.floor(z));
                default -> {
                    corridor(plan.x(), plan.z(), x, z);
                    Body module = new Body(s.shape(), x, base, z, r.range(5, 7), r.range(4.5, 6.5), look.chance(0.5) ? 1.4 : 1.0, a, 0.0, hull);
                    k.shell(module, hull(), false);
                    k.furnish(module, 1);
                    k.chest(Mth.floor(x), base + 1, Mth.floor(z));
                    corridorOpening(module, a + Mth.PI);
                    k.decay(module, 2, s.ruin() * r.range(0.3, 1.2));
                }
            }
        }
        Body hub = new Body(s.shape(), plan.x(), base, plan.z(), 8, 7.5, 1.0, turn, 0.0, hull);
        k.shell(hub, hull(), false);
        k.furnish(hub, 1);
        k.door(hub, turn + Mth.TWO_PI * 0.5 / modules, 3);
        for (int i = 2; i < modules; i++) corridorOpening(hub, turn + Mth.TWO_PI * i / modules);
        k.decay(hub, 2, s.ruin() * 0.6);
        for (int i = 0, n = r.range(2, 5); i < n; i++) {
            int x = plan.x() + r.range(-12, 12) * 2;
            int z = plan.z() + r.range(-12, 12) * 2;
            if (!c.taken(x, z)) {
                c.set(x, base + 1, z, r.pick(s.second().wall()).defaultBlockState());
                if (r.chance(0.5)) k.chest(x, base + 2, z);
            }
        }
    }

    /** Hull plates with a window band and lights. */
    private Kit.Skin hull() {
        return (x, y, z, h, along) -> {
            int step = Math.floorMod((int) Math.floor(along + 0.5), 5);
            if (h == 3 && step != 0) return r.next() < s.ruin() * 0.5 ? Canvas.AIR : s.glass();
            if (h == 1 && step == 0) return s.glow();
            return step == 0 || h == 0 ? k.second(x, y, z) : k.wall(x, y, z);
        };
    }

    private void corridor(double x1, double z1, double x2, double z2) {
        double length = Math.hypot(x2 - x1, z2 - z1);
        double dx = (x2 - x1) / length;
        double dz = (z2 - z1) / length;
        for (double d = 0.0; d <= length; d += 0.4) {
            for (double w = -2.0; w <= 2.0; w += 0.5) {
                int x = Mth.floor(x1 + dx * d - dz * w + 0.5);
                int z = Mth.floor(z1 + dz * d + dx * w + 0.5);
                boolean side = Math.abs(w) > 1.6;
                boolean rib = (int) d % 6 == 0;
                for (int h = 0; h <= 4; h++) {
                    if (c.get(x, base + h, z) != null && c.get(x, base + h, z).isAir()) continue;
                    c.set(x, base + h, z, h == 0 ? s.floor() : h == 4 ? rib ? s.glow() : k.second(x, base + h, z)
                            : side ? rib || h != 2 ? k.wall(x, base + h, z) : s.glass() : Canvas.AIR);
                }
                c.footing(x, base - 1, z, s.main().wall().getFirst().defaultBlockState());
            }
        }
    }

    private void corridorOpening(Body b, double angle) {
        for (double d = b.radius() * 0.5; d < b.radius() * b.stretch() * 1.3 + 2.0; d += 0.4) {
            for (double w = -1.0; w <= 1.0; w += 0.5) {
                int x = Mth.floor(b.x() + Math.cos(angle) * d - Math.sin(angle) * w + 0.5);
                int z = Mth.floor(b.z() + Math.sin(angle) * d + Math.cos(angle) * w + 0.5);
                for (int h = 1; h <= 3; h++) if (c.solid(x, b.y() + h, z)) c.set(x, b.y() + h, z, Canvas.AIR);
            }
        }
    }

    /** A drill tower over a shaft with galleries. */
    private void mine(double cx, double cz, PlanetRandom look) {
        int x = Mth.floor(cx);
        int z = Mth.floor(cz);
        int height = r.range(14, 24);
        BlockState beam = s.second().pillar().defaultBlockState();
        k.platform(Shape.SQUARE, x, base, z, 6.0, 0.0, s.floor(), Kit.trim(s.second()));
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                c.limb(x + sx * 5, base, z + sz * 5, x + sx * 1.4, base + height, z + sz * 1.4, 0.5, 0.5, beam);
            }
        }
        for (int h = 5; h < height; h += 5) {
            int w = (int) Math.round(5 - 3.6 * h / height);
            for (int i = -w; i <= w; i++) {
                for (int[] at : new int[][]{{i, w}, {i, -w}, {w, i}, {-w, i}}) c.set(x + at[0], base + h, z + at[1], s.second().fence().defaultBlockState());
            }
        }
        k.platform(Shape.SQUARE, x, base + height, z, 2.4, 0.0, k.wall(x, base, z), Kit.trim(s.main()));
        for (int ox = -3; ox <= 3; ox++) for (int oz = -3; oz <= 3; oz++) c.unfoot(x + ox, z + oz);
        int depth = r.range(35, 75);
        int bottom = Math.max(PlanetTerrain.MIN_Y + 8, base - depth);
        for (int y = base + 3; y >= bottom; y--) {
            for (int ox = -2; ox <= 2; ox++) {
                for (int oz = -2; oz <= 2; oz++) {
                    boolean edge = Math.abs(ox) == 2 || Math.abs(oz) == 2;
                    if (edge && y <= base) c.set(x + ox, y, z + oz, y % 6 == 0 ? s.glow() : k.wall(x + ox, y, z + oz));
                    else if (!edge) c.set(x + ox, y, z + oz, y == bottom ? s.floor() : Canvas.AIR);
                }
            }
            if (y <= base && y > bottom) c.set(x, y, z - 1, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
        }
        // The drill string hangs in the shaft.
        c.limb(x + 1, base + height, z + 1, x + 1, base - depth * 0.3, z + 1, 0.5, 0.5, s.main().pillar().defaultBlockState());
        for (int level = 0, n = r.range(2, 4); level < n; level++) {
            int y = bottom + level * 14;
            if (y > base - 14) break;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (r.chance(0.35)) continue;
                int length = r.range(12, 26);
                for (int d = 2; d <= length; d++) {
                    int tx = x + side.getStepX() * d;
                    int tz = z + side.getStepZ() * d;
                    for (int w = -1; w <= 1; w++) {
                        int gx = tx + side.getClockWise().getStepX() * w;
                        int gz = tz + side.getClockWise().getStepZ() * w;
                        c.set(gx, y, gz, s.floor());
                        for (int h = 1; h <= 3; h++) c.set(gx, y + h, gz, d % 6 == 0 && (h == 3 || w != 0) ? h == 3 && w == 0 ? s.glow() : beam : Canvas.AIR);
                    }
                }
                int ex = x + side.getStepX() * (length - 1);
                int ez = z + side.getStepZ() * (length - 1);
                if (r.chance(0.6)) k.chest(ex, y + 1, ez);
                else if (s.ruin() > 0.1) c.spawner(ex, y + 1, ez, s.guard());
            }
        }
    }

    private void pad(double x, double z) {
        double radius = r.range(7.0, 10.0);
        k.platform(Shape.OCTAGON, x, base, z, radius, 0.0, s.floor(), Kit.trim(s.second()));
        for (int i = 0; i < 8; i++) {
            double a = Mth.TWO_PI * i / 8.0;
            c.set(Mth.floor(x + Math.cos(a) * (radius - 1.5)), base, Mth.floor(z + Math.sin(a) * (radius - 1.5)), s.glow());
        }
        for (int i = -3; i <= 3; i++) {
            c.set(Mth.floor(x) - 2, base, Mth.floor(z) + i, s.banner());
            c.set(Mth.floor(x) + 2, base, Mth.floor(z) + i, s.banner());
            if (Math.abs(i) < 2) c.set(Mth.floor(x) + i, base, Mth.floor(z), s.banner());
        }
    }

    private void tanks(double x, double z, double angle) {
        for (int i = -1; i <= 1; i++) {
            double tx = x - Math.sin(angle) * i * 6.5;
            double tz = z + Math.cos(angle) * i * 6.5;
            Body tank = new Body(Shape.ROUND, tx, base, tz, r.range(6, 11), 2.8, 1.0, 0.0, 0.0, t -> t > 0.8 ? Math.sqrt(1.0 - Mth.square((t - 0.8) * 4.6)) : 1.0);
            k.shell(tank, (bx, by, bz, h, along) -> h % 4 == 1 ? s.banner() : k.wall(bx, by, bz), false);
            k.decay(tank, 1, s.ruin() * r.range(0.0, 1.0));
        }
    }

    /** An aerial with a dish. */
    private void mast(int x, int z) {
        int height = r.range(12, 26);
        k.platform(Shape.SQUARE, x, base, z, 2.5, 0.0, s.floor(), s.floor());
        for (int h = 1; h <= height; h++) c.set(x, base + h, z, h % 5 == 0 ? Kit.trim(s.main()) : s.second().fence().defaultBlockState());
        c.set(x, base + height + 1, z, s.glow());
        double a = r.range(0.0, Mth.TWO_PI);
        double size = r.range(3.0, 5.5);
        double y = base + height * 0.6;
        for (int dx = -8; dx <= 8; dx++) {
            for (int dy = -8; dy <= 8; dy++) {
                for (int dz = -8; dz <= 8; dz++) {
                    double along = dx * Math.cos(a) * 0.8 + dz * Math.sin(a) * 0.8 + dy * 0.6;
                    double across = Math.sqrt(Math.max(0.0, dx * dx + dy * dy + dz * dz - along * along));
                    if (across <= size && Math.abs(along - 1.0 - across * across / size / 2.2) < 0.55) c.set(x + dx, (int) y + dy, z + dz, k.wall(x + dx, dy, z + dz));
                }
            }
        }
    }

    // --------------------------------------------------------------------------------------------------------- wreck

    private void wreck() {
        PlanetRandom look = new PlanetRandom(s.seed());
        double heading = plan.angle();
        double pitch = r.range(0.08, 0.35);
        int length = (int) (r.range(38, 74) * Math.min(1.2, s.grandeur()));
        double width = length * look.range(0.11, 0.17);
        double flat = look.range(0.5, 0.95);
        int hullForm = look.nextInt(3);
        double breakAt = r.range(-0.2, 0.25);
        double gap = r.range(3.0, 9.0);
        double cos = Math.cos(heading);
        double sin = Math.sin(heading);
        int ox = plan.x();
        int oz = plan.z();
        double oy = base + width * flat * 0.45;
        int reach = length / 2 + (int) (width * 3.0) + 8;
        double roll = r.range(-0.35, 0.35);
        boolean wings = look.chance(0.7);
        double sweep = look.range(0.4, 1.3);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double along0 = dx * cos + dz * sin;
                double side0 = -dx * sin + dz * cos;
                if (Math.abs(along0) > length / 2.0 + gap + 2.0) continue;
                for (int dy = -14; dy <= 34; dy++) {
                    boolean stern = along0 < breakAt * length;
                    // The two halves lie apart, each at its own angle.
                    double tilt = stern ? -pitch * 0.4 : pitch;
                    double shift = stern ? -gap / 2.0 : gap / 2.0;
                    double along = along0 - shift;
                    double up = dy - along * Math.sin(tilt) * (stern ? 1.0 : 0.6) + (stern ? 0.0 : 1.5);
                    double side = side0 * Math.cos(roll) + up * Math.sin(roll);
                    up = up * Math.cos(roll) - side0 * Math.sin(roll);
                    double t = along / length + 0.5;
                    if (t < 0.0 || t > 1.0) continue;
                    double body = width * switch (hullForm) {
                        case 0 -> Math.pow(Math.sin(Math.PI * Math.min(1.0, 0.12 + t * 0.88)), 0.55);
                        case 1 -> t > 0.75 ? Math.max(0.12, (1.0 - t) * 4.0) : 1.0;
                        default -> 1.0 - 0.75 * t;
                    };
                    double hull = hullForm == 2 ? Math.max(Math.abs(side) / 1.25, Math.abs(up) / flat + Math.abs(side) * 0.35)
                            : Math.sqrt(side * side + up * up / flat / flat);
                    double jag = 1.6 * Math.sin(side0 * 1.3 + dy * 0.9) + 1.2 * Math.cos(dy * 1.7);
                    boolean torn = Math.abs(along0 - breakAt * length) < gap / 2.0 + jag;
                    int x = ox + dx;
                    int y = Mth.floor(oy) + dy;
                    int z = oz + dz;
                    if (hull <= body && !torn) {
                        boolean shell = hull > body - 1.25 || t < 0.03 || t > 0.985;
                        boolean deck = Math.abs(up + body * flat * 0.35) < 0.55;
                        boolean bulkhead = (int) Math.floor(along + 500.0) % 14 == 0 && (Math.abs(side) > 1.5 || up > body * flat * 0.35);
                        if (shell) {
                            boolean band = Math.abs(up - body * flat * 0.25) < 0.7;
                            c.set(x, y, z, t < 0.03 ? s.glow() : band && (int) Math.floor(along + 500.0) % 4 < 2 ? s.glass()
                                    : Math.abs(up) < 0.7 ? s.banner() : k.wall(x, y, z));
                        } else {
                            c.set(x, y, z, deck ? s.floor() : bulkhead ? k.second(x, y, z) : Canvas.AIR);
                        }
                    } else if (wings && !torn && Math.abs(up) < 0.8 && t > 0.08 && t < 0.55 && Math.abs(side) < width * 2.6 * (1.0 - Math.abs(t - 0.25) * sweep * 1.4)
                            && Math.abs(side) > body * 0.7 && !(side > 0.0 == (s.variant() % 2 == 0) && Math.abs(side) > width * 1.5)) {
                        c.set(x, y, z, Math.abs(side) > width * 2.3 ? s.glow() : k.second(x, y, z));
                    }
                }
            }
        }
        // Cargo and whoever moved in since.
        int found = 0;
        for (int i = 0; i < 400 && found < 7; i++) {
            int x = ox + (int) (cos * r.range(-0.4, 0.4) * length) + r.range(-3, 3);
            int z = oz + (int) (sin * r.range(-0.4, 0.4) * length) + r.range(-3, 3);
            int y = Mth.floor(oy) + r.range(-6, 14);
            if (c.get(x, y, z) == null || c.solid(x, y, z) || !c.solid(x, y - 1, z)) continue;
            if (++found == 4) c.spawner(x, y, z, s.guard());
            else k.chest(x, y, z);
        }
        for (int i = 0, n = r.range(16, 34); i < n; i++) {
            double a = r.range(0.0, Mth.TWO_PI);
            double d = r.range(10.0, plan.radius());
            int x = Mth.floor(ox + Math.cos(a) * d);
            int z = Mth.floor(oz + Math.sin(a) * d);
            int y = c.ground(x, z);
            if (c.taken(x, z)) continue;
            c.ellipsoid(x, y + r.range(0.0, 1.0), z, r.range(0.6, 2.4), r.range(0.5, 1.4), r.range(0.6, 2.4), 0.5, r, r.chance(0.6) ? k.wall(x, y, z) : k.second(x, y, z));
        }
    }

    // -------------------------------------------------------------------------------------------------------- temple

    private void temple() {
        PlanetRandom look = new PlanetRandom(s.seed());
        Shape shape = look.pick(Shape.SQUARE, Shape.SQUARE, Shape.OCTAGON, Shape.HEXAGON, Shape.DIAMOND, Shape.CROSS, Shape.TRIANGLE);
        double radius = plan.radius() * 0.72;
        double steep = look.range(0.55, 1.35);
        int height = (int) Math.min(85.0, radius * steep);
        int steps = look.pick(0, look.range(3, 6), look.range(6, 14));
        double summit = look.range(0.12, 0.3);
        double angle = Math.round(r.range(0.0, 8.0)) * 0.7854;
        double hold = steps == 0 ? 0.0 : (double) height / steps;
        DoubleUnaryOperator profile = steps == 0 ? t -> 1.0 - (1.0 - summit * 0.2) * t
                : t -> 1.0 - (1.0 - summit) * Math.floor(Math.min(0.9999, t) * steps) / steps;
        Body pyramid = new Body(shape, plan.x(), base, plan.z(), height, radius, 1.0, angle, look.chance(0.12) ? 0.8 : 0.0, profile);
        // Solid: only the rooms inside are hollow.
        int reach = (int) (radius * 1.5) + 1;
        for (int h = 0; h <= height; h++) {
            for (int x = plan.x() - reach; x <= plan.x() + reach; x++) {
                for (int z = plan.z() - reach; z <= plan.z() + reach; z++) {
                    if (!pyramid.inside(x, h, z)) continue;
                    double in = pyramid.radiusAt(h) - pyramid.reach(x, h, z);
                    boolean ledge = steps > 0 && (int) (h % hold) == (int) hold - 1;
                    if (in > 4.0 && h < height - 3) {
                        if (h == 0 || in < 5.0) c.set(x, base + h, z, k.wall(x, base + h, z));
                        else c.set(x, base + h, z, s.second().wall().getFirst().defaultBlockState());
                    } else {
                        c.set(x, base + h, z, ledge && in < 1.0 ? Kit.trim(s.second()) : k.wall(x, base + h, z));
                    }
                    if (h == 0) c.footing(x, base - 1, z, k.wall(x, base - 1, z));
                }
            }
        }
        // Stairs up one or more sides.
        int sides = look.pick(1, 2, 4);
        for (int i = 0; i < sides; i++) {
            double a = angle + Mth.TWO_PI * i / sides;
            for (int h = 0; h <= height; h++) {
                double at = pyramid.radius() * Mth.lerp((double) h / height, 1.0, profile.applyAsDouble(1.0)) + 1.5;
                for (double w = -2.5; w <= 2.5; w += 0.5) {
                    for (double d = at - 3.0; d <= at; d += 0.5) {
                        int x = Mth.floor(plan.x() + Math.cos(a) * d - Math.sin(a) * w + 0.5);
                        int z = Mth.floor(plan.z() + Math.sin(a) * d + Math.cos(a) * w + 0.5);
                        c.set(x, base + h, z, Math.abs(w) > 2.1 ? Kit.trim(s.main()) : k.second(x, base + h, z));
                        if (h == 0) c.footing(x, base - 1, z, k.wall(x, base - 1, z));
                        for (int up = 1; up <= 3; up++) if (Math.abs(w) <= 2.1) c.set(x, base + h + up, z, Canvas.AIR);
                    }
                }
            }
        }
        // The chamber and the passage to it.
        double room = Math.min(9.0, radius * 0.33);
        Body chamber = new Body(look.pick(Shape.values()), plan.x(), base, plan.z(), (int) Math.min(height * 0.45, 9.0), room, 1.0, angle, 0.0, t -> 1.0 - 0.3 * t * t);
        k.shell(chamber, (x, y, z, h, along) -> h == 3 ? Kit.trim(s.main()) : k.second(x, y, z), false);
        double entry = angle + Mth.PI / Math.max(1, sides) + (sides == 1 ? 0.0 : 0.0);
        for (double d = room * 0.6; d < radius * 1.6; d += 0.4) {
            for (double w = -1.0; w <= 1.0; w += 0.5) {
                int x = Mth.floor(plan.x() + Math.cos(entry) * d - Math.sin(entry) * w + 0.5);
                int z = Mth.floor(plan.z() + Math.sin(entry) * d + Math.cos(entry) * w + 0.5);
                for (int h = 1; h <= 3; h++) if (c.get(x, base + h, z) != null) c.set(x, base + h, z, Canvas.AIR);
                if ((int) d % 9 == 4 && w == 0.0 && c.solid(x, base + 4, z)) c.set(x, base + 4, z, s.glow());
            }
        }
        for (int i = 0; i < 4; i++) {
            double a = angle + 0.785 + Mth.HALF_PI * i;
            int x = Mth.floor(plan.x() + Math.cos(a) * room * 0.55);
            int z = Mth.floor(plan.z() + Math.sin(a) * room * 0.55);
            if (i < 3) k.chest(x, base + 1, z);
            for (int h = i < 3 ? 2 : 1; h < chamber.height(); h++) if (i == 3 || h > 3) c.set(x, base + h, z, s.main().pillar().defaultBlockState());
        }
        c.spawner(plan.x(), base + 1, plan.z(), s.guard());
        c.set(plan.x(), base + chamber.height(), plan.z(), s.glow());
        // On top: a shrine, or a light.
        double top = pyramid.radiusAt(height);
        if (top > 3.0) {
            Body shrine = new Body(shape == Shape.TRIANGLE ? Shape.HEXAGON : shape, plan.x(), base + height, plan.z(), 6, top * 0.75, 1.0, angle, 0.0, t -> 1.0);
            k.shell(shrine, (x, y, z, h, along) -> h == 0 || h == 6 ? k.wall(x, y, z) : Math.floorMod((int) Math.floor(along), 3) == 0 ? s.main().pillar().defaultBlockState() : Canvas.AIR, false);
            k.roof(shrine, s.roofShape());
            k.chest(plan.x(), base + height + 1, plan.z());
        } else {
            c.set(plan.x(), base + height + 1, plan.z(), s.glow());
        }
        k.decay(plan.x() - reach, base, plan.z() - reach, plan.x() + reach, base + height + 12 + (int) (Math.max(top, 0.0) * 3.2), plan.z() + reach, s.ruin() * 0.35);
        for (int i = 0, n = look.range(0, 5) * 2; i < n; i++) {
            double d = radius * 1.12 + 3.0 + (i / 2) * 7.0;
            if (d > plan.radius() + 8.0) break;
            double w = i % 2 == 0 ? 5.0 : -5.0;
            int x = Mth.floor(plan.x() + Math.cos(entry) * d - Math.sin(entry) * w);
            int z = Mth.floor(plan.z() + Math.sin(entry) * d + Math.cos(entry) * w);
            obelisk(x, c.ground(x, z) + 1, z, 8, 1.0);
        }
    }

    // ----------------------------------------------------------------------------------------------------- monoliths

    private void monoliths() {
        PlanetRandom look = new PlanetRandom(s.seed());
        int layout = look.nextInt(4);
        double height = look.range(6.0, 26.0) * s.grandeur();
        double wide = look.range(1.0, 2.6);
        double deep = wide * look.range(0.35, 1.0);
        BlockState stone = r.pick(s.main().wall()).defaultBlockState();
        double radius = plan.radius() * 0.8;
        List<double[]> stones = new ArrayList<>();
        switch (layout) {
            case 0 -> {
                for (int ring = 0, rings = look.range(1, 3); ring < rings; ring++) {
                    double at = radius * (1.0 - ring * 0.32);
                    int n = Math.max(5, (int) (at * look.range(0.45, 0.8)));
                    for (int i = 0; i < n; i++) {
                        double a = Mth.TWO_PI * i / n;
                        stones.add(new double[]{Math.cos(a) * at, Math.sin(a) * at, a, height * (1.0 - ring * 0.25)});
                    }
                }
            }
            case 1 -> {
                int n = look.range(2, 4);
                for (int i = -n; i <= n; i++) for (int j = -n; j <= n; j++) stones.add(new double[]{i * radius / n, j * radius / n, 0.0, height * r.range(0.5, 1.0)});
            }
            case 2 -> {
                for (int i = 0; i < 26; i++) {
                    double t = i / 26.0;
                    stones.add(new double[]{Math.cos(t * 11.0) * radius * t, Math.sin(t * 11.0) * radius * t, t * 11.0, height * (1.1 - t * 0.8)});
                }
            }
            default -> stones.add(new double[]{0.0, 0.0, r.range(0.0, Mth.PI), Math.min(95.0, height * 3.2)});
        }
        boolean lintels = layout == 0 && look.chance(0.5);
        boolean floating = look.chance(0.2);
        for (double[] at : stones) {
            if (r.next() < s.ruin() * 0.5 && stones.size() > 1) continue;
            double scale = stones.size() == 1 ? 2.4 : 1.0;
            slab(plan.x() + at[0], plan.z() + at[1], at[2], at[3], wide * scale, deep * scale, stone, floating ? 3 + (int) (at[3] * 0.2) : -3);
        }
        if (lintels) {
            int n = (int) (radius * 5.0);
            for (int i = 0; i < n; i++) {
                double a = Mth.TWO_PI * i / n;
                if (PlanetRandom.unit(PlanetRandom.hash(s.seed(), i / 12, 3)) < s.ruin() * 0.8) continue;
                int x = Mth.floor(plan.x() + Math.cos(a) * radius + 0.5);
                int z = Mth.floor(plan.z() + Math.sin(a) * radius + 0.5);
                for (int h = 1; h <= 2; h++) c.set(x, base + (int) height + h, z, stone);
            }
        }
        if (stones.size() > 1) {
            k.platform(s.shape(), plan.x(), base, plan.z(), 3.5, 0.0, s.floor(), Kit.trim(s.main()));
            c.set(plan.x(), base + 1, plan.z(), Kit.trim(s.second()));
            c.set(plan.x(), base + 2, plan.z(), s.glow());
            if (r.chance(0.6)) k.chest(plan.x() + 1, base + 1, plan.z());
        } else {
            k.chest(plan.x() + 8, base + 1, plan.z());
        }
    }

    private void slab(double cx, double cz, double angle, double height, double wide, double deep, BlockState stone, int from) {
        int ground = c.ground(Mth.floor(cx), Mth.floor(cz));
        int reach = (int) Math.ceil(wide + deep) + 1;
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double u = dx * cos + dz * sin;
                double v = -dx * sin + dz * cos;
                if (Math.abs(u) > deep || Math.abs(v) > wide) continue;
                for (int h = from; h <= height; h++) {
                    // Signs that still shine.
                    boolean rune = Math.abs(u) > deep - 1.0 && h > height * 0.3 && h < height * 0.85
                            && PlanetRandom.unit(PlanetRandom.hash(s.seed(), (int) Math.round(v), h)) < 0.12;
                    c.set(Mth.floor(cx) + dx, ground + h, Mth.floor(cz) + dz, rune ? s.glow() : stone);
                }
            }
        }
    }

    // --------------------------------------------------------------------------------------------------------- domes

    private void domes() {
        PlanetRandom look = new PlanetRandom(s.seed());
        int count = r.range(3, 6);
        double main = plan.radius() * r.range(0.28, 0.36);
        double turn = r.range(0.0, Mth.TWO_PI);
        double squash = look.range(0.65, 1.15);
        int ribs = look.range(4, 9);
        List<double[]> places = new ArrayList<>();
        places.add(new double[]{plan.x(), plan.z(), main});
        for (int i = 0; i < count; i++) {
            double a = turn + Mth.TWO_PI * i / count;
            double size = plan.radius() * r.range(0.15, 0.24);
            double d = plan.radius() - size - 2.0;
            places.add(new double[]{plan.x() + Math.cos(a) * d, plan.z() + Math.sin(a) * d, size});
        }
        for (int i = 1; i < places.size(); i++) corridor(plan.x(), plan.z(), places.get(i)[0], places.get(i)[1]);
        List<Body> bodies = new ArrayList<>();
        for (double[] place : places) {
            Body dome = new Body(Shape.ROUND, place[0], base, place[1], (int) (place[2] * squash) + 1, place[2], 1.0, 0.0, 0.0, t -> Math.sqrt(1.0 - t * t * 0.99));
            bodies.add(dome);
            k.shell(dome, (x, y, z, h, along) -> h <= 1 ? k.second(x, y, z) : Math.floorMod((int) Math.floor(along), ribs) == 0 || h % ribs == 0 ? k.wall(x, y, z) : s.glass(), false);
        }
        for (int i = 0; i < bodies.size(); i++) {
            Body dome = bodies.get(i);
            double[] place = places.get(i);
            int inner = (int) place[2] - 2;
            BlockState soil = s.living() || s.life() ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState();
            boolean garden = i == 0 || r.chance(0.45);
            for (int dx = -inner; garden && dx <= inner; dx++) {
                for (int dz = -inner; dz <= inner; dz++) {
                    if (dx * dx + dz * dz > inner * inner || Math.abs(dx) < 2 || Math.abs(dz) < 2) continue;
                    c.set(Mth.floor(place[0]) + dx, base, Mth.floor(place[1]) + dz, soil);
                    if (r.chance(0.25)) c.set(Mth.floor(place[0]) + dx, base + 1, Mth.floor(place[1]) + dz, s.life() || s.living() ? Blocks.SHORT_GRASS.defaultBlockState() : Blocks.DEAD_BUSH.defaultBlockState());
                }
            }
            if (garden) {
                for (int t = 0, n = Math.max(1, inner / 4); t < n; t++) {
                    double a = r.range(0.0, Mth.TWO_PI);
                    double d = inner * r.range(0.35, 0.65);
                    int x = Mth.floor(place[0] + Math.cos(a) * d);
                    int z = Mth.floor(place[1] + Math.sin(a) * d);
                    int tall = Math.max(3, Math.min(8, (int) (dome.height() * 0.5)));
                    c.limb(x, base + 1, z, x, base + tall, z, 0.5, 0.5, Blocks.OAK_LOG.defaultBlockState());
                    if (s.life() || s.living()) c.ellipsoid(x, base + tall, z, 2.2, 1.6, 2.2, 0.4, r, s.leaves());
                }
            } else {
                k.furnish(dome, 1);
                k.chest(Mth.floor(place[0]) + 1, base + 1, Mth.floor(place[1]) + 1);
            }
            if (i == 0) {
                k.door(dome, turn + Mth.TWO_PI * 0.5 / count, 3);
                for (int j = 0; j < count; j++) corridorOpening(dome, turn + Mth.TWO_PI * j / count);
            } else {
                corridorOpening(dome, Math.atan2(plan.z() - place[1], plan.x() - place[0]));
            }
            k.decay(dome, 1, s.ruin() * r.range(0.1, 0.8));
        }
        if (s.living()) villagers(8, main * 0.8);
        mast(plan.x() + (int) (Math.cos(turn + 0.5) * main * 1.5), plan.z() + (int) (Math.sin(turn + 0.5) * main * 1.5));
    }

    // --------------------------------------------------------------------------------------------------------- spire

    private void spire() {
        PlanetRandom look = new PlanetRandom(s.seed());
        int storeys = (int) Math.min(130.0 / s.storey(), look.range(11.0, 19.0) * s.grandeur());
        double radius = look.range(5.5, 9.5);
        double waist = look.range(0.35, 0.8);
        double waves = look.range(0.0, 3.0);
        double bulge = look.range(0.0, 0.16);
        double twist = look.pick(0.0, 1.0, 1.0) * look.range(-3.6, 3.6);
        DoubleUnaryOperator profile = t -> Mth.lerp(Math.pow(t, 0.7), 1.0, waist) * (1.0 + bulge * Math.sin(t * waves * Mth.TWO_PI))
                + (t > 0.9 ? (t - 0.9) * 5.0 * 0.6 : 0.0);
        double door = r.range(0.0, Mth.TWO_PI);
        int legs = look.pick(0, 3, 4, 5, 6);
        int height = storeys * s.storey();
        for (int i = 0; i < legs; i++) {
            double a = door + Mth.TWO_PI * (i + 0.5) / legs;
            double far = plan.radius() * 0.85;
            int x = Mth.floor(plan.x() + Math.cos(a) * far);
            int z = Mth.floor(plan.z() + Math.sin(a) * far);
            double y1 = c.ground(x, z) - 3;
            double y2 = base + height * look.range(0.25, 0.5);
            c.limb(x, y1, z, plan.x() + Math.cos(a) * radius * 1.35, y1 + (y2 - y1) * 0.75, plan.z() + Math.sin(a) * radius * 1.35, 1.8, 1.2, s.main().wall().getFirst().defaultBlockState());
            c.limb(plan.x() + Math.cos(a) * radius * 1.35, y1 + (y2 - y1) * 0.75, plan.z() + Math.sin(a) * radius * 1.35, plan.x() + Math.cos(a) * radius * 0.6, y2, plan.z() + Math.sin(a) * radius * 0.6, 1.2, 1.0, s.main().wall().getFirst().defaultBlockState());
        }
        Body tower = k.building(s.shape(), plan.x(), base, plan.z(), storeys, radius, 1.0, door, twist, profile, 0.35, s.roofShape(), door);
        int top = base + tower.height() - s.storey();
        for (int i = 0; i < 3; i++) {
            int x = plan.x() + (i - 1) * 2;
            int z = plan.z() - 2;
            if (c.get(x, top + 1, z) != null && !c.solid(x, top + 1, z) && c.solid(x, top, z)) k.chest(x, top + 1, z);
        }
    }

    // --------------------------------------------------------------------------------------------------------- probe

    private void probe(int x, int z) {
        int y = c.ground(x, z) + 1;
        int legs = 3 + s.variant() % 3;
        double lift = r.range(2.5, 4.5);
        for (int i = 0; i < legs; i++) {
            double a = Mth.TWO_PI * i / legs;
            int fx = Mth.floor(x + Math.cos(a) * 4.0);
            int fz = Mth.floor(z + Math.sin(a) * 4.0);
            c.limb(fx, c.ground(fx, fz) + 1, fz, x + Math.cos(a) * 1.2, y + lift, z + Math.sin(a) * 1.2, 0.5, 0.5, s.second().pillar().defaultBlockState());
        }
        c.ellipsoid(x, y + lift, z, 2.4, 1.6, 2.4, 0.0, r, s.main().wall().getFirst().defaultBlockState());
        for (int side = -1; side <= 1; side += 2) {
            for (int d = 3; d <= 6; d++) for (int w = -1; w <= 1; w++) c.set(x + side * d, y + (int) lift, z + w, Blocks.DAYLIGHT_DETECTOR.defaultBlockState());
        }
        c.set(x, y + (int) lift + 2, z, s.second().fence().defaultBlockState());
        c.set(x, y + (int) lift + 3, z, s.second().fence().defaultBlockState());
        c.set(x, y + (int) lift + 4, z, s.glow());
        c.loot(x, y + (int) lift, z, Blocks.BARREL.defaultBlockState(), s.loot());
        for (int i = 0; i < 6; i++) {
            int tx = x + r.range(-9, 9);
            int tz = z + r.range(-9, 9);
            if (!c.taken(tx, tz)) c.cover(tx, tz, s.path());
        }
    }
}

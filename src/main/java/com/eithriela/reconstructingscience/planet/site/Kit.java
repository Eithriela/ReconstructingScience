package com.eithriela.reconstructingscience.planet.site;

import com.eithriela.reconstructingscience.planet.PlanetBlocks;
import com.eithriela.reconstructingscience.planet.PlanetRandom;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.function.DoubleUnaryOperator;

/** The tools buildings are made with: shells of any footprint and profile, roofs, floors, ladders, doors and decay. */
final class Kit {
    /** Which block a shell has at a position; {@code h} counts from its foot, {@code along} around its outside. */
    interface Skin {
        BlockState at(int x, int y, int z, int h, double along);
    }

    /**
     * A tower, hut, dome or any other hollow body.
     *
     * @param profile the radius at each height (0 to 1), as a share of {@code radius}
     * @param stretch how much longer than wide the footprint is
     */
    record Body(Shape shape, double x, int y, double z, int height, double radius, double stretch, double angle,
                double twist, DoubleUnaryOperator profile) {
        double reach(int bx, int h, int bz) {
            double t = (double) h / Math.max(1, height);
            double a = angle + twist * t;
            double dx = bx - x;
            double dz = bz - z;
            double cos = Math.cos(a);
            double sin = Math.sin(a);
            return shape.reach((dx * cos + dz * sin) / stretch, -dx * sin + dz * cos);
        }

        double radiusAt(int h) {
            return h < 0 || h > height ? -1.0 : radius * profile.applyAsDouble((double) h / Math.max(1, height));
        }

        boolean inside(int bx, int h, int bz) {
            return reach(bx, h, bz) <= radiusAt(h);
        }

        double along(int bx, int bz) {
            double dx = bx - x;
            double dz = bz - z;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            return shape.along(dx * cos + dz * sin, -dx * sin + dz * cos, radius);
        }
    }

    final Canvas c;
    final PlanetRandom r;
    final Style s;

    Kit(Canvas canvas, PlanetRandom random, Style style) {
        this.c = canvas;
        this.r = random;
        this.s = style;
    }

    Kit with(Style style) {
        return new Kit(c, r, style);
    }

    BlockState wall(int x, int y, int z) {
        return s.wall(s.main(), x, y, z);
    }

    BlockState second(int x, int y, int z) {
        return s.wall(s.second(), x, y, z);
    }

    static BlockState trim(PlanetBlocks.Material material) {
        return material.trim().defaultBlockState();
    }

    /** Builds a hollow body: walls and top from {@code skin}, air inside, a floor every storey, and a footing. */
    void shell(Body b, Skin skin, boolean floors) {
        int reach = (int) Math.ceil(b.radius * Math.max(1.0, b.stretch) * 1.75) + 1;
        double widest = 0.0;
        for (int h = 0; h <= b.height; h++) widest = Math.max(widest, b.radiusAt(h));
        reach = Math.min(reach, (int) Math.ceil(widest * Math.max(1.0, b.stretch) * 1.6) + 1);
        int cx = Mth.floor(b.x);
        int cz = Mth.floor(b.z);
        for (int h = 0; h <= b.height; h++) {
            for (int x = cx - reach; x <= cx + reach; x++) {
                for (int z = cz - reach; z <= cz + reach; z++) {
                    if (!b.inside(x, h, z)) continue;
                    boolean edge = !b.inside(x + 1, h, z) || !b.inside(x - 1, h, z) || !b.inside(x, h, z + 1)
                            || !b.inside(x, h, z - 1) || !b.inside(x, h + 1, z);
                    int y = b.y + h;
                    if (edge) {
                        BlockState state = skin.at(x, y, z, h, b.along(x, z));
                        if (state != null) c.set(x, y, z, state);
                    } else if (h == 0 || floors && h % s.storey() == 0 && b.height - h >= 3) {
                        c.set(x, y, z, h == 0 || r.next() >= s.ruin() * 0.5 ? s.floor() : Canvas.AIR);
                    } else {
                        c.set(x, y, z, Canvas.AIR);
                    }
                    if (h == 0) c.footing(x, y - 1, z, s.main().wall().getFirst().defaultBlockState());
                }
            }
        }
    }

    /** Walls with corner pillars, bands between the storeys and windows in a rhythm. */
    Skin walls(double windowShare) {
        int rhythm = s.windowRhythm();
        int storey = s.storey();
        int bands = s.variant() % 3;
        return (x, y, z, h, along) -> {
            int row = Math.floorMod(h, storey);
            int step = Math.floorMod((int) Math.floor(along + 0.5), rhythm);
            if (bands != 0 && row == 0 && h > 0) return bands == 1 ? trim(s.main()) : second(x, y, z);
            if (row >= 2 && row <= storey - 2 && step != 0 && h > 1
                    && PlanetRandom.unit(PlanetRandom.hash(s.seed(), (int) Math.floor((along + 0.5) / rhythm), h / storey)) < windowShare) {
                return r.next() < s.ruin() * 0.9 ? Canvas.AIR : s.glass();
            }
            return step == 0 && bands == 2 ? s.main().pillar().defaultBlockState() : wall(x, y, z);
        };
    }

    Skin plain(PlanetBlocks.Material material) {
        return (x, y, z, h, along) -> s.wall(material, x, y, z);
    }

    /** Puts the style's kind of roof on a body, starting one block above its top. */
    void roof(Body b, Style.Roof kind) {
        double radius = b.radiusAt(b.height) + (kind == Style.Roof.FLAT || kind == Style.Roof.BATTLEMENTS ? 0.0 : 1.0);
        if (radius < 1.0) return;
        double angle = b.angle + b.twist;
        int y = b.y + b.height;
        Skin tiles = plain(s.roof());
        switch (kind) {
            case FLAT -> {
            }
            case BATTLEMENTS -> {
                Body rim = new Body(b.shape, b.x, y + 1, b.z, 1, radius + 0.6, b.stretch, angle, 0.0, t -> 1.0);
                int reach = (int) Math.ceil((radius + 1.0) * Math.max(1.0, b.stretch) * 1.5) + 1;
                for (int x = Mth.floor(b.x) - reach; x <= b.x + reach; x++) {
                    for (int z = Mth.floor(b.z) - reach; z <= b.z + reach; z++) {
                        double at = rim.reach(x, 0, z);
                        if (at > radius + 0.6 || at <= radius - 0.5) continue;
                        c.set(x, y, z, second(x, y, z));
                        c.set(x, y + 1, z, wall(x, y + 1, z));
                        if (Math.floorMod((int) Math.floor(rim.along(x, z)), 4) < 2) c.set(x, y + 2, z, wall(x, y + 2, z));
                    }
                }
            }
            case CONE -> shell(new Body(b.shape, b.x, y + 1, b.z, (int) (radius * 1.5) + 1, radius, b.stretch, angle, 0.0, t -> 1.0 - t), tiles, false);
            case SPIRE -> {
                int height = (int) (radius * 3.2) + 3;
                shell(new Body(b.shape, b.x, y + 1, b.z, height, radius, b.stretch, angle, 0.0, t -> Math.pow(1.0 - t, 1.35)), tiles, false);
                c.set(Mth.floor(b.x), y + height + 2, Mth.floor(b.z), s.glow());
            }
            case DOME -> shell(new Body(b.shape, b.x, y + 1, b.z, Math.max(2, (int) radius), radius, b.stretch, angle, 0.0, t -> Math.sqrt(1.0 - t * t * 0.98)), tiles, false);
            case ONION -> shell(new Body(b.shape, b.x, y + 1, b.z, (int) (radius * 2.1) + 3, radius, b.stretch, angle, 0.0,
                    t -> t < 0.35 ? 0.9 + 0.35 * Math.sin(t / 0.35 * Math.PI) : 0.9 * Math.pow(1.0 - (t - 0.35) / 0.65, 1.7)), tiles, false);
            case STEPPED -> shell(new Body(b.shape, b.x, y + 1, b.z, (int) (radius * 1.2) + 2, radius, b.stretch, angle, 0.0, t -> 1.0 - Math.floor(t * 4.0) / 4.0 * 0.9), tiles, false);
            case PAGODA -> {
                int height = (int) (radius * 1.8) + 3;
                shell(new Body(b.shape, b.x, y + 1, b.z, height, radius + 1.0, b.stretch, angle, 0.0,
                        t -> (1.0 - t) * (1.0 - 0.45 * (t * 3.0 - Math.floor(t * 3.0))) + 0.05), tiles, false);
            }
        }
    }

    /** A ladder up the middle of a building, against a pillar, through a hole in every floor. */
    void ladder(int x, int z, int from, int to) {
        for (int y = from; y <= to; y++) {
            c.set(x, y, z, s.main().pillar().defaultBlockState());
            c.set(x, y, z + 1, y < to || r.chance(0.5) ? Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH) : Canvas.AIR);
        }
    }

    /** Opens a doorway from the middle of a building outwards, and clears the ground in front of it. */
    void door(Body b, double angle, int height) {
        double dx = Math.cos(angle);
        double dz = Math.sin(angle);
        double from = Math.max(1.0, b.radius * 0.5);
        double to = b.radius * Math.max(1.0, b.stretch) * 1.5 + 3.0;
        boolean left = false;
        double beyond = 0.0;
        for (double d = from; d <= to && beyond < 3.0; d += 0.5) {
            int x = Mth.floor(b.x + dx * d + 0.5);
            int z = Mth.floor(b.z + dz * d + 0.5);
            if (!b.inside(x, 1, z)) {
                left = true;
                beyond += 0.5;
                if (c.ground(x, z) <= b.y) c.cover(x, z, s.path());
            }
            for (int h = 1; h <= height; h++) {
                if (left || c.solid(x, b.y + h, z)) c.set(x, b.y + h, z, Canvas.AIR);
            }
            if (!left) c.set(x, b.y, z, s.floor());
        }
    }

    /** Things people leave in rooms, against nothing in particular. */
    void furnish(Body b, int floors) {
        for (int floor = 0; floor < floors; floor++) {
            int h = floor * s.storey() + 1;
            double radius = b.radiusAt(h) - 1.6;
            if (radius < 1.0) continue;
            for (int i = 0, n = r.range(1, 2 + (int) (radius / 2.0)); i < n; i++) {
                double a = r.range(0.0, Mth.TWO_PI);
                int x = Mth.floor(b.x + Math.cos(a) * radius + 0.5);
                int z = Mth.floor(b.z + Math.sin(a) * radius + 0.5);
                if (!b.inside(x, h, z) || c.solid(x, b.y + h, z) || !c.solid(x, b.y + h - 1, z)) continue;
                double what = r.next();
                if (what < 0.16) chest(x, b.y + h, z);
                else if (what < 0.22 && s.ruin() > 0.1) c.spawner(x, b.y + h, z, s.guard());
                else c.set(x, b.y + h, z, furniture());
            }
            // A light in the ceiling.
            if (r.chance(0.8 - s.ruin())) {
                int x = Mth.floor(b.x) + 2;
                int z = Mth.floor(b.z) - 1;
                int y = b.y + h + s.storey() - 1;
                if (c.solid(x, y, z)) c.set(x, y, z, s.glow());
            }
        }
    }

    private BlockState furniture() {
        return (switch (r.nextInt(12)) {
            case 0 -> Blocks.CRAFTING_TABLE;
            case 1, 2 -> Blocks.BOOKSHELF;
            case 3 -> Blocks.CAULDRON;
            case 4 -> Blocks.BREWING_STAND;
            case 5 -> Blocks.LECTERN;
            case 6 -> Blocks.SMITHING_TABLE;
            case 7 -> Blocks.BLAST_FURNACE;
            case 8 -> Blocks.DECORATED_POT;
            case 9 -> Blocks.CARTOGRAPHY_TABLE;
            case 10 -> Blocks.COBWEB;
            default -> s.second().trim();
        }).defaultBlockState();
    }

    void chest(int x, int y, int z) {
        c.loot(x, y, z, r.chance(0.3) ? Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP)
                : Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.from2DDataValue(r.nextInt(4))), s.loot());
    }

    /** A flat round or angular floor with a footing. */
    void platform(Shape shape, double cx, int y, double cz, double radius, double angle, BlockState state, BlockState rim) {
        Body b = new Body(shape, cx, y, cz, 0, radius, 1.0, angle, 0.0, t -> 1.0);
        int reach = (int) Math.ceil(radius * 1.6) + 1;
        for (int x = Mth.floor(cx) - reach; x <= cx + reach; x++) {
            for (int z = Mth.floor(cz) - reach; z <= cz + reach; z++) {
                double at = b.reach(x, 0, z);
                if (at > radius) continue;
                c.set(x, y, z, at > radius - 1.0 ? rim : state);
                c.footing(x, y - 1, z, state);
                for (int h = 1; h <= 4; h++) if (c.get(x, y + h, z) == null) c.set(x, y + h, z, Canvas.AIR);
            }
        }
    }

    /** A path between two points that follows the ground, {@code wobble} blocks away from straight. */
    void path(double x1, double z1, double x2, double z2, double width, double wobble, BlockState state) {
        double length = Math.hypot(x2 - x1, z2 - z1);
        double phase = r.range(0.0, Mth.TWO_PI);
        double nx = -(z2 - z1) / Math.max(1.0, length);
        double nz = (x2 - x1) / Math.max(1.0, length);
        for (double d = 0.0; d <= length; d += 0.7) {
            double t = d / Math.max(1.0, length);
            double off = Math.sin(t * Math.PI) * Math.sin(phase + t * 5.0) * wobble;
            double x = Mth.lerp(t, x1, x2) + nx * off;
            double z = Mth.lerp(t, z1, z2) + nz * off;
            for (int bx = Mth.floor(x - width); bx <= x + width; bx++) {
                for (int bz = Mth.floor(z - width); bz <= z + width; bz++) {
                    if (Mth.square(bx - x) + Mth.square(bz - z) > width * width + 0.3 || c.taken(bx, bz)) continue;
                    if (r.next() < s.ruin() * 0.45) continue;
                    c.cover(bx, bz, state);
                }
            }
        }
    }

    void lamp(int x, int z, int height) {
        if (r.next() < s.ruin()) return;
        int y = c.ground(x, z);
        for (int h = 1; h <= height; h++) c.set(x, y + h, z, s.second().fence().defaultBlockState());
        c.set(x, y + height + 1, z, s.glow());
    }

    /**
     * Lets time work on everything in a box: the top breaks off at a slant, holes open, and whatever no longer holds on
     * to something falls. {@code amount} is 0 to 1.
     */
    void decay(int x1, int y1, int z1, int x2, int y2, int z2, double amount) {
        if (amount < 0.08) return;
        int w = x2 - x1 + 1;
        int d = z2 - z1 + 1;
        int height = y2 - y1 + 1;
        double cut = height * (1.05 - amount * r.range(0.3, 1.0));
        double slantX = r.gaussian() * amount * 0.9;
        double slantZ = r.gaussian() * amount * 0.9;
        int holes = (int) (w * (double) d * height / 900.0 * amount) + r.range(0, 2);
        double[][] spheres = new double[Math.min(holes, 60)][];
        for (int i = 0; i < spheres.length; i++) {
            spheres[i] = new double[]{r.range((double) x1, x2), r.range(y1 + 3.0, y2 + 1.0), r.range((double) z1, z2), r.range(1.3, 2.0 + 3.2 * amount)};
        }
        boolean[] keep = new boolean[w * d * height];
        for (int y = 0; y < height; y++) {
            for (int z = 0; z < d; z++) {
                for (int x = 0; x < w; x++) {
                    if (!c.solid(x1 + x, y1 + y, z1 + z)) continue;
                    double edge = cut + (x - w / 2.0) * slantX + (z - d / 2.0) * slantZ
                            + 2.5 * Math.sin(x * 0.9 + s.variant()) * Math.cos(z * 0.8);
                    boolean stays = y < Math.max(2.0, edge);
                    for (int i = 0; stays && i < spheres.length; i++) {
                        double[] hole = spheres[i];
                        stays = Mth.square(x1 + x - hole[0]) + Mth.square(y1 + y - hole[1]) + Mth.square(z1 + z - hole[2]) > hole[3] * hole[3];
                    }
                    keep[(y * d + z) * w + x] = stays;
                }
            }
        }
        // What still stands on the ground, directly or through its neighbours.
        boolean[] held = new boolean[keep.length];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int i = 0; i < w * d * Math.min(2, height); i++) {
            if (keep[i]) {
                held[i] = true;
                queue.add(i);
            }
        }
        while (!queue.isEmpty()) {
            int i = queue.poll();
            int x = i % w;
            int z = i / w % d;
            int y = i / w / d;
            for (Direction side : Direction.values()) {
                int nx = x + side.getStepX();
                int ny = y + side.getStepY();
                int nz = z + side.getStepZ();
                if (nx < 0 || ny < 0 || nz < 0 || nx >= w || ny >= height || nz >= d) continue;
                int n = (ny * d + nz) * w + nx;
                if (keep[n] && !held[n]) {
                    held[n] = true;
                    queue.add(n);
                }
            }
        }
        for (int i = 0; i < held.length; i++) {
            int x = x1 + i % w;
            int z = z1 + i / w % d;
            int y = y1 + i / w / d;
            if (!held[i] && c.solid(x, y, z)) c.set(x, y, z, Canvas.AIR);
        }
        // Rubble at its foot, and plants on its ledges.
        for (int i = 0, n = (int) ((w + d) * amount * 0.35); i < n; i++) {
            int x = r.range(x1 - 3, x2 + 3);
            int z = r.range(z1 - 3, z2 + 3);
            int top = y1 + 1;
            while (top < y1 + 8 && c.solid(x, top, z)) top++;
            if (top > y1 + 2) continue;
            int size = r.range(1, 3);
            for (int j = 0; j < size * 3; j++) {
                int rx = x + r.range(-1, 1);
                int rz = z + r.range(-1, 1);
                int ry = Math.max(c.ground(rx, rz), y1 - 1) + 1;
                while (c.solid(rx, ry, rz) && ry < y1 + 5) ry++;
                if (ry < y1 + 4) c.set(rx, ry, rz, r.chance(0.7) ? wall(rx, ry, rz) : second(rx, ry, rz));
            }
        }
        if (!s.life()) return;
        for (int i = 0, n = (int) (w * d * amount * 0.28); i < n; i++) {
            int x = r.range(x1, x2);
            int z = r.range(z1, z2);
            for (int y = y2; y > y1; y--) {
                if (!c.solid(x, y, z)) continue;
                if (r.chance(0.6)) c.set(x, y + 1, z, Blocks.MOSS_CARPET.defaultBlockState());
                else c.ellipsoid(x, y + 1, z, 1.6, 1.1, 1.6, 0.6, r, s.leaves());
                break;
            }
        }
    }

    void decay(Body b, int extraHeight, double amount) {
        int reach = (int) Math.ceil(b.radius * Math.max(1.0, b.stretch) * 1.5) + 1;
        decay(Mth.floor(b.x) - reach, b.y, Mth.floor(b.z) - reach, Mth.floor(b.x) + reach, b.y + b.height + extraHeight,
                Mth.floor(b.z) + reach, amount);
    }

    /** A whole building with door, floors, ladder, furniture and roof. */
    Body building(Shape shape, double x, int y, double z, int storeys, double radius, double stretch, double angle,
                  double twist, DoubleUnaryOperator profile, double windows, Style.Roof roof, double doorAngle) {
        int height = storeys * s.storey();
        Body b = new Body(shape, x, y, z, height, radius, stretch, angle, twist, profile);
        shell(b, walls(windows), true);
        roof(b, roof);
        if (storeys > 1) ladder(Mth.floor(x), Mth.floor(z), y + 1, y + (storeys - 1) * s.storey() + (roof == Style.Roof.FLAT || roof == Style.Roof.BATTLEMENTS ? s.storey() : 0));
        door(b, doorAngle, 3);
        furnish(b, storeys);
        if (s.ruin() > 0.0) decay(b, (int) (radius * 3.5) + 6, s.ruin() * r.range(0.5, 1.25));
        return b;
    }

    /** A straight wall that follows the ground, with a walkway and battlements. */
    void rampart(double x1, double z1, double x2, double z2, int base, int height, double thickness) {
        double length = Math.hypot(x2 - x1, z2 - z1);
        double dx = (x2 - x1) / length;
        double dz = (z2 - z1) / length;
        int steps = (int) (length * 1.6);
        for (int i = 0; i <= steps; i++) {
            double d = length * i / steps;
            for (double off = -thickness; off <= thickness; off += 0.5) {
                int x = Mth.floor(x1 + dx * d - dz * off + 0.5);
                int z = Mth.floor(z1 + dz * d + dx * off + 0.5);
                if (!c.solid(x, base, z)) {
                    for (int h = 0; h <= height; h++) c.set(x, base + h, z, h == height ? second(x, base + h, z) : wall(x, base + h, z));
                    c.footing(x, base - 1, z, s.main().wall().getFirst().defaultBlockState());
                }
                if (Math.abs(off) > thickness - 0.6) {
                    c.set(x, base + height + 1, z, wall(x, base + height + 1, z));
                    if ((int) d % 4 < 2) c.set(x, base + height + 2, z, wall(x, base + height + 2, z));
                }
            }
        }
    }

    static BlockState state(Block block) {
        return block.defaultBlockState();
    }
}

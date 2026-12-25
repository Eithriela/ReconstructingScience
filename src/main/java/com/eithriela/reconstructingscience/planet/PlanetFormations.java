package com.eithriela.reconstructingscience.planet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The natural sights of one planet: crystals, ice spikes, balanced rocks, arches, vents, the bones of giants. Each
 * planet has a few kinds, in its own colours and sizes, and each of its biomes shows some of them.
 */
public final class PlanetFormations {
    enum Kind {
        BOULDER, CRYSTALS, SPIKES, HOODOO, ARCH, PILLARS, CHIMNEY, RIBS, SLABS, ORB, TEETH, MOUND, POOL
    }

    /** One kind of formation as it looks on this planet. {@code perChunk} is how many a chunk has where it is found. */
    public record Formation(Kind kind, BlockState main, BlockState second, double size, double shape, double perChunk) {
        @Override
        public String toString() {
            return String.format(java.util.Locale.ROOT, "%s(%s) %.2f", kind,
                    main.getBlock().builtInRegistryHolder().key().location().getPath(), perChunk);
        }
    }

    private final List<Formation> formations = new ArrayList<>();
    private final Map<Holder<Biome>, List<Formation>> byBiome = new HashMap<>();

    PlanetFormations(PlanetClimate climate, PlanetPalette palette, PlanetBiomes biomes, PlanetBlocks blocks,
                     PlanetRandom random) {
        PlanetType type = climate.type();
        double alien = biomes.alienness();
        int count = type.habitable() ? random.range(1, 3) + (alien > 0.3 ? 1 : 0) : random.range(3, 6);
        for (Kind kind : random.sample(List.of(Kind.values()), count, kind -> weight(type, kind))) {
            formations.add(formation(kind, climate, palette, blocks, random.fork("formation/" + kind)));
        }
        for (PlanetBiomes.Slot slot : biomes.land()) {
            PlanetRandom r = random.fork("place/" + slot.biome().getRegisteredName());
            List<Formation> here = new ArrayList<>();
            // Biomes of other mods bring their own sights; there the planet's are rare.
            double share = slot.custom() != null || !type.habitable() ? 1.0 : 0.12 + 0.3 * alien;
            for (Formation f : r.sample(formations, r.range(1, 3), f -> 1.0)) {
                here.add(new Formation(f.kind, f.main, f.second, f.size, f.shape, f.perChunk * share * r.range(0.5, 1.7)));
            }
            Kind signature = slot.custom() == null ? null : switch (slot.custom()) {
                case FROST_SPIRES -> Kind.SPIKES;
                case CRYSTAL_BARRENS, CRYSTAL_GROVE, GLASS_DESERT -> Kind.CRYSTALS;
                case FUMAROLE_FIELDS, CRYOVOLCANIC_FIELD -> Kind.CHIMNEY;
                case BASALT_LABYRINTH -> Kind.PILLARS;
                case EMBER_CRAGS -> Kind.TEETH;
                case BONE_DESERT -> Kind.RIBS;
                case ACID_FLATS, SULFUR_FLATS -> Kind.POOL;
                case SHATTERED_HIGHLANDS, OXIDE_HIGHLANDS, CORRODED_HIGHLANDS -> Kind.SLABS;
                default -> null;
            };
            if (signature != null) {
                Formation f = formation(signature, climate, palette, blocks, r.fork("signature"));
                here.add(new Formation(f.kind, f.main, f.second, f.size, f.shape, Math.max(f.perChunk * 2.0, 0.35)));
            }
            byBiome.put(slot.biome(), here);
        }
    }

    private static double weight(PlanetType type, Kind kind) {
        return switch (kind) {
            case BOULDER -> 2.0;
            case CRYSTALS -> type.habitable() ? 0.6 : 2.0;
            case SPIKES -> type.frozen() ? 4.0 : 0.3;
            case HOODOO -> type == PlanetType.ARID || type == PlanetType.MARTIAN ? 3.0 : 0.8;
            case ARCH -> 1.2;
            case PILLARS -> type == PlanetType.VOLCANIC || type == PlanetType.TOXIC ? 3.0 : 0.8;
            case CHIMNEY -> type == PlanetType.VOLCANIC || type == PlanetType.TOXIC ? 4.0 : type == PlanetType.ICY ? 1.0 : 0.1;
            case RIBS -> type.habitable() || type == PlanetType.MARTIAN ? 0.8 : 0.35;
            case SLABS -> type.habitable() ? 0.5 : 1.8;
            case ORB -> 0.7;
            case TEETH -> type.habitable() ? 0.4 : 1.6;
            case MOUND -> type == PlanetType.SAVANNA || type == PlanetType.ARID ? 2.5 : 0.6;
            case POOL -> type == PlanetType.VOLCANIC || type == PlanetType.TOXIC ? 2.5 : 0.0;
        };
    }

    private static Formation formation(Kind kind, PlanetClimate climate, PlanetPalette palette, PlanetBlocks blocks,
                                       PlanetRandom r) {
        PlanetType type = climate.type();
        BlockState rock = r.pick(palette.rock(), palette.deepRock(), r.pick(palette.strata()));
        Rgb colour = r.chance(0.5) ? PlanetPalette.pickColour(climate.swatches(), r) : Rgb.hsv(r.next(), 0.65, 0.8);
        BlockState crystal = PlanetPalette.match(blocks.role("crystal"), colour, 5, r,
                e -> type != PlanetType.VOLCANIC && type != PlanetType.TOXIC && climate.temperature() < 275.0
                        || !e.state().is(net.minecraft.tags.BlockTags.ICE));
        BlockState icy = r.pick(Blocks.PACKED_ICE, Blocks.PACKED_ICE, Blocks.BLUE_ICE, Blocks.SNOW_BLOCK).defaultBlockState();
        return switch (kind) {
            case BOULDER -> new Formation(kind, rock, r.pick(palette.strata()), r.range(1.2, 4.2), r.next(), r.range(0.05, 0.5));
            case CRYSTALS -> new Formation(kind, crystal, rock, r.range(4.0, 14.0), r.next(), r.range(0.04, 0.3));
            case SPIKES -> new Formation(kind, type.frozen() ? icy : rock, palette.ice(), r.range(7.0, 34.0), r.next(), r.range(0.1, 0.9));
            case HOODOO -> new Formation(kind, r.pick(palette.strata()), palette.deepRock(), r.range(5.0, 16.0), r.next(), r.range(0.05, 0.5));
            case ARCH -> new Formation(kind, rock, r.pick(palette.strata()), r.range(5.0, 11.0), r.next(), r.range(0.015, 0.08));
            case PILLARS -> new Formation(kind, r.chance(0.5) ? Blocks.BASALT.defaultBlockState() : palette.deepRock(), rock,
                    r.range(4.0, 17.0), r.next(), r.range(0.08, 0.6));
            case CHIMNEY -> new Formation(kind, type == PlanetType.ICY ? icy : palette.deepRock(),
                    type == PlanetType.ICY ? Blocks.BLUE_ICE.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState(),
                    r.range(4.0, 15.0), r.next(), r.range(0.06, 0.45));
            case RIBS -> new Formation(kind, Blocks.BONE_BLOCK.defaultBlockState(), Blocks.BONE_BLOCK.defaultBlockState(),
                    r.range(4.0, 9.0), r.next(), r.range(0.008, 0.04));
            case SLABS -> new Formation(kind, rock, r.pick(palette.strata()), r.range(5.0, 14.0), r.next(), r.range(0.05, 0.35));
            case ORB -> new Formation(kind, r.chance(0.5) ? crystal : rock, palette.accent(), r.range(2.5, 7.0), r.next(), r.range(0.01, 0.06));
            case TEETH -> new Formation(kind, palette.deepRock(), rock, r.range(4.0, 12.0), r.next(), r.range(0.1, 0.7));
            case MOUND -> new Formation(kind, palette.ground(r.nextInt(4)).under(), rock, r.range(2.5, 7.0), r.next(), r.range(0.05, 0.4));
            case POOL -> new Formation(kind, Blocks.LAVA.defaultBlockState(), r.chance(0.5) ? Blocks.MAGMA_BLOCK.defaultBlockState()
                    : palette.deepRock(), r.range(2.5, 5.5), r.next(), r.range(0.05, 0.3));
        };
    }

    public List<Formation> formations() {
        return formations;
    }

    void generate(Site site, PlanetRandom random) {
        List<Formation> here = byBiome.get(site.biomeAt(8, 8));
        if (here == null) return;
        for (Formation formation : here) {
            int count = (int) formation.perChunk + (random.chance(formation.perChunk - Math.floor(formation.perChunk)) ? 1 : 0);
            for (int i = 0; i < count; i++) {
                int dx = random.nextInt(16);
                int dz = random.nextInt(16);
                BlockPos ground = site.ground(dx, dz);
                if (ground != null && !site.levelled(dx, dz) && site.steady(dx, dz, formation.kind == Kind.POOL ? 1 : 5)) {
                    build(formation, ground, site, random);
                }
            }
        }
    }

    private static void build(Formation f, BlockPos ground, Site site, PlanetRandom r) {
        Voxels.World v = site.voxels();
        double x = ground.getX();
        double y = ground.getY();
        double z = ground.getZ();
        double size = f.size * r.range(0.6, 1.25);
        double angle = r.range(0.0, Mth.TWO_PI);
        switch (f.kind) {
            case BOULDER -> {
                v.ellipsoid(x, y + size * 0.4, z, size, size * r.range(0.6, 1.0), size * r.range(0.7, 1.0), 0.3, r, f.main);
                if (r.chance(0.4)) v.ellipsoid(x + size, y, z + size * 0.6, size * 0.45, size * 0.45, size * 0.45, 0.3, r, f.second);
            }
            case CRYSTALS -> {
                int shards = r.range(3, 7);
                for (int i = 0; i < shards; i++) {
                    double a = angle + r.range(0.0, Mth.TWO_PI);
                    double length = size * (i == 0 ? 1.0 : r.range(0.35, 0.8));
                    double lean = i == 0 ? r.range(0.0, 0.3) : r.range(0.3, 0.8);
                    double reach = Math.min(12.0, length * lean);
                    v.limb(x, y - 1.0, z, x + Math.cos(a) * reach, y + length * (1.0 - lean * 0.35), z + Math.sin(a) * reach,
                            Math.min(2.4, 0.5 + length * 0.1), 0.3, f.main);
                }
            }
            case SPIKES -> {
                double height = r.chance(0.12) ? size * 1.6 : size * r.range(0.4, 1.0);
                double base = Math.min(5.5, 0.8 + height * (0.1 + f.shape * 0.1));
                double lean = r.range(0.0, 0.18) * height;
                v.limb(x, y - 2.0, z, x + Math.cos(angle) * lean, y + height, z + Math.sin(angle) * lean, base, 0.3, f.main);
            }
            case HOODOO -> {
                double width = r.range(0.8, 2.0);
                int height = (int) size;
                for (int i = -1; i <= height; i++) {
                    double t = (double) i / height;
                    // Thin at the waist, with a cap of harder rock.
                    v.disc(x, (int) y + i, z, width * (1.15 - 0.6 * Math.sin(t * Math.PI)) + 0.2, i / 3 % 2 == 0 ? f.main : f.second);
                }
                v.ellipsoid(x, y + height + 1.0, z, width * 1.7, 1.4, width * 1.7, 0.1, r, f.second);
            }
            case ARCH -> {
                double span = Math.min(size, 11.0);
                double tall = size * r.range(0.8, 1.5);
                double thick = r.range(1.2, 2.2);
                double px = x - Math.cos(angle) * span;
                double pz = z - Math.sin(angle) * span;
                double py = y - 4.0;
                for (int i = 1; i <= 16; i++) {
                    double t = i / 16.0 * 2.0 - 1.0;
                    double nx = x + Math.cos(angle) * span * t;
                    double nz = z + Math.sin(angle) * span * t;
                    double ny = y - 4.0 + (tall + 4.0) * Math.sqrt(1.0 - t * t);
                    v.limb(px, py, pz, nx, ny, nz, thick, thick, f.main);
                    px = nx;
                    py = ny;
                    pz = nz;
                }
            }
            case PILLARS -> {
                double spread = 2.5 + f.shape * 4.0;
                for (int dx = -7; dx <= 7; dx++) {
                    for (int dz = -7; dz <= 7; dz++) {
                        double d = Math.sqrt(dx * dx + dz * dz);
                        if (d > spread || r.chance(0.15)) continue;
                        int height = (int) (size * (1.0 - d / spread * 0.8) * (0.7 + 0.3 * PlanetRandom.unit(
                                PlanetRandom.hash(ground.asLong(), dx >> 1, dz >> 1))));
                        for (int i = -2; i <= height; i++) v.set((int) x + dx, (int) y + i, (int) z + dz, f.main);
                    }
                }
            }
            case CHIMNEY -> {
                double base = 1.6 + size * 0.22;
                int height = (int) size;
                for (int i = -2; i <= height; i++) {
                    double radius = Mth.lerp(Math.pow((i + 2.0) / (height + 2.0), 0.6), base, 1.15);
                    v.disc(x, (int) y + i, z, radius, r.chance(0.18) ? f.second : f.main);
                }
                v.force = true;
                for (int i = -3; i <= height; i++) {
                    v.set((int) x, (int) y + i, (int) z, i < height - 2 ? f.second : Blocks.AIR.defaultBlockState());
                }
                // Smoke from under the rim.
                if (!f.main.is(net.minecraft.tags.BlockTags.ICE)) {
                    v.set((int) x, (int) y + height - 2, (int) z, Blocks.CAMPFIRE.defaultBlockState());
                    v.set((int) x, (int) y + height - 3, (int) z, Blocks.HAY_BLOCK.defaultBlockState());
                }
                v.force = false;
            }
            case RIBS -> {
                int ribs = r.range(4, 7);
                double gap = 2.4;
                double cos = Math.cos(angle);
                double sin = Math.sin(angle);
                double half = Math.min(11.0, ribs * gap / 2.0);
                v.limb(x - cos * half, y + size * 0.9, z - sin * half, x + cos * half, y + size * 0.7, z + sin * half, 0.9, 0.5, f.main);
                for (int i = 0; i < ribs; i++) {
                    double along = -half + (i + 0.5) * (2.0 * half / ribs);
                    double reach = size * 0.55 * (1.0 - Math.abs(i - (ribs - 1) / 2.0) / ribs);
                    for (int side = -1; side <= 1; side += 2) {
                        double bx = x + cos * along;
                        double bz = z + sin * along;
                        double ox = -sin * side * reach;
                        double oz = cos * side * reach;
                        v.limb(bx, y + size * 0.85, bz, bx + ox, y + size * 0.55, bz + oz, 0.5, 0.5, f.main);
                        v.limb(bx + ox, y + size * 0.55, bz + oz, bx + ox * 0.75, y - 1.0, bz + oz * 0.75, 0.5, 0.5, f.main);
                    }
                }
                double hx = x + cos * (half + 2.5);
                double hz = z + sin * (half + 2.5);
                v.ellipsoid(hx, y + size * 0.5, hz, 2.2, 1.7, 2.2, 0.0, r, f.main);
            }
            case SLABS -> {
                int slabs = r.range(1, 4);
                for (int i = 0; i < slabs; i++) {
                    double a = angle + r.range(-0.4, 0.4);
                    double lean = r.range(0.3, 0.9);
                    double length = size * r.range(0.5, 1.0);
                    double ox = x + r.range(-3.0, 3.0);
                    double oz = z + r.range(-3.0, 3.0);
                    int width = (int) Math.max(2.0, length * 0.45);
                    for (int w = -width / 2; w <= width / 2; w++) {
                        double sx = ox - Math.sin(a) * w;
                        double sz = oz + Math.cos(a) * w;
                        double cut = length * (1.0 - 0.25 * r.next());
                        v.limb(sx, y - 2.0, sz, sx + Math.cos(a) * cut * lean * 0.8, y + cut * (1.0 - lean * 0.5),
                                sz + Math.sin(a) * cut * lean * 0.8, 0.8, 0.5, i % 2 == 0 ? f.main : f.second);
                    }
                }
            }
            case ORB -> {
                double lift = f.shape > 0.6 ? size * r.range(1.4, 2.4) : size * r.range(0.1, 0.6);
                v.ellipsoid(x, y + lift, z, size, size, size, 0.0, r, f.main);
                v.force = true;
                v.ellipsoid(x, y + lift, z, size * 0.5, size * 0.5, size * 0.5, 0.0, r, f.second);
                v.force = false;
            }
            case TEETH -> {
                for (int i = 0, n = r.range(3, 8); i < n; i++) {
                    double ox = x + r.range(-6.0, 6.0);
                    double oz = z + r.range(-6.0, 6.0);
                    double tall = size * r.range(0.3, 1.0);
                    double lean = tall * 0.35;
                    v.limb(ox, y - 3.0, oz, ox + Math.cos(angle) * lean, y + tall, oz + Math.sin(angle) * lean,
                            1.0 + tall * 0.12, 0.3, r.chance(0.8) ? f.main : f.second);
                }
            }
            case MOUND -> {
                v.limb(x, y - 1.0, z, x, y + size, z, 1.0 + size * 0.28, 0.6, f.main);
                for (int i = 0; i < 3; i++) {
                    double a = angle + i * 2.1;
                    v.limb(x + Math.cos(a) * 1.6, y - 1.0, z + Math.sin(a) * 1.6, x + Math.cos(a) * 1.2, y + size * r.range(0.3, 0.75),
                            z + Math.sin(a) * 1.2, 1.1, 0.5, f.main);
                }
            }
            case POOL -> {
                v.force = true;
                int reach = (int) Math.ceil(size) + 1;
                for (int dx = -reach; dx <= reach; dx++) {
                    for (int dz = -reach; dz <= reach; dz++) {
                        double d = Math.sqrt(dx * dx + dz * dz) + 0.7 * Math.sin(dx * 1.3 + f.shape * 9.0) * Math.cos(dz * 1.1);
                        if (d > size + 1.0) continue;
                        boolean inside = d < size - 0.6;
                        v.set((int) x + dx, (int) y - 2, (int) z + dz, f.second);
                        v.set((int) x + dx, (int) y - 1, (int) z + dz, inside && d < size * 0.6 ? f.main : f.second);
                        v.set((int) x + dx, (int) y, (int) z + dz, inside ? f.main : f.second);
                        if (inside) {
                            for (int i = 1; i <= 2; i++) v.set((int) x + dx, (int) y + i, (int) z + dz, Blocks.AIR.defaultBlockState());
                        }
                    }
                }
                v.force = false;
            }
        }
    }
}

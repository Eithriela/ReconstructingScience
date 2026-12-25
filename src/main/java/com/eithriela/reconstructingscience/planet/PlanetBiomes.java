package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.ReconstructingScience;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The biomes of one planet: a random selection of the ones that suit its {@link PlanetType}, out of every biome that is
 * installed (vanilla, Terralith, any other mod or datapack) and this mod's own. Biomes of other mods are judged by
 * their tags, climate and name, so new worldgen mods work without changes here.
 */
public final class PlanetBiomes {
    /**
     * A biome this planet has on land.
     *
     * @param ground which of the palette's grounds covers it, or -1 if the overworld's surface rules do
     */
    public record Slot(Holder<Biome> biome, double temperature, double humidity, int ground, @Nullable CustomBiome custom) {
    }

    /** This mod's own biomes, and how much each type of planet favours them. */
    public enum CustomBiome {
        CRYO_PLAINS, GLACIAL_FRACTURE, FROST_SPIRES, FROZEN_METHANE_FLATS, RIME_DUNES, CRYOVOLCANIC_FIELD,
        LAVA_FIELDS, ASH_WASTES, OBSIDIAN_BARRENS, SULFUR_FLATS, EMBER_CRAGS, BASALT_LABYRINTH,
        REGOLITH_PLAINS, SHATTERED_HIGHLANDS, DUST_SEA, MINERAL_FLATS, CRYSTAL_BARRENS, FROSTED_BARRENS, SCORCHED_BARRENS,
        RUST_DUNES, OXIDE_HIGHLANDS, RUST_FLATS, POLAR_FROST,
        ACID_FLATS, CORRODED_HIGHLANDS, FUMAROLE_FIELDS, PRESSURE_WASTES,
        FUNGAL_FOREST, CRYSTAL_GROVE, GLOW_MARSH, PETRIFIED_REEF, ALIEN_MEADOW, TENDRIL_WOODS, SPORE_PLAINS, FROZEN_CANOPY,
        SALT_FLATS, BONE_DESERT, GLASS_DESERT;

        public final ResourceKey<Biome> key = ResourceKey.create(Registries.BIOME,
                ReconstructingScience.id(name().toLowerCase(java.util.Locale.ROOT)));

        double weight(PlanetType type, double kelvin) {
            return switch (this) {
                case CRYO_PLAINS -> type == PlanetType.ICY ? 3.0 : 0.0;
                case GLACIAL_FRACTURE -> type == PlanetType.ICY ? 3.0 : 0.0;
                case FROST_SPIRES, RIME_DUNES -> type == PlanetType.ICY ? 2.0 : 0.0;
                case FROZEN_METHANE_FLATS -> type == PlanetType.ICY ? (kelvin < 180.0 ? 3.5 : 1.0) : 0.0;
                case CRYOVOLCANIC_FIELD -> type == PlanetType.ICY ? 1.5 : 0.0;
                case LAVA_FIELDS, ASH_WASTES -> type == PlanetType.VOLCANIC ? 3.0 : 0.0;
                case OBSIDIAN_BARRENS, EMBER_CRAGS, BASALT_LABYRINTH -> type == PlanetType.VOLCANIC ? 2.0 : 0.0;
                case SULFUR_FLATS -> type == PlanetType.VOLCANIC ? 1.8 : type == PlanetType.TOXIC ? 1.5 : 0.0;
                case REGOLITH_PLAINS -> type == PlanetType.ROCKY ? 4.0 : 0.0;
                case SHATTERED_HIGHLANDS -> type == PlanetType.ROCKY ? 3.0 : type == PlanetType.MARTIAN ? 0.8 : 0.0;
                case DUST_SEA -> type == PlanetType.ROCKY ? 3.0 : 0.0;
                case MINERAL_FLATS -> type == PlanetType.ROCKY ? 2.0 : 0.0;
                case CRYSTAL_BARRENS -> type == PlanetType.ROCKY ? 1.5 : type == PlanetType.ICY ? 0.7 : 0.0;
                case FROSTED_BARRENS -> type == PlanetType.ROCKY && kelvin < 245.0 ? 3.5 : 0.0;
                case SCORCHED_BARRENS -> type == PlanetType.ROCKY && kelvin > 370.0 ? 3.5 : type == PlanetType.TOXIC ? 0.8 : 0.0;
                case RUST_DUNES -> type == PlanetType.MARTIAN ? 4.0 : 0.0;
                case OXIDE_HIGHLANDS, RUST_FLATS -> type == PlanetType.MARTIAN ? 3.0 : 0.0;
                case POLAR_FROST -> type == PlanetType.MARTIAN && kelvin < 262.0 ? 2.5 : 0.0;
                case ACID_FLATS, CORRODED_HIGHLANDS, PRESSURE_WASTES -> type == PlanetType.TOXIC ? 3.0 : 0.0;
                case FUMAROLE_FIELDS -> type == PlanetType.TOXIC ? 2.5 : type == PlanetType.VOLCANIC ? 1.0 : 0.0;
                case FUNGAL_FOREST -> of(type, PlanetType.SWAMP, 2.5, PlanetType.TERRESTRIAL, 1.2, PlanetType.TROPICAL, 1.2, PlanetType.OCEAN, 1.0);
                case CRYSTAL_GROVE -> of(type, PlanetType.ALPINE, 2.0, PlanetType.TERRESTRIAL, 1.2, PlanetType.SNOWY, 1.0, PlanetType.OCEAN, 0.6);
                case GLOW_MARSH -> of(type, PlanetType.SWAMP, 3.0, PlanetType.TROPICAL, 1.2, PlanetType.TERRESTRIAL, 0.4, PlanetType.OCEAN, 0.5);
                case PETRIFIED_REEF -> of(type, PlanetType.ARID, 1.5, PlanetType.OCEAN, 1.5, PlanetType.TROPICAL, 1.2, PlanetType.SAVANNA, 0.5);
                case ALIEN_MEADOW -> of(type, PlanetType.TERRESTRIAL, 2.0, PlanetType.SAVANNA, 2.0, PlanetType.ALPINE, 1.5, PlanetType.OCEAN, 1.2);
                case TENDRIL_WOODS -> of(type, PlanetType.TROPICAL, 2.2, PlanetType.TERRESTRIAL, 1.6, PlanetType.SWAMP, 1.6, PlanetType.OCEAN, 1.0);
                case SPORE_PLAINS -> of(type, PlanetType.SAVANNA, 2.2, PlanetType.TERRESTRIAL, 1.0, PlanetType.SWAMP, 1.2, PlanetType.ARID, 0.5);
                case FROZEN_CANOPY -> of(type, PlanetType.SNOWY, 2.5, PlanetType.FROZEN_OCEAN, 1.5, PlanetType.ALPINE, 0.8, PlanetType.ICY, 0.0);
                case SALT_FLATS, BONE_DESERT -> type == PlanetType.ARID ? 2.0 : 0.0;
                case GLASS_DESERT -> type == PlanetType.ARID ? 1.5 : 0.0;
            };
        }

        private static double of(PlanetType type, PlanetType a, double wa, PlanetType b, double wb, PlanetType c, double wc,
                                 PlanetType d, double wd) {
            return type == a ? wa : type == b ? wb : type == c ? wc : type == d ? wd : 0.0;
        }
    }

    private final List<Slot> land = new ArrayList<>();
    private final List<Slot> peaks = new ArrayList<>();
    private final List<Holder<Biome>> caves = new ArrayList<>();
    @Nullable
    private final Holder<Biome> ocean;
    @Nullable
    private final Holder<Biome> deepOcean;
    @Nullable
    private final Holder<Biome> beach;
    @Nullable
    private final Holder<Biome> river;
    private final double alienness;
    private final double peakHeight;
    private final Fbm caveNoise;
    private final PlanetTerrain terrain;

    PlanetBiomes(PlanetClimate climate, PlanetTerrain terrain, HolderLookup.RegistryLookup<Biome> registry,
                 PlanetRandom random, PlanetRandom position) {
        this.terrain = terrain;
        PlanetType type = climate.type();
        double kelvin = climate.temperature();
        this.caveNoise = new Fbm(position.fork("caveBiomes"), 150.0, 2, 0.5);
        this.peakHeight = PlanetTerrain.SEA_LEVEL + random.range(78.0, 125.0);
        // From an Earth with other continents to a planet where nothing looks familiar.
        double alien = 0.0;
        if (type.habitable()) {
            double roll = random.next();
            alien = roll < 0.35 ? 0.0 : roll < 0.75 ? random.range(0.15, 0.45) : random.range(0.6, 1.0);
        }
        this.alienness = alien;

        List<Holder.Reference<Biome>> all = registry.listElements()
                .sorted(Comparator.comparing(holder -> holder.key().location())).toList();
        List<Slot> picked = new ArrayList<>();
        int count = type.habitable() ? random.range(5, 11) : random.range(3, 6);
        int own = type.habitable() ? (int) Math.round(count * alien * random.range(0.7, 1.0))
                : Math.max(2, (int) Math.round(count * random.range(0.6, 1.0)));
        for (CustomBiome custom : random.sample(List.of(CustomBiome.values()), own, biome -> biome.weight(type, kelvin))) {
            registry.get(custom.key).ifPresent(holder -> picked.add(new Slot(holder, 0.0, 0.0, 0, custom)));
        }
        boolean strange = alien > 0.3;
        int others = Math.max(0, count - picked.size());
        for (Holder.Reference<Biome> biome : random.sample(all, others, holder -> landWeight(type, kelvin, holder, strange))) {
            picked.add(new Slot(biome, 0.0, 0.0, paintedByPalette(biome) ? 0 : -1, null));
        }
        if (picked.isEmpty()) {
            picked.add(new Slot(registry.getOrThrow(CustomBiome.REGOLITH_PLAINS.key), 0.0, 0.0, 0, CustomBiome.REGOLITH_PLAINS));
        }
        place(picked, random);

        for (Holder.Reference<Biome> biome : random.sample(all, type.habitable() ? 2 : 1,
                holder -> peakWeight(type, kelvin, holder))) {
            peaks.add(new Slot(biome, random.range(-0.5, 0.5), 0.0, paintedByPalette(biome) ? 0 : -1, null));
        }
        for (Holder.Reference<Biome> biome : random.sample(all, random.range(1, 3), holder -> caveWeight(type, holder))) {
            caves.add(biome);
        }
        if (type.habitable()) {
            this.ocean = random.weighted(all, holder -> oceanWeight(kelvin, holder, false));
            this.deepOcean = random.weighted(all, holder -> oceanWeight(kelvin, holder, true));
            this.beach = random.weighted(all, holder -> beachWeight(kelvin, holder));
            this.river = random.weighted(all, holder -> riverWeight(kelvin, holder));
        } else {
            this.ocean = this.deepOcean = this.beach = this.river = null;
        }
    }

    /** Spreads the biomes over the planet's range of temperature and humidity, in the order of their own climates. */
    private void place(List<Slot> picked, PlanetRandom random) {
        int n = picked.size();
        List<Slot> byTemperature = new ArrayList<>(picked);
        byTemperature.sort(Comparator.comparingDouble((Slot s) -> s.biome.value().getBaseTemperature())
                .thenComparing(s -> s.biome.getRegisteredName()));
        List<Slot> byHumidity = new ArrayList<>(picked);
        byHumidity.sort(Comparator.comparingDouble((Slot s) -> s.biome.value().getModifiedClimateSettings().downfall())
                .thenComparing(s -> s.biome.getRegisteredName()));
        int ground = 0;
        for (Slot slot : picked) {
            double t = n == 1 ? 0.0 : (byTemperature.indexOf(slot) + 0.5) / n * 1.3 - 0.65 + random.gaussian() * 0.06;
            double h = n == 1 ? 0.0 : (byHumidity.indexOf(slot) + 0.5) / n * 1.3 - 0.65 + random.gaussian() * 0.15;
            land.add(new Slot(slot.biome, t, h, slot.ground < 0 ? -1 : ground++, slot.custom));
        }
    }

    public List<Slot> land() {
        return land;
    }

    public List<Holder<Biome>> caves() {
        return caves;
    }

    /** 0 if every biome is one the overworld could have, 1 if none is. */
    public double alienness() {
        return alienness;
    }

    public Set<Holder<Biome>> all() {
        Set<Holder<Biome>> result = new LinkedHashSet<>();
        land.forEach(slot -> result.add(slot.biome));
        peaks.forEach(slot -> result.add(slot.biome));
        result.addAll(caves);
        for (Holder<Biome> biome : new Holder[]{ocean, deepOcean, beach, river}) if (biome != null) result.add(biome);
        return result;
    }

    /** The land biome at a column, ignoring seas, beaches and rivers. */
    public Slot slotAt(PlanetTerrain.Column column) {
        if (!peaks.isEmpty() && column.height > peakHeight && column.form != PlanetTerrain.Form.SPIRES
                && column.form != PlanetTerrain.Form.MESAS) {
            Slot best = peaks.getFirst();
            for (Slot slot : peaks) {
                if (Math.abs(slot.temperature - column.temperature) < Math.abs(best.temperature - column.temperature)) best = slot;
            }
            return best;
        }
        // Higher ground is colder.
        double t = column.temperature - Math.max(0.0, column.height - PlanetTerrain.SEA_LEVEL - 25.0) / 160.0;
        Slot best = land.getFirst();
        double nearest = Double.MAX_VALUE;
        for (Slot slot : land) {
            double distance = Mth.square(slot.temperature - t) + Mth.square(slot.humidity - column.humidity);
            if (distance < nearest) {
                nearest = distance;
                best = slot;
            }
        }
        return best;
    }

    Holder<Biome> at(int x, int y, int z) {
        PlanetTerrain.Column column = terrain.column(x, z);
        if (!caves.isEmpty() && y < column.height - 28.0 && y < 48) {
            double noise = caveNoise.at(x, y * 1.5, z);
            if (noise > 0.12) return caves.get(Math.min(caves.size() - 1, (int) ((noise - 0.12) * 4.0)));
        }
        if (terrain.sea() == PlanetTerrain.Sea.WATER && ocean != null) {
            if (column.river > 0.5 && river != null) return river;
            if (column.land < 0.0 && column.height < PlanetTerrain.SEA_LEVEL - 1.0) {
                return column.height < PlanetTerrain.SEA_LEVEL - 28.0 && deepOcean != null ? deepOcean : ocean;
            }
            if (beach != null && column.land < 0.05 && column.height < PlanetTerrain.SEA_LEVEL + 4.0) return beach;
        }
        return slotAt(column).biome;
    }

    /**
     * Whether the planet's palette covers a biome. This mod's biomes and the Nether's have no place in the overworld's
     * surface rules, which would turn them into grassland.
     */
    static boolean paintedByPalette(Holder<Biome> biome) {
        return biome.unwrapKey().map(key -> key.location().getNamespace().equals(ReconstructingScience.MODID)).orElse(false)
                || biome.is(BiomeTags.IS_NETHER);
    }

    // How well the biomes of vanilla and other mods suit a type of planet; 0 excludes them.

    private static double landWeight(PlanetType type, double kelvin, Holder.Reference<Biome> biome, boolean strange) {
        String id = biome.key().location().toString();
        String path = biome.key().location().getPath();
        if (biome.key().location().getNamespace().equals(ReconstructingScience.MODID)) return 0.0;
        if (biome.is(BiomeTags.IS_NETHER)) {
            return switch (path) {
                case "basalt_deltas" -> type == PlanetType.VOLCANIC ? 2.0 : type == PlanetType.TOXIC ? 0.7 : 0.0;
                case "soul_sand_valley" -> type == PlanetType.TOXIC ? 1.0 : type == PlanetType.VOLCANIC ? 0.6 : 0.0;
                case "crimson_forest", "warped_forest" -> strange && (type == PlanetType.TERRESTRIAL || type == PlanetType.SWAMP
                        || type == PlanetType.TROPICAL || type == PlanetType.SAVANNA) ? 4.0 : 0.0;
                default -> 0.0;
            };
        }
        if (!biome.is(BiomeTags.IS_OVERWORLD) || path.contains("cave") || path.equals("deep_dark") || path.contains("skylands")
                || biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_RIVER)
                || biome.is(BiomeTags.IS_BEACH) || is(biome, "is_cave") || path.contains("river") || path.contains("beach")
                || path.contains("shore")) {
            return 0.0;
        }
        double t = biome.value().getBaseTemperature();
        double wet = biome.value().getModifiedClimateSettings().downfall();
        boolean cold = t <= 0.15;
        boolean trees = biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.IS_JUNGLE)
                || path.contains("grove") || path.contains("forest");
        boolean desert = is(biome, "is_desert") || path.contains("desert") || path.contains("sands");
        boolean badlands = biome.is(BiomeTags.IS_BADLANDS) || path.contains("badlands") || path.contains("mesa") || path.contains("canyon") && t > 1.5;
        boolean savanna = biome.is(BiomeTags.IS_SAVANNA) || path.contains("savanna");
        boolean swamp = is(biome, "is_swamp") || path.contains("swamp") || path.contains("marsh") || path.equals("fen");
        boolean jungle = biome.is(BiomeTags.IS_JUNGLE);
        boolean mountain = biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(BiomeTags.IS_HILL) || path.contains("cliffs")
                || path.contains("highlands") || path.contains("peaks") || path.contains("spires");
        boolean volcanic = path.contains("volcan") || path.contains("basalt") || path.contains("lava") || path.contains("magma");
        boolean peak = path.contains("peaks") || is(biome, "is_mountain/peak");
        if (type == PlanetType.VOLCANIC) return volcanic ? 3.0 : 0.0;
        if (volcanic) return type == PlanetType.TOXIC ? 0.6 : 0.0;
        double climate = 0.45 + (kelvin - 288.0) * 0.022;
        double temperate = Math.exp(-Mth.square((Math.min(t, 1.6) - climate) / 0.42));
        return switch (type) {
            case ICY -> cold && !trees && !path.contains("shrubland") && !path.contains("plains") && !path.contains("islands")
                    && !path.contains("slopes") && !swamp ? 1.0 : 0.0;
            case SNOWY, FROZEN_OCEAN -> cold ? (id.contains("islands") ? 0.5 : 3.0) : t < 0.32 && !desert ? 0.6 : 0.0;
            case ALPINE -> t > 0.85 ? 0.0 : (mountain ? 3.0 : 0.4) + (biome.is(BiomeTags.IS_TAIGA) ? 1.2 : 0.0)
                    + (path.contains("meadow") || path.contains("valley") || path.contains("shield") ? 1.5 : 0.0);
            case TERRESTRIAL, OCEAN -> desert || badlands ? 0.15 * temperate : swamp || peak ? 0.6 * temperate : 3.0 * temperate;
            case TROPICAL -> jungle ? 4.0 : path.contains("mangrove") || path.equals("mirage_isles") ? 1.5 : t > 0.6 && wet > 0.75 ? 1.0 : 0.0;
            case SWAMP -> swamp ? 7.0 : wet >= 0.8 && t > 0.2 && t < 1.0 && !mountain ? 0.35 : path.contains("mushroom") ? 1.5 : 0.0;
            case SAVANNA -> savanna ? 4.0 : badlands ? 0.4 : t >= 0.8 && t <= 1.5 && wet < 0.55 ? 2.0 : 0.0;
            case ARID -> desert ? 3.5 : badlands ? 2.5 : savanna ? 0.25 : 0.0;
            case MARTIAN -> badlands && !path.contains("wooded") && !cold && !savanna ? 1.5 : path.equals("desert_spires") ? 0.8 : 0.0;
            case ROCKY -> path.equals("stony_peaks") ? 0.5 : 0.0;
            case TOXIC, VOLCANIC -> 0.0;
        };
    }

    private static double peakWeight(PlanetType type, double kelvin, Holder.Reference<Biome> biome) {
        String path = biome.key().location().getPath();
        if (!biome.is(BiomeTags.IS_OVERWORLD) || !(path.contains("peaks") || is(biome, "is_mountain/peak"))) return 0.0;
        double t = biome.value().getBaseTemperature();
        boolean volcanic = path.contains("volcan");
        return switch (type) {
            case VOLCANIC -> volcanic ? 1.0 : 0.0;
            case ICY, SNOWY, FROZEN_OCEAN -> t < 0.15 ? 1.0 : 0.0;
            case ALPINE, TERRESTRIAL, OCEAN -> volcanic ? 0.0 : kelvin > 292.0 == t > 0.3 ? 1.0 : 0.3;
            case TROPICAL, SAVANNA, ARID, SWAMP -> !volcanic && t > 0.5 ? 1.0 : 0.0;
            // Lifeless planets keep their own ground up to the top.
            default -> 0.0;
        };
    }

    private static double caveWeight(PlanetType type, Holder.Reference<Biome> biome) {
        String path = biome.key().location().getPath();
        if (!biome.is(BiomeTags.IS_OVERWORLD) || !(path.contains("cave") || is(biome, "is_cave") || path.equals("deep_dark"))) return 0.0;
        boolean living = path.contains("lush") || path.contains("fungal") || path.contains("jungle") || path.contains("infested");
        return switch (type) {
            case ICY -> path.contains("frostfire") ? 1.0 : 0.0;
            case VOLCANIC, TOXIC -> path.contains("mantle") || path.contains("thermal") ? 1.0 : 0.0;
            case ROCKY, MARTIAN -> path.contains("dripstone") ? 0.3 : 0.0;
            default -> path.contains("mantle") ? 0.3 : path.equals("deep_dark") ? 0.4 : living ? 1.6 : 1.0;
        };
    }

    private static double oceanWeight(double kelvin, Holder.Reference<Biome> biome, boolean deep) {
        if (!biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_DEEP_OCEAN)) return 0.0;
        String path = biome.key().location().getPath();
        if (path.contains("deep") != deep) return 0.0;
        double warmth = path.contains("frozen") ? 245.0 : path.contains("cold") ? 272.0 : path.contains("lukewarm") ? 297.0
                : path.contains("warm") ? 310.0 : 285.0;
        return Math.exp(-Mth.square((warmth - Mth.clamp(kelvin, 245.0, 310.0)) / 9.0));
    }

    private static double beachWeight(double kelvin, Holder.Reference<Biome> biome) {
        String path = biome.key().location().getPath();
        if (!biome.is(BiomeTags.IS_BEACH) && !path.contains("beach") && !path.equals("stony_shore")) return 0.0;
        boolean snowy = biome.value().getBaseTemperature() < 0.15;
        return snowy == kelvin < 264.0 ? 1.0 : 0.0;
    }

    private static double riverWeight(double kelvin, Holder.Reference<Biome> biome) {
        String path = biome.key().location().getPath();
        if (!biome.is(BiomeTags.IS_RIVER) && !path.contains("river")) return 0.0;
        double t = biome.value().getBaseTemperature();
        double wanted = Mth.clamp((kelvin - 262.0) / 45.0, 0.0, 1.5);
        return (t < 0.15) == kelvin < 264.0 ? Math.exp(-Math.abs(t - wanted)) : 0.0;
    }

    /** Whether a biome has the common tag {@code c:<name>}. */
    private static boolean is(Holder<Biome> biome, String name) {
        return biome.is(TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", name)));
    }

    static boolean isDesertLike(Holder<Biome> biome) {
        return biome.is(Biomes.DESERT) || biome.is(BiomeTags.IS_BADLANDS);
    }
}

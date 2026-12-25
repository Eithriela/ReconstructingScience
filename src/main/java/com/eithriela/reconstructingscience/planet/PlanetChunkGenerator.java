package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.mixin.ChunkGeneratorAccessor;
import com.eithriela.reconstructingscience.planet.site.Canvas;
import com.eithriela.reconstructingscience.planet.site.Sites;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.Lazy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Generates one planet's dimension. Built on vanilla's noise generator, so structures, caves, fluids and other mods'
 * biomes and features work as they do in the overworld; the planet's {@link PlanetProfile} supplies the terrain,
 * biomes, ground, ores, plants and structures.
 */
public final class PlanetChunkGenerator extends NoiseBasedChunkGenerator {
    /** Never read: see {@link PlanetBiomeSource#CODEC}. */
    public static final MapCodec<PlanetChunkGenerator> CODEC = Codec.STRING.<PlanetChunkGenerator>flatXmap(
            id -> DataResult.error(() -> "Planet " + id + " can only be created from its celestial body"),
            generator -> DataResult.success(generator.profile.body().location().toString())).fieldOf("planet");

    private final PlanetProfile profile;
    private final SurfacePainter painter;
    private final PlanetDecorator decorator;

    private PlanetChunkGenerator(PlanetProfile profile, PlanetBiomeSource biomes, NoiseGeneratorSettings settings,
                                 SurfacePainter painter, PlanetDecorator decorator) {
        super(biomes, Holder.direct(settings));
        this.profile = profile;
        this.painter = painter;
        this.decorator = decorator;
    }

    static PlanetChunkGenerator create(PlanetProfile profile, RegistryAccess registries, SurfacePainter painter,
                                       PlanetDecorator decorator) {
        PlanetTerrain terrain = profile.terrain();
        BlockState fluid = switch (terrain.sea()) {
            case WATER -> Blocks.WATER.defaultBlockState();
            case LAVA -> Blocks.LAVA.defaultBlockState();
            case NONE -> Blocks.AIR.defaultBlockState();
        };
        // The overworld's own rules, with whatever Terralith and other mods add to them.
        SurfaceRules.RuleSource rules = registries.registryOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(NoiseGeneratorSettings.OVERWORLD).surfaceRule();
        // Vanilla's aquifers keep caves dry below sea level except where they meet an underground lake.
        boolean aquifers = terrain.sea() == PlanetTerrain.Sea.WATER;
        NoiseGeneratorSettings settings = new NoiseGeneratorSettings(
                NoiseSettings.create(PlanetTerrain.MIN_Y, PlanetTerrain.HEIGHT, 1, 2), profile.palette().rock(), fluid,
                router(terrain, registries.lookupOrThrow(Registries.NOISE)), rules, List.of(), PlanetTerrain.SEA_LEVEL,
                false, aquifers, false, false);
        PlanetBiomeSource source = new PlanetBiomeSource(profile.body().location().toString(), profile.biomes());
        PlanetChunkGenerator generator = new PlanetChunkGenerator(profile, source, settings, painter, decorator);
        generator.chooseFeatures();
        return generator;
    }

    private static NoiseRouter router(PlanetTerrain terrain, HolderLookup<NormalNoise.NoiseParameters> noises) {
        DensityFunction zero = DensityFunctions.zero();
        return new NoiseRouter(
                DensityFunctions.noise(noises.getOrThrow(Noises.AQUIFER_BARRIER), 0.5),
                DensityFunctions.noise(noises.getOrThrow(Noises.AQUIFER_FLUID_LEVEL_FLOODEDNESS), 0.67),
                DensityFunctions.noise(noises.getOrThrow(Noises.AQUIFER_FLUID_LEVEL_SPREAD), 0.7142857142857143),
                DensityFunctions.noise(noises.getOrThrow(Noises.AQUIFER_LAVA)),
                zero, zero, zero, zero, zero, zero,
                new PlanetDensity(terrain, true),
                DensityFunctions.interpolated(new PlanetDensity(terrain, false)),
                zero, zero, zero);
    }

    /**
     * The features of the planet's biomes, without ores (the planet has its own) and, on planets without life, without
     * plants, water and everything else that needs it. The order of features that vanilla needs is worked out here, so
     * the first chunk does not have to wait for it.
     */
    private void chooseFeatures() {
        boolean life = profile.climate().type().habitable();
        Map<Holder<Biome>, BiomeGenerationSettings> settings = new HashMap<>();
        List<Holder<Biome>> biomes = new ArrayList<>(biomeSource.possibleBiomes());
        for (Holder<Biome> biome : biomes) settings.put(biome, filter(biome.value().getGenerationSettings(), life));
        List<FeatureSorter.StepFeatureData> features;
        try {
            features = sort(biomes, settings);
        } catch (IllegalStateException e) {
            // Two biomes that never meet in the overworld want the same features in a different order. Leave out the
            // features of the biomes that do not fit in with the others.
            List<Holder<Biome>> fitting = new ArrayList<>();
            for (Holder<Biome> biome : biomes) {
                fitting.add(biome);
                try {
                    sort(fitting, settings);
                } catch (IllegalStateException conflict) {
                    ReconstructingScience.LOGGER.debug("Planet {} leaves out the features of {}: their order conflicts",
                            profile.body().location(), biome.getRegisteredName());
                    settings.put(biome, new BiomeGenerationSettings.PlainBuilder().build());
                }
            }
            features = sort(biomes, settings);
        }
        List<FeatureSorter.StepFeatureData> sorted = features;
        ChunkGeneratorAccessor accessor = (ChunkGeneratorAccessor) (Object) this;
        accessor.reconstructingscience$setGenerationSettingsGetter(
                biome -> settings.getOrDefault(biome, BiomeGenerationSettings.EMPTY));
        accessor.reconstructingscience$setFeaturesPerStep(Lazy.of(() -> sorted));
    }

    private static List<FeatureSorter.StepFeatureData> sort(List<Holder<Biome>> biomes,
                                                            Map<Holder<Biome>, BiomeGenerationSettings> settings) {
        return FeatureSorter.buildFeaturesPerStep(List.copyOf(biomes), biome -> settings.get(biome).features(), true);
    }

    private static BiomeGenerationSettings filter(BiomeGenerationSettings original, boolean life) {
        BiomeGenerationSettings.PlainBuilder builder = new BiomeGenerationSettings.PlainBuilder();
        for (GenerationStep.Carving step : GenerationStep.Carving.values()) {
            original.getCarvers(step).forEach(carver -> builder.addCarver(step, carver));
        }
        GenerationStep.Decoration[] steps = GenerationStep.Decoration.values();
        for (int i = 0; i < original.features().size() && i < steps.length; i++) {
            GenerationStep.Decoration step = steps[i];
            if (!life && (step == GenerationStep.Decoration.VEGETAL_DECORATION || step == GenerationStep.Decoration.LAKES
                    || step == GenerationStep.Decoration.FLUID_SPRINGS)) {
                continue;
            }
            for (Holder<PlacedFeature> feature : original.features().get(i)) {
                if (!isOre(feature.value())) builder.addFeature(step, feature);
            }
        }
        return builder.build();
    }

    private static boolean isOre(PlacedFeature feature) {
        return feature.getFeatures().anyMatch(configured -> configured.config() instanceof OreConfiguration ore
                && ore.targetStates.stream().anyMatch(target -> target.state.is(Tags.Blocks.ORES)));
    }

    public PlanetProfile profile() {
        return profile;
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public boolean stable(ResourceKey<NoiseGeneratorSettings> settings) {
        return false;
    }

    /** None: a planet has its own {@link com.eithriela.reconstructingscience.planet.site.Sites}. */
    @Override
    public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> structureSets, RandomState randomState,
                                                    long seed) {
        return ChunkGeneratorStructureState.createForFlat(randomState, seed, biomeSource, Stream.empty());
    }

    @Override
    public void buildSurface(WorldGenRegion level, StructureManager structureManager, RandomState random, ChunkAccess chunk) {
        if (painter.needsRules(chunk)) super.buildSurface(level, structureManager, random, chunk);
        painter.paint(level, chunk);
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        List<Canvas> sites = profile.sites().stamp(level, chunk);
        super.applyBiomeDecoration(level, chunk, structureManager);
        decorator.decorate(level, chunk, sites);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
        PlanetClimate climate = profile.climate();
        info.add(String.format(java.util.Locale.ROOT, "Planet %s: %s, %.0f K, %.2f g", profile.body().location().getPath(),
                climate.type().getSerializedName(), climate.temperature(), climate.gravity()));
        info.add("Landforms " + profile.terrain().forms() + ", here "
                + profile.terrain().column(pos.getX(), pos.getZ()).form());
        List<Sites.Plan> sites = profile.sites().nearest(pos, 1);
        if (!sites.isEmpty()) {
            info.add("Nearest site " + sites.getFirst().culture().kind() + " at " + sites.getFirst().x() + ", " + sites.getFirst().z());
        }
    }

    Set<Holder<Biome>> biomes() {
        return biomeSource.possibleBiomes();
    }
}

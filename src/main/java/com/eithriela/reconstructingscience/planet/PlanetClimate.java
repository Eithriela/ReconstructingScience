package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.space.BodyAppearance;
import com.eithriela.reconstructingscience.space.CelestialBody;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What a planet is like, worked out from its celestial body alone, so the server and the client agree on it without
 * sending anything: its temperature (from its distance to its stars and their light, and its atmosphere), its
 * {@link PlanetType} and its colours.
 *
 * @param body        the planet's id in the celestial body registry
 * @param temperature surface temperature in kelvin; the overworld's planet is 288
 * @param starlight   relative to what the overworld's planet gets
 * @param atmosphere  density relative to the overworld's planet; 0 has none
 * @param gravity     surface gravity in g
 * @param swatches    the main colours of the planet's texture
 */
public record PlanetClimate(ResourceLocation body, long seed, PlanetType type, double temperature, double starlight,
                            double atmosphere, double gravity, List<TexturePalette.Swatch> swatches, Colours colours) {
    /** Distance at which a star of luminosity 1 gives as much light as the overworld gets. */
    private static final double REFERENCE_DISTANCE = 40_000.0;
    private static final double REFERENCE_TEMPERATURE = 288.0;

    /**
     * The planet's colours on the client, packed RGB. {@code plantTint} is how strongly grass and leaves take the
     * planet's colours instead of their biome's (0 to 1).
     */
    public record Colours(int sky, int fog, int grass, int foliage, int water, int waterFog, double plantTint,
                          double airTint) {
    }

    /** Whether the air is too thin for clouds and a bright sky: such a planet has the black sky of space. */
    public boolean airless() {
        return atmosphere < 0.2;
    }

    /** The body whose generated surface is {@code dimension}, if any. */
    @Nullable
    public static ResourceKey<CelestialBody> planetOf(Registry<CelestialBody> bodies, ResourceKey<Level> dimension) {
        for (var entry : bodies.entrySet()) {
            Optional<CelestialBody.Surface> surface = entry.getValue().surface();
            if (surface.isPresent() && surface.get().worldgen().isPresent()
                    && surface.get().dimension().equals(dimension)) {
                return entry.getKey();
            }
        }
        return null;
    }

    /** Slow the first time for each texture: call it off the main thread. */
    public static PlanetClimate of(Registry<CelestialBody> bodies, ResourceKey<CelestialBody> key) {
        CelestialBody body = bodies.getOrThrow(key);
        PlanetWorldgen worldgen = body.surface().flatMap(CelestialBody.Surface::worldgen)
                .orElse(new PlanetWorldgen(key.location().hashCode(), Optional.empty()));
        double starlight = 0.0;
        for (CelestialBody star : bodies) {
            if (star.kind() != CelestialBody.Kind.STAR || !star.dimension().equals(body.dimension())) continue;
            double distance = Math.max(1.0, star.position().distanceTo(body.position()));
            starlight += star.luminosity() * Mth.square(REFERENCE_DISTANCE / distance);
        }
        BodyAppearance appearance = body.resolvedAppearance();
        double atmosphere = appearance.atmosphere().map(BodyAppearance.Atmosphere::density)
                .orElse(0.0);
        // Thick air keeps heat in; the overworld's own greenhouse effect is part of the reference temperature.
        double greenhouse = atmosphere > 1.0 ? 1.0 + 0.18 * Math.min(atmosphere - 1.0, 3.0) : 1.0;
        double temperature = REFERENCE_TEMPERATURE * Math.pow(Math.max(starlight, 1.0e-6), 0.25) * greenhouse;

        Rgb base = colour(appearance.color());
        Optional<ResourceLocation> texture = appearance.texture();
        List<TexturePalette.Swatch> swatches = TexturePalette.of(texture, base);
        PlanetType type = worldgen.type().orElseGet(() -> classify(texture.map(ResourceLocation::getPath).orElse(""),
                temperature, atmosphere, swatches));
        Colours colours = colours(type, new PlanetRandom(worldgen.seed()).fork("colours"), swatches,
                appearance.atmosphere().map(a -> colour(a.color())).orElse(base), atmosphere);
        return new PlanetClimate(key.location(), worldgen.seed(), type, temperature, starlight, atmosphere,
                body.surfaceGravity() / 11.0, swatches, colours);
    }

    private static Rgb colour(Vec3 color) {
        return new Rgb(color.x, color.y, color.z);
    }

    /** By what the texture shows if its name says so, otherwise by temperature, air and colour. */
    private static PlanetType classify(String texture, double temperature, double atmosphere,
                                       List<TexturePalette.Swatch> swatches) {
        String name = texture.substring(texture.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (name.contains("snowyocean")) return PlanetType.FROZEN_OCEAN;
        if (name.contains("snow")) return PlanetType.SNOWY;
        if (name.contains("ice") || name.contains("icy") || name.contains("frozen")) return PlanetType.ICY;
        if (name.contains("volcan") || name.contains("lava")) return PlanetType.VOLCANIC;
        if (name.contains("venus") || name.contains("toxic")) return PlanetType.TOXIC;
        if (name.contains("mars") || name.contains("martian")) return PlanetType.MARTIAN;
        if (name.contains("rock") || name.contains("barren") || name.contains("moon")) return PlanetType.ROCKY;
        if (name.contains("alpine")) return PlanetType.ALPINE;
        if (name.contains("savann")) return PlanetType.SAVANNA;
        if (name.contains("swamp")) return PlanetType.SWAMP;
        if (name.contains("tropic") || name.contains("jungle")) return PlanetType.TROPICAL;
        if (name.contains("arid") || name.contains("desert")) return PlanetType.ARID;
        if (name.contains("ocean")) return PlanetType.OCEAN;
        if (name.contains("terrestrial") || name.contains("earth")) return PlanetType.TERRESTRIAL;

        if (temperature > 450.0) return atmosphere > 1.5 ? PlanetType.TOXIC : PlanetType.VOLCANIC;
        if (atmosphere < 0.4) {
            if (temperature < 170.0) return PlanetType.ICY;
            double hue = swatches.getFirst().color().hue();
            boolean rusty = swatches.getFirst().color().saturation() > 0.4 && (hue < 0.12 || hue > 0.95);
            return rusty ? PlanetType.MARTIAN : PlanetType.ROCKY;
        }
        if (temperature < 230.0) return PlanetType.ICY;
        if (temperature < 262.0) return PlanetType.SNOWY;
        double blue = 0.0;
        for (TexturePalette.Swatch swatch : swatches) {
            double hue = swatch.color().hue();
            if (hue > 0.5 && hue < 0.72 && swatch.color().saturation() > 0.3) blue += swatch.share();
        }
        if (blue > 0.8) return PlanetType.OCEAN;
        if (temperature > 335.0) return atmosphere > 1.5 ? PlanetType.TOXIC : PlanetType.ARID;
        if (temperature > 312.0) return PlanetType.SAVANNA;
        return PlanetType.TERRESTRIAL;
    }

    private static Colours colours(PlanetType type, PlanetRandom random, List<TexturePalette.Swatch> swatches, Rgb air,
                                   double density) {
        // The sky: the colour of the atmosphere, darker the thinner the air is, black without any.
        double thickness = 1.0 - Math.exp(-2.2 * density);
        Rgb sky = air.withValue(Mth.clamp(0.35 + 0.65 * air.value(), 0.0, 1.0)).mix(Rgb.WHITE, 0.12);
        if (type.habitable() && random.chance(0.35)) {
            sky = Rgb.hsv(sky.hue() + random.gaussian() * 0.12, sky.saturation(), sky.value());
        }
        sky = sky.scale(Mth.lerp(thickness, 0.015, 1.0));
        Rgb haze = switch (type) {
            case ICY, SNOWY, FROZEN_OCEAN -> new Rgb(0.82, 0.88, 0.95);
            case MARTIAN -> new Rgb(0.80, 0.58, 0.42);
            case TOXIC -> new Rgb(0.78, 0.66, 0.38);
            case VOLCANIC -> new Rgb(0.36, 0.26, 0.24);
            case ROCKY -> new Rgb(0.25, 0.25, 0.27);
            default -> new Rgb(0.75, 0.84, 0.98);
        };
        Rgb fog = sky.mix(haze.scale(Mth.lerp(thickness, 0.05, 1.0)), type.habitable() ? 0.55 : 0.65);

        // Plants: the greenest large area of the texture, or, on some planets, something not green at all.
        Rgb plants = null;
        double best = 0.0;
        for (TexturePalette.Swatch swatch : swatches) {
            Rgb color = swatch.color();
            double hue = color.hue();
            if (hue < 0.09 || hue > 0.47) continue;
            double score = color.saturation() * Math.sqrt(swatch.share());
            if (score > best) {
                best = score;
                plants = color;
            }
        }
        double tint;
        Rgb grass;
        if (type.habitable() && random.chance(0.28)) {
            grass = Rgb.hsv(random.next(), random.range(0.35, 0.75), random.range(0.6, 0.95));
            tint = random.range(0.7, 0.95);
        } else if (plants != null) {
            grass = Rgb.hsv(plants.hue() + random.gaussian() * 0.03, Mth.clamp(plants.saturation() * 1.05, 0.25, 0.7),
                    random.range(0.62, 0.85));
            tint = random.range(0.4, 0.8);
        } else {
            grass = Rgb.hsv(random.range(0.12, 0.45), random.range(0.3, 0.6), random.range(0.55, 0.85));
            tint = random.range(0.3, 0.8);
        }
        Rgb foliage = Rgb.hsv(grass.hue() + random.gaussian() * (random.chance(0.25) ? 0.15 : 0.03),
                grass.saturation() * random.range(0.9, 1.25), grass.value() * random.range(0.75, 1.0));

        // Water: the bluest area of the texture, shifted a little; now and then a strange colour.
        Rgb water = new Rgb(0.25, 0.46, 0.89);
        for (TexturePalette.Swatch swatch : swatches) {
            double hue = swatch.color().hue();
            if (hue > 0.44 && hue < 0.75 && swatch.color().saturation() > 0.3) {
                water = Rgb.hsv(hue, Math.min(0.85, swatch.color().saturation() * 1.1), 0.85);
                break;
            }
        }
        if (random.chance(type.habitable() ? 0.2 : 0.5)) {
            water = Rgb.hsv(random.next(), random.range(0.4, 0.8), random.range(0.55, 0.9));
        } else {
            water = Rgb.hsv(water.hue() + random.gaussian() * 0.035, water.saturation(), water.value());
        }
        return new Colours(sky.packed(), fog.packed(), grass.packed(), foliage.packed(), water.packed(),
                water.scale(0.3).packed(), tint, type.habitable() ? 0.8 : 1.0);
    }
}

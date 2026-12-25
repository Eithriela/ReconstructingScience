package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.planet.PlanetClimate;
import com.eithriela.reconstructingscience.space.CelestialBody;
import com.eithriela.reconstructingscience.space.ModSpace;
import net.minecraft.Util;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.FastColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Colours the sky, fog, water, grass and leaves of the generated planet the player is on. The biomes there belong to
 * vanilla and other mods, so their colours are blended with the planet's as the client asks for them
 * ({@code mixin/BiomeColourMixin}).
 */
public final class PlanetSky {
    /** The planet the client's level is on; {@code null} elsewhere. Read by the threads that mesh chunks. */
    @Nullable
    private static volatile PlanetClimate.Colours current;
    private static final Map<ResourceKey<Level>, Optional<ResourceKey<CelestialBody>>> planets = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<CelestialBody>, CompletableFuture<PlanetClimate>> climates = new ConcurrentHashMap<>();

    private PlanetSky() {
    }

    private static Optional<ResourceKey<CelestialBody>> planet(Level level) {
        return planets.computeIfAbsent(level.dimension(), dimension -> level.registryAccess()
                .registry(ModSpace.CELESTIAL_BODY).map(bodies -> PlanetClimate.planetOf(bodies, dimension)));
    }

    /** Whether {@code level} is the surface of a generated planet. */
    public static boolean isPlanet(Level level) {
        return planet(level).isPresent();
    }

    private static CompletableFuture<PlanetClimate> climate(Registry<CelestialBody> bodies, ResourceKey<CelestialBody> key) {
        return climates.computeIfAbsent(key, k -> CompletableFuture.supplyAsync(() -> PlanetClimate.of(bodies, k), Util.backgroundExecutor()));
    }

    /** The client got a new level. In space, the planets there are worked out in advance: it takes a few milliseconds. */
    public static void onLevelLoad(ClientLevel level) {
        Registry<CelestialBody> bodies = level.registryAccess().registry(ModSpace.CELESTIAL_BODY).orElse(null);
        if (bodies == null) {
            current = null;
            return;
        }
        current = planet(level).map(key -> climate(bodies, key).join().colours()).orElse(null);
        if (!ModSpace.isSpace(level)) return;
        for (var entry : bodies.entrySet()) {
            CelestialBody body = entry.getValue();
            if (body.dimension().equals(level.dimension()) && body.surface().filter(s -> s.worldgen().isPresent()).isPresent()) {
                climate(bodies, entry.getKey());
            }
        }
    }

    public static void reset() {
        current = null;
        planets.clear();
        climates.clear();
    }

    public static int sky(int biome) {
        PlanetClimate.Colours colours = current;
        return colours == null ? biome : blend(biome, colours.sky(), colours.airTint());
    }

    public static int fog(int biome) {
        PlanetClimate.Colours colours = current;
        return colours == null ? biome : blend(biome, colours.fog(), colours.airTint());
    }

    public static int water(int biome) {
        PlanetClimate.Colours colours = current;
        return colours == null ? biome : blend(biome, colours.water(), 0.8);
    }

    public static int waterFog(int biome) {
        PlanetClimate.Colours colours = current;
        return colours == null ? biome : blend(biome, colours.waterFog(), 0.8);
    }

    public static int grass(int biome) {
        PlanetClimate.Colours colours = current;
        return colours == null ? biome : blend(biome, colours.grass(), colours.plantTint());
    }

    public static int foliage(int biome) {
        PlanetClimate.Colours colours = current;
        return colours == null ? biome : blend(biome, colours.foliage(), colours.plantTint());
    }

    private static int blend(int from, int to, double amount) {
        return FastColor.ARGB32.lerp((float) amount, from | 0xFF000000, to | 0xFF000000) & 0xFFFFFF;
    }

    /** The sky of planets without life: nothing to make clouds of. Otherwise like the overworld's. */
    public static final class BarrenEffects extends DimensionSpecialEffects {
        public BarrenEffects() {
            super(Float.NaN, true, SkyType.NORMAL, false, false);
        }

        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 fogColor, float brightness) {
            return fogColor.multiply(brightness * 0.94F + 0.06F, brightness * 0.94F + 0.06F, brightness * 0.91F + 0.09F);
        }

        @Override
        public boolean isFoggyAt(int x, int y) {
            return false;
        }
    }
}

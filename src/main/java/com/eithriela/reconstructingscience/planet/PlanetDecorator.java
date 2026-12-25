package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.planet.site.Canvas;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.List;

/** Adds a planet's own ores, rock formations and plants to a chunk, after its biomes' features and structures. */
final class PlanetDecorator {
    private final PlanetProfile profile;

    PlanetDecorator(PlanetProfile profile) {
        this.profile = profile;
    }

    void decorate(WorldGenLevel level, ChunkAccess chunk, List<Canvas> sites) {
        int x = chunk.getPos().x;
        int z = chunk.getPos().z;
        PlanetRandom random = new PlanetRandom(PlanetRandom.hash(profile.levelSeed(), x, z));
        profile.ores().generate(level, chunk, random.fork("ores"));
        Site site = new Site(level, chunk, profile.terrain(), new Voxels.World(level, x, z), sites);
        profile.formations().generate(site, random.fork("formations"));
        profile.flora().generate(site, random.fork("flora"));
    }
}

package com.eithriela.reconstructingscience.planet;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/** Gives a planet's terrain to vanilla's noise generator. */
record PlanetDensity(PlanetTerrain terrain, boolean preliminary) implements DensityFunction.SimpleFunction {
    /** Never used: planets are not serialized (see {@link PlanetBiomeSource#CODEC}). */
    private static final KeyDispatchDataCodec<PlanetDensity> CODEC = KeyDispatchDataCodec.of(
            Codec.STRING.<PlanetDensity>flatXmap(id -> DataResult.error(() -> "Planet terrain cannot be read"),
                    density -> DataResult.success("planet")).fieldOf("planet"));

    @Override
    public double compute(FunctionContext context) {
        int x = context.blockX();
        int z = context.blockZ();
        PlanetTerrain.Column column = terrain.column(x, z);
        // The preliminary surface is only the height of the column, without overhangs, islands or caves. The offset
        // makes it cross vanilla's threshold (0.39) at the surface.
        if (preliminary) return Math.max(-1.0, Math.min(1.0, (column.height - context.blockY()) / 24.0 + 0.39));
        return terrain.density(column, x, context.blockY(), z);
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        provider.fillAllDirectly(array, this);
    }

    @Override
    public double minValue() {
        return -1.0;
    }

    @Override
    public double maxValue() {
        return 1.0;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}

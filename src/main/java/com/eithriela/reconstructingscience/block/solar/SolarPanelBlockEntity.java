package com.eithriela.reconstructingscience.block.solar;

import com.eithriela.reconstructingscience.Config;
import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.space.ModSpace;
import com.eithriela.reconstructingscience.space.SolarFlux;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Generates FE from starlight and pushes it into energy receivers on all six sides (and lets them pull it).
 * <p>
 * The output is {@code Config.SOLAR_PANEL_OVERWORLD_POWER} (40 FE/t) times the starlight relative to the overworld
 * ({@link SolarFlux}). It is worked out once, on the first tick after placement, and saved with the block. It is only
 * worked out again if the panel turns up in another dimension (a ship that travelled to space, landed or warped).
 * <p>
 * In space it always generates. Elsewhere it needs daytime: the sun above the horizon.
 */
public class SolarPanelBlockEntity extends BlockEntity {
    private static final int CAPACITY = 10_000;
    private static final String TAG_ENERGY = "energy";
    private static final String TAG_POWER = "power";
    private static final String TAG_REMAINDER = "remainder";
    private static final String TAG_DIMENSION = "computedIn";

    private final EnergyStorage energy = new EnergyStorage(CAPACITY, 0, CAPACITY) {
        @Override
        public int extractEnergy(int toExtract, boolean simulate) {
            int extracted = super.extractEnergy(toExtract, simulate);
            if (extracted > 0 && !simulate) setChanged();
            return extracted;
        }
    };

    /** FE per tick while lit; may be fractional, the fraction carries over in {@link #remainder}. */
    private double power;
    private double remainder;
    /** The dimension {@link #power} was worked out in, or {@code null} before it is worked out. */
    @Nullable
    private ResourceKey<Level> computedIn;

    @SuppressWarnings("unchecked")
    private final BlockCapabilityCache<IEnergyStorage, Direction>[] neighbours = new BlockCapabilityCache[6];

    public SolarPanelBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SOLAR_PANEL.get(), pos, state);
    }

    /** The energy storage exposed on every side. Extract only. */
    public IEnergyStorage getEnergyStorage() {
        return energy;
    }

    /** FE per tick while the panel is lit. */
    public double getPower() {
        return power;
    }

    void serverTick() {
        if (!(level instanceof ServerLevel serverLevel)) return;

        if (!serverLevel.dimension().equals(computedIn)) {
            computedIn = serverLevel.dimension();
            power = Config.SOLAR_PANEL_OVERWORLD_POWER.get() * SolarFlux.relativeAt(serverLevel, worldPosition);
            remainder = 0.0;
            setChanged();
        }

        if (power > 0.0 && isLit(serverLevel)) {
            remainder += power;
            int whole = (int) remainder;
            if (whole > 0) {
                remainder -= whole;
                energy.receiveEnergy(whole, false);
                setChanged();
            }
        }

        if (energy.getEnergyStored() > 0) pushToNeighbours(serverLevel);
    }

    /** Space is always lit; anywhere else the sun has to be above the horizon. */
    private static boolean isLit(ServerLevel level) {
        if (ModSpace.isSpace(level)) return true;
        // Celestial angle 0 is noon and 0.5 midnight, so the sun is up while its cosine is positive.
        return Mth.cos(level.getTimeOfDay(1.0f) * Mth.TWO_PI) > 0.0f;
    }

    private void pushToNeighbours(ServerLevel level) {
        for (Direction side : Direction.values()) {
            BlockCapabilityCache<IEnergyStorage, Direction> cache = neighbours[side.ordinal()];
            if (cache == null) {
                cache = BlockCapabilityCache.create(Capabilities.EnergyStorage.BLOCK, level,
                        worldPosition.relative(side), side.getOpposite());
                neighbours[side.ordinal()] = cache;
            }
            IEnergyStorage target = cache.getCapability();
            if (target == null || !target.canReceive()) continue;
            int offered = energy.extractEnergy(CAPACITY, true);
            if (offered <= 0) return;
            int accepted = target.receiveEnergy(offered, false);
            if (accepted > 0) energy.extractEnergy(accepted, false);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        Arrays.fill(neighbours, null);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(TAG_ENERGY, energy.getEnergyStored());
        tag.putDouble(TAG_POWER, power);
        tag.putDouble(TAG_REMAINDER, remainder);
        if (computedIn != null) tag.putString(TAG_DIMENSION, computedIn.location().toString());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.deserializeNBT(registries, IntTag.valueOf(
                Mth.clamp(tag.getInt(TAG_ENERGY), 0, CAPACITY)));
        power = tag.getDouble(TAG_POWER);
        remainder = tag.getDouble(TAG_REMAINDER);
        ResourceLocation id = tag.contains(TAG_DIMENSION) ? ResourceLocation.tryParse(tag.getString(TAG_DIMENSION)) : null;
        computedIn = id == null ? null : ResourceKey.create(Registries.DIMENSION, id);
    }
}

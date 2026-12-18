package com.eithriela.reconstructingscience.block.solar;

import com.eithriela.reconstructingscience.Config;
import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.space.ModSpace;
import com.eithriela.reconstructingscience.space.SolarFlux;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.utility.CreateLang;
import net.createmod.catnip.lang.Lang;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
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
import java.util.List;

/**
 * Generates FE from starlight and pushes it into energy receivers on all six sides (and lets them pull it).
 * <p>
 * The output is {@code Config.SOLAR_PANEL_OVERWORLD_POWER} (40 FE/t) times the starlight relative to the overworld
 * ({@link SolarFlux}). It is worked out once, on the first tick after placement, and saved with the block. It is only
 * worked out again if the panel turns up in another dimension (a ship that travelled to space, landed or warped).
 * <p>
 * In space it always generates. Elsewhere it needs daytime: the sun above the horizon.
 * <p>
 * Right-clicking it with an empty hand works the output out again for where it is now ({@link #recalculate}). With
 * Create's goggles on, looking at it shows the output ({@link #addToGoggleTooltip}); the output is synced to clients
 * for that.
 */
public class SolarPanelBlockEntity extends BlockEntity implements IHaveGoggleInformation {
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

        if (!serverLevel.dimension().equals(computedIn)) recalculate(serverLevel);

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

    /**
     * Works the output out for the panel's current position: on a Sable ship in space, where the ship is now. Called
     * on the first tick, when the panel turns up in another dimension, and when a player right-clicks it.
     */
    public void recalculate(ServerLevel serverLevel) {
        computedIn = serverLevel.dimension();
        power = Config.SOLAR_PANEL_OVERWORLD_POWER.get() * SolarFlux.relativeAt(serverLevel, worldPosition);
        remainder = 0.0;
        setChanged();
        // Clients show the output on the goggles.
        serverLevel.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Space is always lit; anywhere else the sun has to be above the horizon. */
    private static boolean isLit(Level level) {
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
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        if (level == null) return false;
        boolean lit = isLit(level);
        CreateLang.translate("gui.goggles.generator_stats").forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.solar_panel.generation")
                .style(ChatFormatting.GRAY).forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID).text(formatPower(lit ? power : 0.0)).style(ChatFormatting.AQUA)
                .space()
                .add(Component.translatable(lit
                                ? "reconstructingscience.gui.goggles.solar_panel.lit"
                                : "reconstructingscience.gui.goggles.solar_panel.unlit")
                        .withStyle(ChatFormatting.DARK_GRAY))
                .forGoggles(tooltip, 1);
        if (!lit) {
            Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.solar_panel.peak")
                    .style(ChatFormatting.GRAY).forGoggles(tooltip);
            Lang.builder(ReconstructingScience.MODID).text(formatPower(power)).style(ChatFormatting.AQUA)
                    .forGoggles(tooltip, 1);
        }
        return true;
    }

    /** FE per tick with one decimal, or two below 1 FE/t (far from any star). */
    static String formatPower(double fePerTick) {
        return String.format(java.util.Locale.ROOT, fePerTick < 1.0 && fePerTick > 0.0 ? "%.2f FE/t" : "%.1f FE/t",
                fePerTick);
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

    /** Clients need the output for the goggles. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.putDouble(TAG_POWER, power);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

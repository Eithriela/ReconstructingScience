package com.eithriela.reconstructingscience.block.stabiliser;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.compat.electroenergetics.ElectroEnergeticsCompat;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import net.createmod.catnip.lang.Lang;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Decides each tick whether the stabiliser is powered, and shows it in {@link MagneticParticleStabiliserBlock#POWERED}.
 * <ul>
 *     <li>Without Create: Electro Energetics: it takes FE on its back only, and is powered on each tick that it can use
 *     {@link #FE_PER_TICK} FE.</li>
 *     <li>With it: it is a {@link #RESISTANCE} Ω load between its two pins
 *     ({@code compat.electroenergetics.StabiliserDevice}), powered while the voltage across them is at least
 *     {@link #MIN_VOLTAGE}. Above {@link #MAX_VOLTAGE} it explodes. At 5 kV it draws 20 A, 100 kW.</li>
 * </ul>
 */
public class MagneticParticleStabiliserBlockEntity extends BlockEntity implements IHaveGoggleInformation {
    public static final int FE_PER_TICK = 20_000;
    public static final double RESISTANCE = 250.0;
    public static final double MIN_VOLTAGE = 5_000.0;
    public static final double MAX_VOLTAGE = 6_000.0;
    /** A voltage reading older than this many ticks counts as no voltage (the device stopped reporting). */
    private static final int VOLTAGE_TIMEOUT = 5;
    private static final float EXPLOSION_POWER = 3.0f;
    private static final String TAG_ENERGY = "energy";

    /** Two ticks' worth, so a supply that arrives after this block ticks still counts the next tick. */
    private final EnergyStorage energy = new EnergyStorage(2 * FE_PER_TICK, 2 * FE_PER_TICK, 0) {
        @Override
        public int receiveEnergy(int toReceive, boolean simulate) {
            int received = super.receiveEnergy(toReceive, simulate);
            if (received > 0 && !simulate) setChanged();
            return received;
        }
    };

    private double voltage;
    private long voltageTime = Long.MIN_VALUE;

    public MagneticParticleStabiliserBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MAGNETIC_PARTICLE_STABILISER.get(), pos, state);
    }

    /**
     * The FE capability: only on the back, and only without Create: Electro Energetics (then it is powered by wire).
     */
    @Nullable
    public IEnergyStorage getEnergyStorage(@Nullable Direction side) {
        if (ElectroEnergeticsCompat.isLoaded()) return null;
        Direction back = getBlockState().getValue(MagneticParticleStabiliserBlock.FACING).getOpposite();
        return side == null || side == back ? energy : null;
    }

    /** Called by the Electro Energetics device after each simulation tick, with the voltage across the pins. */
    public void setSuppliedVoltage(double volts) {
        voltage = volts;
        voltageTime = level == null ? Long.MIN_VALUE : level.getGameTime();
    }

    void serverTick() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        boolean powered;
        if (ElectroEnergeticsCompat.isLoaded()) {
            double volts = serverLevel.getGameTime() - voltageTime <= VOLTAGE_TIMEOUT ? voltage : 0.0;
            if (volts > MAX_VOLTAGE) {
                explode(serverLevel);
                return;
            }
            powered = volts >= MIN_VOLTAGE;
        } else {
            powered = energy.getEnergyStored() >= FE_PER_TICK;
            if (powered) {
                // The storage is receive-only from outside; use it up through the NBT form.
                energy.deserializeNBT(serverLevel.registryAccess(),
                        IntTag.valueOf(energy.getEnergyStored() - FE_PER_TICK));
                setChanged();
            }
        }
        BlockState state = getBlockState();
        if (state.getValue(MagneticParticleStabiliserBlock.POWERED) != powered) {
            serverLevel.setBlock(worldPosition, state.setValue(MagneticParticleStabiliserBlock.POWERED, powered),
                    Block.UPDATE_ALL);
        }
    }

    private void explode(ServerLevel serverLevel) {
        serverLevel.removeBlock(worldPosition, false);
        serverLevel.explode(null, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5,
                EXPLOSION_POWER, Level.ExplosionInteraction.BLOCK);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean powered = getBlockState().getValue(MagneticParticleStabiliserBlock.POWERED);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.stabiliser.title").forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID)
                .translate(powered ? "gui.goggles.stabiliser.powered" : "gui.goggles.stabiliser.unpowered")
                .style(powered ? ChatFormatting.AQUA : ChatFormatting.RED).forGoggles(tooltip, 1);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.stabiliser.requires").style(ChatFormatting.GRAY)
                .forGoggles(tooltip);
        if (ElectroEnergeticsCompat.isLoaded()) {
            Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.stabiliser.requires_voltage",
                            (int) (MIN_VOLTAGE / 1000), (int) (MAX_VOLTAGE / 1000), (int) RESISTANCE)
                    .style(ChatFormatting.AQUA).forGoggles(tooltip, 1);
        } else {
            Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.stabiliser.requires_fe", FE_PER_TICK)
                    .style(ChatFormatting.AQUA).forGoggles(tooltip, 1);
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(TAG_ENERGY, energy.getEnergyStored());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.deserializeNBT(registries, IntTag.valueOf(Mth.clamp(tag.getInt(TAG_ENERGY), 0, 2 * FE_PER_TICK)));
    }
}

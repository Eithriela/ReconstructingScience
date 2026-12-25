package com.eithriela.reconstructingscience.block.field;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.compat.electroenergetics.ElectroEnergeticsCompat;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import dev.ryanhcode.sable.Sable;
import net.createmod.catnip.lang.Lang;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.List;

/**
 * Decides each tick whether the generator is powered, shows it in {@link FieldGeneratorBlock#POWERED}, and tells
 * {@link SpawnSuppression} where its field is. Two things power it:
 * <ul>
 *     <li>FE, taken on every side: {@link #FE_PER_TICK} per tick.</li>
 *     <li>With Create: Electro Energetics, voltage: it is a {@link #RESISTANCE} Ω load between its two pins
 *     ({@code compat.electroenergetics.FieldGeneratorDevice}), powered while the voltage across them is at least
 *     {@link #MIN_VOLTAGE}. At 1 kV it draws 100 A, 100 kW. There is no upper limit. While the voltage is enough, it
 *     uses no FE.</li>
 * </ul>
 */
public class FieldGeneratorBlockEntity extends BlockEntity implements IHaveGoggleInformation {
    public static final int FE_PER_TICK = 20_000;
    public static final double RESISTANCE = 10.0;
    public static final double MIN_VOLTAGE = 1_000.0;
    /** A voltage reading older than this many ticks counts as no voltage (the device stopped reporting). */
    private static final int VOLTAGE_TIMEOUT = 5;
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

    public FieldGeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ELECTROMAGNETIC_FIELD_GENERATOR.get(), pos, state);
    }

    /** The FE capability on every side: receive only. */
    public IEnergyStorage getEnergyStorage() {
        return energy;
    }

    /** Called by the Electro Energetics device after each simulation tick, with the voltage across the pins. */
    public void setSuppliedVoltage(double volts) {
        if (level == null) return;
        voltage = volts;
        voltageTime = level.getGameTime();
    }

    void serverTick() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        boolean powered = hasVoltage(serverLevel) || useEnergy(serverLevel);
        BlockState state = getBlockState();
        if (state.getValue(FieldGeneratorBlock.POWERED) != powered) {
            serverLevel.setBlock(worldPosition, state.setValue(FieldGeneratorBlock.POWERED, powered), Block.UPDATE_ALL);
        }
        if (powered) {
            // On a ship, the field is where the ship is, not where Sable stores its blocks.
            Vec3 centre = Sable.HELPER.projectOutOfSubLevel(serverLevel, Vec3.atCenterOf(worldPosition));
            SpawnSuppression.setField(serverLevel, worldPosition, new ChunkPos(BlockPos.containing(centre)));
        } else {
            SpawnSuppression.removeField(serverLevel, worldPosition);
        }
    }

    private boolean hasVoltage(ServerLevel serverLevel) {
        // Not a subtraction from Long.MIN_VALUE, which would overflow.
        return voltage >= MIN_VOLTAGE && voltageTime >= serverLevel.getGameTime() - VOLTAGE_TIMEOUT;
    }

    private boolean useEnergy(ServerLevel serverLevel) {
        if (energy.getEnergyStored() < FE_PER_TICK) return false;
        // The storage is receive-only from outside; use it up through the NBT form.
        energy.deserializeNBT(serverLevel.registryAccess(), IntTag.valueOf(energy.getEnergyStored() - FE_PER_TICK));
        setChanged();
        return true;
    }

    /** Also called when the chunk unloads. */
    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level instanceof ServerLevel serverLevel) SpawnSuppression.removeField(serverLevel, worldPosition);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean powered = getBlockState().getValue(FieldGeneratorBlock.POWERED);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.field_generator.title").forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID)
                .translate(powered ? "gui.goggles.field_generator.powered" : "gui.goggles.field_generator.unpowered")
                .style(powered ? ChatFormatting.AQUA : ChatFormatting.RED).forGoggles(tooltip, 1);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.field_generator.requires")
                .style(ChatFormatting.GRAY).forGoggles(tooltip);
        Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.field_generator.requires_fe", FE_PER_TICK)
                .style(ChatFormatting.AQUA).forGoggles(tooltip, 1);
        if (ElectroEnergeticsCompat.isLoaded()) {
            Lang.builder(ReconstructingScience.MODID).translate("gui.goggles.field_generator.requires_voltage",
                            (int) (MIN_VOLTAGE / 1000), (int) RESISTANCE)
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

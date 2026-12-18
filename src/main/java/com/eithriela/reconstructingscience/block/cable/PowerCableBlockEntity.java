package com.eithriela.reconstructingscience.block.cable;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

/**
 * Holds a cable's link to its {@link CableNetwork} and the FE capability it shows on each side. It stores no energy
 * and does not tick: FE passes straight through the network when a neighbour pushes into or pulls from a cable.
 */
public class PowerCableBlockEntity extends BlockEntity {
    /** The network this cable belongs to, or {@code null} until it is first needed. Rebuilt when invalid. */
    @Nullable
    CableNetwork network;

    /** The capability on each side, by {@link Direction#get3DDataValue()}; the last entry is for a null side. */
    private final IEnergyStorage[] views = new IEnergyStorage[7];

    public PowerCableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.POWER_CABLE.get(), pos, state);
        for (Direction side : Direction.values()) views[side.get3DDataValue()] = new SideView(side);
        views[6] = new SideView(null);
    }

    /**
     * The FE capability on {@code side}. Energy pushed into it goes to the other endpoints of the network, and energy
     * pulled from it comes from them. The block on {@code side} itself is left out of both.
     */
    public IEnergyStorage getEnergyStorage(@Nullable Direction side) {
        return views[side == null ? 6 : side.get3DDataValue()];
    }

    void invalidateNetwork() {
        if (network != null) network.invalidate();
        network = null;
    }

    /** Invalidates this cable's network and those of the cables next to {@code pos}. */
    static void invalidateAdjacentNetworks(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof PowerCableBlockEntity self) self.invalidateNetwork();
        for (Direction side : Direction.values()) {
            BlockPos neighbour = pos.relative(side);
            if (level.isLoaded(neighbour) && level.getBlockEntity(neighbour) instanceof PowerCableBlockEntity cable) {
                cable.invalidateNetwork();
            }
        }
    }

    @Nullable
    private CableNetwork network() {
        if (!(level instanceof ServerLevel serverLevel) || isRemoved()) return null;
        if (network == null || !network.isValid()) CableNetwork.build(serverLevel, worldPosition);
        return network;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        // A chunk that loads may join networks that end at its border.
        if (level != null && !level.isClientSide) invalidateAdjacentNetworks(level, worldPosition);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        // Broken or unloaded: the network may have split or lost endpoints.
        invalidateNetwork();
    }

    private final class SideView implements IEnergyStorage {
        @Nullable
        private final BlockPos neighbour;

        SideView(@Nullable Direction side) {
            this.neighbour = side == null ? null : worldPosition.relative(side);
        }

        @Override
        public int receiveEnergy(int toReceive, boolean simulate) {
            CableNetwork net = network();
            return net == null ? 0 : net.insert(toReceive, simulate, neighbour);
        }

        @Override
        public int extractEnergy(int toExtract, boolean simulate) {
            CableNetwork net = network();
            return net == null ? 0 : net.extract(toExtract, simulate, neighbour);
        }

        @Override
        public int getEnergyStored() {
            return 0;
        }

        @Override
        public int getMaxEnergyStored() {
            return 0;
        }

        @Override
        public boolean canExtract() {
            return true;
        }

        @Override
        public boolean canReceive() {
            return true;
        }
    }
}

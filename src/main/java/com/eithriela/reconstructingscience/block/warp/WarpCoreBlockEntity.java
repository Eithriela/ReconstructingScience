package com.eithriela.reconstructingscience.block.warp;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Holds the Warp Core's selected destination: the space dimension of a star system. It is saved with the block, so it
 * travels with the ship.
 */
public class WarpCoreBlockEntity extends BlockEntity {
    private static final String TAG_DESTINATION = "destination";

    @Nullable
    private ResourceKey<Level> destination;

    public WarpCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WARP_CORE.get(), pos, state);
    }

    @Nullable
    public ResourceKey<Level> getDestination() {
        return destination;
    }

    public Optional<ResourceLocation> getDestinationId() {
        return Optional.ofNullable(destination).map(ResourceKey::location);
    }

    public void setDestination(@Nullable ResourceKey<Level> destination) {
        this.destination = destination;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (destination != null) tag.putString(TAG_DESTINATION, destination.location().toString());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ResourceLocation id = tag.contains(TAG_DESTINATION) ? ResourceLocation.tryParse(tag.getString(TAG_DESTINATION)) : null;
        destination = id == null ? null : ResourceKey.create(Registries.DIMENSION, id);
    }
}

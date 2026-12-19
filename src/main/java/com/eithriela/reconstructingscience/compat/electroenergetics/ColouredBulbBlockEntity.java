package com.eithriela.reconstructingscience.compat.electroenergetics;

import com.george_vi.electroenergetics.content.bulb.BulbBlockEntity;
import net.createmod.catnip.animation.LerpedFloat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Electro Energetics' bulb block entity under this mod's block entity type. {@link BulbBlockEntity} keeps its smoothed
 * light level in a package-private field, so this keeps its own copy, animated the same way, for
 * {@link ColouredBulbRenderer}.
 */
public class ColouredBulbBlockEntity extends BulbBlockEntity {
    final LerpedFloat displayedLight = LerpedFloat.linear();

    public ColouredBulbBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void tick() {
        super.tick();
        if (level != null && level.isClientSide) displayedLight.tickChaser();
    }

    @Override
    public void setLight(float light) {
        super.setLight(light);
        displayedLight.chase(light, 0.5, LerpedFloat.Chaser.LINEAR);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (clientPacket) displayedLight.chase(tag.getFloat("Light"), 0.5, LerpedFloat.Chaser.EXP);
    }
}

package com.eithriela.reconstructingscience.weapon;

import com.eithriela.reconstructingscience.block.weapon.WeaponBlockEntity;
import com.eithriela.reconstructingscience.network.ModNetwork;
import com.eithriela.reconstructingscience.network.WeaponBlastPayload;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The explosion where a weapon hits. It is a vanilla {@link Explosion}, so it damages entities, ships (through Sable)
 * and blocks as usual, except that everything the broken blocks drop goes into the weapon instead of on the ground.
 */
public final class WeaponBlast {
    /** The shot number of an explosion that no Photon Cannon shot caused. */
    public static final int NO_SHOT = -1;
    /** The explosion is centred this far in front of the surface, so that it starts in the open. */
    private static final double STAND_OFF = 0.2;

    /** While a blast breaks blocks: what they dropped. Only used on the server thread. */
    @Nullable
    private static List<ItemStack> collecting;

    private WeaponBlast() {
    }

    /** Liquids neither stop the explosion nor are removed by it. Otherwise nothing would break under water. */
    private static final ExplosionDamageCalculator CALCULATOR = new ExplosionDamageCalculator() {
        @Override
        public Optional<Float> getBlockExplosionResistance(Explosion explosion, BlockGetter reader, BlockPos pos,
                                                           BlockState state, FluidState fluid) {
            if (state.getBlock() instanceof LiquidBlock) return Optional.empty();
            return super.getBlockExplosionResistance(explosion, reader, pos, state, Fluids.EMPTY.defaultFluidState());
        }

        @Override
        public boolean shouldBlockExplode(Explosion explosion, BlockGetter reader, BlockPos pos, BlockState state,
                                          float power) {
            return !(state.getBlock() instanceof LiquidBlock);
        }
    };

    /**
     * @param direction the direction the beam or shot was flying in
     * @param weapon    gets what the broken blocks drop
     * @param ownShip   the weapon's own ship, whose blocks the explosion spares
     * @param shooter   the pilot who fired, blamed for the damage
     * @param shot      the number of the shot that hit, or {@link #NO_SHOT}
     */
    public static void explode(ServerLevel level, WeaponRay.Hit hit, Vec3 direction, float power,
                               WeaponBlockEntity weapon, Set<SubLevel> ownShip, @Nullable ServerPlayer shooter,
                               int shot) {
        Vec3 centre = hit.position().subtract(direction.scale(STAND_OFF));
        ModNetwork.sendAlongLine(level, centre, centre,
                new WeaponBlastPayload(shot, hit.position(), hit.normal().toVector3f(), power));

        Explosion explosion = new Explosion(level, null, level.damageSources().explosion(null, shooter), CALCULATOR,
                centre.x, centre.y, centre.z, power, false, Explosion.BlockInteraction.DESTROY,
                ParticleTypes.EXPLOSION, ParticleTypes.EXPLOSION_EMITTER, SoundEvents.GENERIC_EXPLODE);
        if (EventHooks.onExplosionStart(level, explosion)) return;
        explosion.explode();
        // Players move themselves: send them the push the explosion gave them.
        for (Player player : explosion.getHitPlayers().keySet()) player.hurtMarked = true;

        List<BlockPos> blocks = explosion.getToBlow();
        blocks.removeIf(pos -> {
            SubLevel ship = Sable.HELPER.getContaining(level, pos);
            return ship != null && ownShip.contains(ship);
        });
        weapon.store(breakBlocks(level, explosion, blocks));
    }

    /** Breaks the blocks and returns everything they dropped. */
    private static List<ItemStack> breakBlocks(ServerLevel level, Explosion explosion, List<BlockPos> blocks) {
        List<ItemStack> drops = new ArrayList<>();
        List<BlockPos> shuffled = new ArrayList<>(blocks);
        Util.shuffle(shuffled, level.random);
        List<ItemStack> outer = collecting;
        collecting = drops;
        try {
            for (BlockPos pos : shuffled) {
                level.getBlockState(pos).onExplosionHit(level, pos, explosion, (stack, at) -> drops.add(stack));
            }
        } finally {
            collecting = outer;
        }
        return drops;
    }

    /**
     * Some items never pass through the explosion's own drops: the contents of a broken chest, or a torch that loses
     * its wall. They are caught here, as their entities appear.
     */
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || collecting == null || event.loadedFromDisk()) return;
        if (event.getEntity() instanceof ItemEntity item) {
            collecting.add(item.getItem().copy());
            event.setCanceled(true);
        }
    }
}

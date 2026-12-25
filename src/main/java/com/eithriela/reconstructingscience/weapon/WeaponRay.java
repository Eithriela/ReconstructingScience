package com.eithriela.reconstructingscience.weapon;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.Set;

/**
 * Finds the first thing a weapon's beam or shot meets: a block of the level, a block of a Sable ship, or an entity.
 * <p>
 * It does not use {@link net.minecraft.world.level.Level#clip}, for two reasons. That loads (or generates) every chunk
 * on the way, on the server thread, and a space chunk is very expensive; here, chunks that are not loaded count as
 * empty. And Sable's version of it misses ships farther from the start of the ray than the size of their plot.
 */
public final class WeaponRay {
    /** Entities are looked up in pieces of the ray this long, so a long diagonal ray does not search a huge box. */
    private static final double ENTITY_STEP = 32;
    /** Shots are this much wider than a line when it comes to hitting entities, in blocks to each side. */
    private static final double ENTITY_MARGIN = 0.25;

    private WeaponRay() {
    }

    /**
     * @param position where it hit, in the world
     * @param normal   the direction the surface faces, in the world
     * @param distance from the start of the ray
     */
    public record Hit(Vec3 position, Vec3 normal, double distance) {
    }

    /**
     * @param direction normalised
     * @param ignored   ships the ray passes through, with everyone aboard
     * @return the nearest hit, or null if there is none within {@code reach}
     */
    @Nullable
    public static Hit trace(ServerLevel level, Vec3 from, Vec3 direction, double reach, Set<SubLevel> ignored) {
        Vec3 to = from.add(direction.scale(reach));
        Hit nearest = null;

        BlockHitResult block = clipBlocks(level, from, to);
        if (block != null) {
            nearest = new Hit(block.getLocation(), Vec3.atLowerCornerOf(block.getDirection().getNormal()),
                    block.getLocation().distanceTo(from));
        }
        for (SubLevel ship : Sable.HELPER.getAllIntersecting(level, new BoundingBox3d(from, to))) {
            if (ignored.contains(ship)) continue;
            Hit hit = clipShip(level, ship, from, to);
            if (hit != null && (nearest == null || hit.distance < nearest.distance)) nearest = hit;
        }
        Hit entity = clipEntities(level, from, direction, nearest == null ? reach : nearest.distance, ignored);
        return entity != null ? entity : nearest;
    }

    /** The first block with a collision box between two points, in the level or in a ship's plot. */
    @Nullable
    private static BlockHitResult clipBlocks(ServerLevel level, Vec3 from, Vec3 to) {
        LoadedChunks chunks = new LoadedChunks(level);
        return BlockGetter.traverseBlocks(from, to, chunks, (loaded, pos) -> {
            BlockState state = loaded.getBlockState(pos);
            return state == null || state.isAir() ? null
                    : state.getCollisionShape(level, pos, CollisionContext.empty()).clip(from, to, pos.immutable());
        }, loaded -> null);
    }

    /** Reads blocks from loaded chunks only, and remembers the last chunk. */
    private static final class LoadedChunks {
        private final ServerLevel level;
        @Nullable
        private LevelChunk chunk;
        private int chunkX = Integer.MIN_VALUE;
        private int chunkZ = Integer.MIN_VALUE;

        LoadedChunks(ServerLevel level) {
            this.level = level;
        }

        @Nullable
        BlockState getBlockState(BlockPos pos) {
            int x = pos.getX() >> 4;
            int z = pos.getZ() >> 4;
            if (x != chunkX || z != chunkZ) {
                chunkX = x;
                chunkZ = z;
                chunk = level.getChunkSource().getChunkNow(x, z);
            }
            return chunk == null ? null : chunk.getBlockState(pos);
        }
    }

    @Nullable
    private static Hit clipShip(ServerLevel level, SubLevel ship, Vec3 from, Vec3 to) {
        Pose3dc pose = ship.logicalPose();
        Vec3 localFrom = pose.transformPositionInverse(from);
        Vec3 localTo = pose.transformPositionInverse(to);
        // Only the part of the ray inside the ship's blocks: outside them is the plot of another ship.
        BoundingBox3ic bounds = ship.getPlot().getBoundingBox();
        AABB box = new AABB(bounds.minX(), bounds.minY(), bounds.minZ(),
                bounds.maxX() + 1, bounds.maxY() + 1, bounds.maxZ() + 1);
        Vec3 enter = box.contains(localFrom) ? localFrom : box.clip(localFrom, localTo).orElse(null);
        if (enter == null) return null;
        Vec3 exit = box.contains(localTo) ? localTo : box.clip(localTo, localFrom).orElse(localTo);

        BlockHitResult hit = clipBlocks(level, enter, exit);
        if (hit == null) return null;
        Vec3 position = pose.transformPosition(hit.getLocation());
        Vec3 normal = pose.transformNormal(Vec3.atLowerCornerOf(hit.getDirection().getNormal())).normalize();
        return new Hit(position, normal, position.distanceTo(from));
    }

    @Nullable
    private static Hit clipEntities(ServerLevel level, Vec3 from, Vec3 direction, double reach, Set<SubLevel> ignored) {
        for (double start = 0; start < reach; start += ENTITY_STEP) {
            Vec3 a = from.add(direction.scale(start));
            Vec3 b = from.add(direction.scale(Math.min(start + ENTITY_STEP, reach)));
            Hit nearest = null;
            for (Entity entity : level.getEntities((Entity) null, new AABB(a, b).inflate(1),
                    entity -> canHit(entity, ignored))) {
                AABB box = entity.getBoundingBox().inflate(ENTITY_MARGIN);
                Optional<Vec3> point = box.contains(a) ? Optional.of(a) : box.clip(a, b);
                if (point.isEmpty()) continue;
                double distance = point.get().distanceTo(from);
                if (nearest == null || distance < nearest.distance) {
                    nearest = new Hit(point.get(), direction.reverse(), distance);
                }
            }
            if (nearest != null) return nearest;
        }
        return null;
    }

    private static boolean canHit(Entity entity, Set<SubLevel> ignored) {
        if (!entity.isAlive() || !entity.isPickable() || entity.isSpectator()) return false;
        // Entities inside a ship's plot (item frames, seats) are not at their world position.
        if (Sable.HELPER.getContaining(entity) != null) return false;
        SubLevel aboard = ignored.isEmpty() ? null : Sable.HELPER.getTrackingOrVehicleSubLevel(entity);
        return aboard == null || !ignored.contains(aboard);
    }
}

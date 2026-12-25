package com.eithriela.reconstructingscience.block.field;

import dev.ryanhcode.sable.Sable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The fields of all powered Electromagnetic Field Generators, and the events that stop hostile mobs from spawning in
 * them: within {@link #CHUNK_RADIUS} chunks of the generator's chunk (5x5 chunks), at any height.
 * <p>
 * Blocked are the spawns that happen by themselves ({@link #isBlocked}), also from spawners. Not blocked:
 * <ul>
 *     <li>spawn eggs, commands, and mobs made by other mobs or by conversion;</li>
 *     <li>raids and trial spawners: the game would count the blocked mobs as killed, and give the reward for free;</li>
 *     <li>mobs that generate with a structure, such as an ocean monument's elder guardians, which never come back.</li>
 * </ul>
 */
public final class SpawnSuppression {
    public static final int CHUNK_RADIUS = 2;

    /** Generator position to the chunk its field is centred on. Concurrent: world generation also asks. */
    private static final Map<ResourceKey<Level>, Map<BlockPos, ChunkPos>> FIELDS = new ConcurrentHashMap<>();

    private SpawnSuppression() {
    }

    static void setField(ServerLevel level, BlockPos generator, ChunkPos centre) {
        FIELDS.computeIfAbsent(level.dimension(), key -> new ConcurrentHashMap<>()).put(generator, centre);
    }

    static void removeField(ServerLevel level, BlockPos generator) {
        Map<BlockPos, ChunkPos> fields = FIELDS.get(level.dimension());
        if (fields != null) fields.remove(generator);
    }

    /** Natural spawns, spawners and patrols ask this before they create the mob for good. */
    public static void onPositionCheck(MobSpawnEvent.PositionCheck event) {
        if (isBlocked(event, event.getSpawnType())) event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
    }

    /** For the spawns without a position check, such as phantoms, zombie sieges and reinforcements. */
    public static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        if (!event.getEntity().isAddedToLevel() && isBlocked(event, event.getSpawnType())) event.setSpawnCancelled(true);
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        FIELDS.clear();
    }

    private static boolean isBlocked(MobSpawnEvent event, MobSpawnType type) {
        boolean spawnsByItself = switch (type) {
            case NATURAL, CHUNK_GENERATION, SPAWNER, PATROL, REINFORCEMENT, EVENT, TRIGGERED -> true;
            default -> false;
        };
        if (!spawnsByItself || !isHostile(event.getEntity())) return false;
        if (event.getEntity() instanceof Raider raider && raider.getCurrentRaid() != null) return false;

        ServerLevel level = event.getLevel().getLevel();
        Map<BlockPos, ChunkPos> fields = FIELDS.get(level.dimension());
        if (fields == null || fields.isEmpty()) return false;
        Vec3 position = new Vec3(event.getX(), event.getY(), event.getZ());
        // Generating chunks are never on a ship, and may not be on the server thread, which Sable needs.
        if (type != MobSpawnType.CHUNK_GENERATION) position = Sable.HELPER.projectOutOfSubLevel(level, position);
        return isInField(fields, new ChunkPos(BlockPos.containing(position)));
    }

    private static boolean isHostile(Mob mob) {
        return mob instanceof Enemy || mob.getType().getCategory() == MobCategory.MONSTER;
    }

    private static boolean isInField(Map<BlockPos, ChunkPos> fields, ChunkPos chunk) {
        for (ChunkPos centre : fields.values()) {
            if (centre.getChessboardDistance(chunk) <= CHUNK_RADIUS) return true;
        }
        return false;
    }
}

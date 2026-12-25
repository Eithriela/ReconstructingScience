package com.eithriela.reconstructingscience.planet.site;

import com.eithriela.reconstructingscience.planet.PlanetTerrain;
import com.eithriela.reconstructingscience.planet.Voxels;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The blocks of a whole site, worked out at once and then put into each chunk as it is decorated. */
public final class Canvas extends Voxels {
    static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final int MIN_SECTION = -4;
    private static final int SECTIONS = 24;

    private record Extra(BlockPos pos, @Nullable ResourceKey<LootTable> loot, @Nullable EntityType<?> spawner,
                         @Nullable EntityType<?> mob) {
    }

    private static final class Part {
        final BlockState[][] sections = new BlockState[SECTIONS][];
        final BlockState[] cover = new BlockState[256];
        final BlockState[] footing = new BlockState[256];
        final int[] footingY = new int[256];
        final boolean[] taken = new boolean[256];
        final List<Extra> extras = new ArrayList<>();
    }

    private final PlanetTerrain terrain;
    private final Long2ObjectOpenHashMap<Part> parts = new Long2ObjectOpenHashMap<>();

    Canvas(PlanetTerrain terrain) {
        this.terrain = terrain;
    }

    private Part part(int x, int z) {
        return parts.computeIfAbsent(ChunkPos.asLong(x >> 4, z >> 4), k -> new Part());
    }

    private static int column(int x, int z) {
        return (z & 15) << 4 | x & 15;
    }

    /** The top block of the ground, after the site has levelled it. */
    int ground(int x, int z) {
        return (int) Math.ceil(terrain.column(x, z).height()) - 1;
    }

    @Override
    public void set(int x, int y, int z, BlockState state) {
        put(x, y, z, state);
    }

    private void put(int x, int y, int z, @Nullable BlockState state) {
        int section = (y >> 4) - MIN_SECTION;
        if (section < 0 || section >= SECTIONS) return;
        Part part = part(x, z);
        BlockState[] blocks = part.sections[section];
        if (blocks == null) {
            if (state == null) return;
            blocks = part.sections[section] = new BlockState[4096];
        }
        blocks[(y & 15) << 8 | column(x, z)] = state;
        part.taken[column(x, z)] = true;
    }

    /** What the site puts there; {@code null} where it leaves the world as it is. */
    @Nullable
    BlockState get(int x, int y, int z) {
        int section = (y >> 4) - MIN_SECTION;
        if (section < 0 || section >= SECTIONS) return null;
        Part part = parts.get(ChunkPos.asLong(x >> 4, z >> 4));
        if (part == null || part.sections[section] == null) return null;
        return part.sections[section][(y & 15) << 8 | column(x, z)];
    }

    boolean solid(int x, int y, int z) {
        BlockState state = get(x, y, z);
        return state != null && !state.isAir();
    }

    /** Leaves the world as it is there. */
    void forget(int x, int y, int z) {
        put(x, y, z, null);
    }

    /** Replaces the top block of the ground, wherever that is. */
    void cover(int x, int z, BlockState state) {
        Part part = part(x, z);
        part.cover[column(x, z)] = state;
        part.taken[column(x, z)] = true;
    }

    boolean covered(int x, int z) {
        Part part = parts.get(ChunkPos.asLong(x >> 4, z >> 4));
        return part != null && part.cover[column(x, z)] != null;
    }

    /** Fills the column from {@code y} down to solid ground. */
    void footing(int x, int y, int z, BlockState state) {
        Part part = part(x, z);
        int column = column(x, z);
        if (part.footing[column] != null && part.footingY[column] <= y) return;
        part.footing[column] = state;
        part.footingY[column] = y;
        part.taken[column] = true;
    }

    /** Leaves the space below the column open after all. */
    void unfoot(int x, int z) {
        part(x, z).footing[column(x, z)] = null;
    }

    void loot(int x, int y, int z, BlockState container, ResourceKey<LootTable> table) {
        set(x, y, z, container);
        part(x, z).extras.add(new Extra(new BlockPos(x, y, z), table, null, null));
    }

    void spawner(int x, int y, int z, EntityType<?> type) {
        set(x, y, z, Blocks.SPAWNER.defaultBlockState());
        part(x, z).extras.add(new Extra(new BlockPos(x, y, z), null, type, null));
    }

    void mob(int x, int y, int z, EntityType<?> type) {
        part(x, z).extras.add(new Extra(new BlockPos(x, y, z), null, null, type));
    }

    /** Whether the site uses this column, so nothing else should grow there. */
    public boolean taken(int x, int z) {
        Part part = parts.get(ChunkPos.asLong(x >> 4, z >> 4));
        return part != null && part.taken[column(x, z)];
    }

    /** Puts this site's part of a chunk into the world. */
    public void stamp(WorldGenLevel level, ChunkAccess chunk) {
        Part part = parts.get(chunk.getPos().toLong());
        if (part == null) return;
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int column = 0; column < 256; column++) {
            int x = minX + (column & 15);
            int z = minZ + (column >> 4);
            if (part.cover[column] != null) {
                pos.set(x, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z), z);
                level.setBlock(pos, part.cover[column], 2);
            }
            if (part.footing[column] != null) {
                for (int y = part.footingY[column], end = Math.max(y - 60, level.getMinBuildHeight() + 1); y > end; y--) {
                    BlockState old = level.getBlockState(pos.set(x, y, z));
                    if (!old.isAir() && !old.canBeReplaced() && !(old.getBlock() instanceof LiquidBlock)) break;
                    level.setBlock(pos, part.footing[column], 2);
                }
            }
        }
        for (int section = 0; section < SECTIONS; section++) {
            BlockState[] blocks = part.sections[section];
            if (blocks == null) continue;
            int minY = (section + MIN_SECTION) << 4;
            for (int i = 0; i < 4096; i++) {
                BlockState state = blocks[i];
                if (state == null) continue;
                pos.set(minX + (i & 15), minY + (i >> 8), minZ + (i >> 4 & 15));
                BlockState old = level.getBlockState(pos);
                boolean water = old.getFluidState().is(Fluids.WATER);
                if (state.isAir()) {
                    if (old.isAir() || water || old.is(Blocks.BEDROCK)) continue;
                } else if (water && state.hasProperty(BlockStateProperties.WATERLOGGED)) {
                    state = state.setValue(BlockStateProperties.WATERLOGGED, true);
                }
                level.setBlock(pos, state, 2);
                // Fences, panes, walls and stairs join up with their neighbours when the chunk is finished.
                if (state.getBlock() instanceof CrossCollisionBlock || state.getBlock() instanceof WallBlock
                        || state.getBlock() instanceof StairBlock || state.getBlock() instanceof LiquidBlock) {
                    chunk.markPosForPostprocessing(pos.immutable());
                }
            }
        }
        for (Extra extra : part.extras) add(level, extra);
    }

    private static void add(WorldGenLevel level, Extra extra) {
        if (extra.loot != null) {
            RandomizableContainer.setBlockEntityLootTable(level, level.getRandom(), extra.pos, extra.loot);
        } else if (extra.spawner != null) {
            if (level.getBlockEntity(extra.pos) instanceof SpawnerBlockEntity spawner) {
                spawner.setEntityId(extra.spawner, level.getRandom());
            }
        } else if (extra.mob != null) {
            Entity entity = extra.mob.create(level.getLevel());
            if (entity == null) return;
            entity.moveTo(extra.pos.getX() + 0.5, extra.pos.getY(), extra.pos.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
            if (entity instanceof Mob mob) {
                mob.setPersistenceRequired();
                mob.finalizeSpawn(level, level.getCurrentDifficultyAt(extra.pos), MobSpawnType.STRUCTURE, null);
            }
            level.addFreshEntityWithPassengers(entity);
        }
    }
}

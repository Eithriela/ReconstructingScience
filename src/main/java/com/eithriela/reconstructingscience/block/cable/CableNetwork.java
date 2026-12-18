package com.eithriela.reconstructingscience.block.cable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A set of connected Power Cables and the non-cable blocks they connect to (the endpoints).
 * <p>
 * The network has no buffer and no rate limit. FE pushed into any cable is handed on, in the same call, to every
 * endpoint that accepts energy; FE pulled from any cable is taken, in the same call, from every endpoint that gives
 * energy. The block that pushes or pulls is never its own partner. The start of the endpoint list moves on by one after
 * each real transfer, so no endpoint is always served first.
 * <p>
 * Networks are built lazily, by a flood fill from the first cable that is used, and every cable reached points to the
 * result. Placing, breaking, loading or unloading a cable, or a change of a cable's connections, invalidates it.
 */
final class CableNetwork {
    /** Flood fills stop here, so one huge network cannot stall a tick. */
    private static final int MAX_CABLES = 32_768;

    private record Endpoint(BlockPos pos, BlockCapabilityCache<IEnergyStorage, Direction> cache) {
    }

    private final List<Endpoint> endpoints;
    private boolean valid = true;
    /** Set during a transfer, so an endpoint that passes energy back into this network cannot recurse. */
    private boolean busy;
    private int cursor;

    private CableNetwork(List<Endpoint> endpoints) {
        this.endpoints = endpoints;
    }

    boolean isValid() {
        return valid;
    }

    void invalidate() {
        valid = false;
    }

    /** Flood-fills the network that contains the cable at {@code start} and assigns it to every cable in it. */
    static void build(ServerLevel level, BlockPos start) {
        List<Endpoint> endpoints = new ArrayList<>();
        List<PowerCableBlockEntity> members = new ArrayList<>();
        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);

        while (!queue.isEmpty() && members.size() < MAX_CABLES) {
            BlockPos pos = queue.poll();
            if (!(level.getBlockEntity(pos) instanceof PowerCableBlockEntity cable)) continue;
            members.add(cable);
            BlockState state = cable.getBlockState();
            for (Direction side : Direction.values()) {
                if (!state.getValue(PowerCableBlock.PROPERTY_BY_DIRECTION.get(side))) continue;
                BlockPos neighbour = pos.relative(side);
                if (!level.isLoaded(neighbour)) continue;
                if (level.getBlockState(neighbour).getBlock() instanceof PowerCableBlock) {
                    if (visited.add(neighbour)) queue.add(neighbour);
                } else {
                    endpoints.add(new Endpoint(neighbour, BlockCapabilityCache.create(
                            Capabilities.EnergyStorage.BLOCK, level, neighbour, side.getOpposite())));
                }
            }
        }

        CableNetwork network = new CableNetwork(endpoints);
        for (PowerCableBlockEntity member : members) {
            if (member.network != null && member.network != network) member.network.invalidate();
            member.network = network;
        }
    }

    /** Hands {@code amount} FE to the endpoints that accept it, except the one at {@code from}. Returns what was taken. */
    int insert(int amount, boolean simulate, @Nullable BlockPos from) {
        return transfer(amount, simulate, from, true);
    }

    /** Takes up to {@code amount} FE from the endpoints that give it, except the one at {@code from}. */
    int extract(int amount, boolean simulate, @Nullable BlockPos from) {
        return transfer(amount, simulate, from, false);
    }

    private int transfer(int amount, boolean simulate, @Nullable BlockPos from, boolean insert) {
        if (!valid || busy || amount <= 0 || endpoints.isEmpty()) return 0;
        busy = true;
        try {
            int count = endpoints.size();
            int start = cursor % count;
            int moved = 0;
            for (int i = 0; i < count && moved < amount; i++) {
                Endpoint endpoint = endpoints.get((start + i) % count);
                if (Objects.equals(endpoint.pos(), from)) continue;
                IEnergyStorage storage = endpoint.cache().getCapability();
                if (storage == null) continue;
                if (insert) {
                    if (storage.canReceive()) moved += storage.receiveEnergy(amount - moved, simulate);
                } else {
                    if (storage.canExtract()) moved += storage.extractEnergy(amount - moved, simulate);
                }
            }
            if (!simulate && moved > 0) cursor = (start + 1) % count;
            return moved;
        } finally {
            busy = false;
        }
    }
}

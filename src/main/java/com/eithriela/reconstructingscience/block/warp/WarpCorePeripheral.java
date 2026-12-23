package com.eithriela.reconstructingscience.block.warp;

import com.eithriela.reconstructingscience.computer.StarSystemAPI;
import com.eithriela.reconstructingscience.space.WarpDrive;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The Warp Core's peripheral, of type {@code warp_core}: its fuel level and its destination. */
public class WarpCorePeripheral implements IPeripheral {
    private final WarpCoreBlockEntity core;

    public WarpCorePeripheral(WarpCoreBlockEntity core) {
        this.core = core;
    }

    @Override
    public String getType() {
        return "warp_core";
    }

    /** The fuel in the Warp Core, from 0 to {@link WarpCoreBlockEntity#getFuelCapacity}. */
    @LuaFunction(mainThread = true)
    public final int getFuelLevel() {
        return core.getFuel();
    }

    /**
     * The celestial bodies of the selected star system, in the format of {@code starsystem.getBodies()}: an array with
     * the JSON file of every star and planet, plus an {@code id} key each. Nil if no destination is selected.
     */
    @LuaFunction(mainThread = true)
    @Nullable
    public final List<Map<String, Object>> getDestination() throws LuaException {
        ResourceKey<Level> destination = core.getDestination();
        return destination == null ? null : StarSystemAPI.bodiesOf(level(), destination);
    }

    /** Selects a star system by name; see {@link WarpDrive#findSystem} for the names it takes. */
    @LuaFunction(mainThread = true)
    public final void setDestination(String name) throws LuaException {
        ServerLevel level = level();
        ResourceLocation system = WarpDrive.findSystem(level.getServer(), name).orElseThrow(() -> new LuaException(
                "Unknown star system '" + name + "', expected one of: " + WarpDrive.starSystems(level.getServer()).stream()
                        .map(ResourceLocation::getPath).collect(Collectors.joining(", "))));
        core.setDestination(ResourceKey.create(Registries.DIMENSION, system));
    }

    private ServerLevel level() throws LuaException {
        if (core.isRemoved() || !(core.getLevel() instanceof ServerLevel level)) {
            throw new LuaException("Warp Core has been detached");
        }
        return level;
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof WarpCorePeripheral o && o.core == core;
    }

    @Override
    public Object getTarget() {
        return core;
    }
}

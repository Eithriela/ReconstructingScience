package com.eithriela.reconstructingscience.block.monitor;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.LuaValues;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.core.apis.TermMethods;
import dan200.computercraft.core.terminal.Terminal;
import org.jetbrains.annotations.Nullable;

/**
 * The flatscreen monitor's peripheral. It has the type {@code monitor} and the same methods as CC: Tweaked's monitor:
 * the terminal methods from {@link TermMethods}, plus {@code setTextScale} and {@code getTextScale}.
 */
public class FlatscreenMonitorPeripheral extends TermMethods implements IPeripheral {
    private final FlatscreenMonitorBlockEntity monitor;

    public FlatscreenMonitorPeripheral(FlatscreenMonitorBlockEntity monitor) {
        this.monitor = monitor;
    }

    @Override
    public String getType() {
        return "monitor";
    }

    /**
     * Sets the text scale, from 0.5 to 5 in steps of 0.5. At 0.5 the terminal is 60x40 characters; larger scales
     * shrink it in proportion (30x20 at 1).
     */
    @LuaFunction
    public final void setTextScale(double scaleArg) throws LuaException {
        int scale = (int) (LuaValues.checkFinite(0, scaleArg) * 2.0);
        if (scale < FlatscreenMonitorBlockEntity.MIN_TEXT_SCALE || scale > FlatscreenMonitorBlockEntity.MAX_TEXT_SCALE) {
            throw new LuaException("Expected number in range 0.5-5");
        }
        getMonitor().setTextScale(scale);
    }

    @LuaFunction
    public final double getTextScale() throws LuaException {
        return getMonitor().getTextScale() / 2.0;
    }

    @Override
    public Terminal getTerminal() throws LuaException {
        return getMonitor().getOrCreateTerminal();
    }

    private FlatscreenMonitorBlockEntity getMonitor() throws LuaException {
        if (monitor.isRemoved()) throw new LuaException("Monitor has been detached");
        return monitor;
    }

    @Override
    public void attach(IComputerAccess computer) {
        monitor.addComputer(computer);
    }

    @Override
    public void detach(IComputerAccess computer) {
        monitor.removeComputer(computer);
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof FlatscreenMonitorPeripheral o && o.monitor == monitor;
    }

    @Override
    public Object getTarget() {
        return monitor;
    }
}

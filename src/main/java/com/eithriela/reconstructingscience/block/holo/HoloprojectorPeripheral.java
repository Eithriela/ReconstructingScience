package com.eithriela.reconstructingscience.block.holo;

import dan200.computercraft.api.lua.Coerced;
import dan200.computercraft.api.lua.IArguments;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.LuaValues;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.core.apis.TermMethods;
import dan200.computercraft.core.terminal.Palette;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.Set;

/**
 * The holo-projector's peripheral. It has CC: Tweaked's monitor methods with a third, depth coordinate (z) wherever
 * the cursor is involved:
 * <ul>
 *     <li>{@code setCursorPos(x, y [, z])}: z is optional and keeps the current layer when left out, so programs
 *     written for monitors draw into one layer.</li>
 *     <li>{@code getCursorPos()} returns x, y, z; {@code getSize()} returns width, height, depth.</li>
 *     <li>{@code write} and {@code blit} write along the cursor's row in the cursor's layer.</li>
 *     <li>{@code clear} clears the whole volume, {@code clearLine} the cursor's row in the cursor's layer, and
 *     {@code clearLayer} (new) the cursor's layer. {@code scroll} scrolls every layer.</li>
 * </ul>
 * Coordinates are one-based: 1, 1, 1 is the top left front cell. Cells with a black background are transparent.
 * Touching the hologram queues {@code monitor_touch} with the side and x, y, z.
 * <p>
 * Its type is {@code holoprojector}, with {@code monitor} as an additional type, so {@code peripheral.find("monitor")}
 * and the {@code monitor} program work with it.
 */
public class HoloprojectorPeripheral implements IPeripheral {
    private final HoloprojectorBlockEntity projector;

    public HoloprojectorPeripheral(HoloprojectorBlockEntity projector) {
        this.projector = projector;
    }

    @Override
    public String getType() {
        return "holoprojector";
    }

    @Override
    public Set<String> getAdditionalTypes() {
        return Set.of("monitor");
    }

    private HoloprojectorBlockEntity getProjector() throws LuaException {
        if (projector.isRemoved()) throw new LuaException("Holo-projector has been detached");
        return projector;
    }

    private HoloVolume getVolume() throws LuaException {
        return getProjector().getVolume();
    }

    // Text scale

    /**
     * Sets the text scale, from 0.5 to 5 in steps of 0.5. At 0.5 the volume is 180x120x180 cells; larger scales shrink
     * it in proportion (90x60x90 at 1). Changing the scale clears the volume and queues {@code monitor_resize}.
     */
    @LuaFunction
    public final void setTextScale(double scaleArg) throws LuaException {
        int scale = (int) (LuaValues.checkFinite(0, scaleArg) * 2.0);
        if (scale < HoloprojectorBlockEntity.MIN_TEXT_SCALE || scale > HoloprojectorBlockEntity.MAX_TEXT_SCALE) {
            throw new LuaException("Expected number in range 0.5-5");
        }
        getProjector().setTextScale(scale);
    }

    @LuaFunction
    public final double getTextScale() throws LuaException {
        return getProjector().getTextScale() / 2.0;
    }

    // Terminal methods, as in TermMethods

    @LuaFunction
    public final void write(Coerced<String> textArg) throws LuaException {
        getVolume().write(textArg.value());
    }

    @LuaFunction
    public final void scroll(int lines) throws LuaException {
        getVolume().scroll(lines);
    }

    @LuaFunction
    public final Object[] getCursorPos() throws LuaException {
        HoloVolume volume = getVolume();
        synchronized (volume) {
            return new Object[]{volume.getCursorX() + 1, volume.getCursorY() + 1, volume.getCursorZ() + 1};
        }
    }

    @LuaFunction
    public final void setCursorPos(int x, int y, Optional<Integer> z) throws LuaException {
        HoloVolume volume = getVolume();
        synchronized (volume) {
            volume.setCursorPos(x - 1, y - 1, z.map(value -> value - 1).orElse(volume.getCursorZ()));
        }
    }

    @LuaFunction
    public final boolean getCursorBlink() throws LuaException {
        return getVolume().getCursorBlink();
    }

    @LuaFunction
    public final void setCursorBlink(boolean blink) throws LuaException {
        getVolume().setCursorBlink(blink);
    }

    @LuaFunction
    public final Object[] getSize() throws LuaException {
        HoloVolume volume = getVolume();
        synchronized (volume) {
            return new Object[]{volume.getWidth(), volume.getHeight(), volume.getDepth()};
        }
    }

    @LuaFunction
    public final void clear() throws LuaException {
        getVolume().clear();
    }

    @LuaFunction
    public final void clearLine() throws LuaException {
        getVolume().clearLine();
    }

    @LuaFunction
    public final void clearLayer() throws LuaException {
        getVolume().clearLayer();
    }

    @LuaFunction({"getTextColour", "getTextColor"})
    public final int getTextColour() throws LuaException {
        return TermMethods.encodeColour(getVolume().getTextColour());
    }

    @LuaFunction({"setTextColour", "setTextColor"})
    public final void setTextColour(int colourArg) throws LuaException {
        int colour = TermMethods.parseColour(colourArg);
        getVolume().setTextColour(colour);
    }

    @LuaFunction({"getBackgroundColour", "getBackgroundColor"})
    public final int getBackgroundColour() throws LuaException {
        return TermMethods.encodeColour(getVolume().getBackgroundColour());
    }

    @LuaFunction({"setBackgroundColour", "setBackgroundColor"})
    public final void setBackgroundColour(int colourArg) throws LuaException {
        int colour = TermMethods.parseColour(colourArg);
        getVolume().setBackgroundColour(colour);
    }

    @LuaFunction({"isColour", "isColor"})
    public final boolean getIsColour() throws LuaException {
        getVolume();
        return true;
    }

    @LuaFunction
    public final void blit(ByteBuffer text, ByteBuffer textColour, ByteBuffer backgroundColour) throws LuaException {
        if (textColour.remaining() != text.remaining() || backgroundColour.remaining() != text.remaining()) {
            throw new LuaException("Arguments must be the same length");
        }
        getVolume().blit(text, textColour, backgroundColour);
    }

    @LuaFunction({"setPaletteColour", "setPaletteColor"})
    public final void setPaletteColour(IArguments args) throws LuaException {
        int index = 15 - TermMethods.parseColour(args.getInt(0));
        if (args.count() == 2) {
            double[] rgb = Palette.decodeRGB8(args.getInt(1));
            getVolume().setPaletteColour(index, rgb[0], rgb[1], rgb[2]);
        } else {
            double r = args.getFiniteDouble(1);
            double g = args.getFiniteDouble(2);
            double b = args.getFiniteDouble(3);
            getVolume().setPaletteColour(index, r, g, b);
        }
    }

    @LuaFunction({"getPaletteColour", "getPaletteColor"})
    public final Object[] getPaletteColour(int colourArg) throws LuaException {
        int index = 15 - TermMethods.parseColour(colourArg);
        double[] rgb = getVolume().getPaletteColour(index);
        return new Object[]{rgb[0], rgb[1], rgb[2]};
    }

    // Attachment

    @Override
    public void attach(IComputerAccess computer) {
        projector.addComputer(computer);
    }

    @Override
    public void detach(IComputerAccess computer) {
        projector.removeComputer(computer);
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof HoloprojectorPeripheral o && o.projector == projector;
    }

    @Override
    public Object getTarget() {
        return projector;
    }
}

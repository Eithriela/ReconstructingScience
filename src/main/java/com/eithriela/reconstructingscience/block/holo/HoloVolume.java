package com.eithriela.reconstructingscience.block.holo;

import dan200.computercraft.core.terminal.Palette;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.BitSet;

/**
 * A three-dimensional terminal: a stack of {@code depth} layers, each a {@code width} x {@code height} grid of
 * character cells, front layer first. It behaves like CC: Tweaked's {@code Terminal} with a third cursor coordinate:
 * writes go along the cursor's row in the cursor's layer.
 * <p>
 * Colours are stored as CC: Tweaked does, as the bit index of the {@code colours} API value: 0 is white, 15 is black.
 * A cell with a black background is transparent in the hologram. A layer whose every cell is a space or NUL on a
 * black background is "blank" and isn't allocated (its arrays are null), so an empty volume costs almost nothing.
 * <p>
 * The server instance is written to from the computer thread and read from the server thread, the client instance
 * is a mirror that {@link #apply(Snapshot)} updates. Every method is synchronized.
 */
public final class HoloVolume {
    public static final int WHITE = 0;
    public static final int BLACK = 15;
    public static final int PALETTE_SIZE = Palette.PALETTE_SIZE;

    private static final byte SPACE = ' ';
    private static final byte BLANK_COLOURS = colourByte(WHITE, BLACK);
    private static final byte[] NO_DATA = new byte[0];

    private int width;
    private int height;
    private int depth;
    /** Per layer, the characters of its cells in row-major order, or null if the layer is blank. */
    private byte[][] chars;
    /** Per layer, {@code textColour << 4 | backgroundColour} of each cell, or null if the layer is blank. */
    private byte[][] colours;

    private int cursorX;
    private int cursorY;
    private int cursorZ;
    private boolean cursorBlink;
    private int textColour = WHITE;
    private int backgroundColour = BLACK;
    private final Palette palette = new Palette(true);

    // Change tracking, server side.
    private final BitSet changedLayers = new BitSet();
    private boolean allLayersChanged = true;
    private boolean stateChanged = true;

    public HoloVolume(int width, int height, int depth) {
        setSize(width, height, depth);
    }

    private void setSize(int width, int height, int depth) {
        this.width = width;
        this.height = height;
        this.depth = depth;
        chars = new byte[depth][];
        colours = new byte[depth][];
    }

    static byte colourByte(int text, int background) {
        return (byte) ((text & 0xF) << 4 | (background & 0xF));
    }

    private static boolean isBlank(int character, byte colour) {
        return (character == ' ' || character == 0) && (colour & 0xF) == BLACK;
    }

    /** Characters beyond the terminal font's 256 glyphs are drawn as '?', as CC: Tweaked does. */
    private static byte terminalChar(char c) {
        return (byte) (c > 255 ? '?' : c);
    }

    /** Parses a blit colour digit. Like CC: Tweaked's renderer, anything that isn't a hex digit means black. */
    private static int parseColourDigit(byte digit) {
        int value = Character.digit((char) (digit & 0xFF), 16);
        return value < 0 ? BLACK : value;
    }

    // Size

    public synchronized int getWidth() {
        return width;
    }

    public synchronized int getHeight() {
        return height;
    }

    public synchronized int getDepth() {
        return depth;
    }

    /** Changes the size and blanks every cell. The cursor and colours are kept. */
    public synchronized void resize(int width, int height, int depth) {
        if (width == this.width && height == this.height && depth == this.depth) return;
        setSize(width, height, depth);
        allLayersChanged = true;
        stateChanged = true;
    }

    // Cursor and colours

    public synchronized int getCursorX() {
        return cursorX;
    }

    public synchronized int getCursorY() {
        return cursorY;
    }

    public synchronized int getCursorZ() {
        return cursorZ;
    }

    /** Moves the cursor. Coordinates are zero-based and may lie outside the volume, as on a terminal. */
    public synchronized void setCursorPos(int x, int y, int z) {
        if (x == cursorX && y == cursorY && z == cursorZ) return;
        cursorX = x;
        cursorY = y;
        cursorZ = z;
        stateChanged = true;
    }

    public synchronized boolean getCursorBlink() {
        return cursorBlink;
    }

    public synchronized void setCursorBlink(boolean blink) {
        if (blink == cursorBlink) return;
        cursorBlink = blink;
        stateChanged = true;
    }

    public synchronized int getTextColour() {
        return textColour;
    }

    public synchronized void setTextColour(int colour) {
        if (colour == textColour) return;
        textColour = colour;
        stateChanged = true;
    }

    public synchronized int getBackgroundColour() {
        return backgroundColour;
    }

    public synchronized void setBackgroundColour(int colour) {
        backgroundColour = colour;
    }

    /** The palette, indexed like CC: Tweaked's: index {@code 15 - colour}. Change it through {@link #setPaletteColour}. */
    public synchronized Palette getPalette() {
        return palette;
    }

    public synchronized double[] getPaletteColour(int index) {
        return palette.getColour(index).clone();
    }

    public synchronized void setPaletteColour(int index, double r, double g, double b) {
        palette.setColour(index, r, g, b);
        stateChanged = true;
    }

    private boolean cursorInRow() {
        return cursorY >= 0 && cursorY < height && cursorZ >= 0 && cursorZ < depth;
    }

    // Drawing

    /** Allocates a blank layer. */
    private void allocateLayer(int z) {
        int size = width * height;
        chars[z] = new byte[size];
        colours[z] = new byte[size];
        Arrays.fill(chars[z], SPACE);
        Arrays.fill(colours[z], BLANK_COLOURS);
    }

    /** Writes text at the cursor in the current colours, then moves the cursor past it. */
    public synchronized void write(String text) {
        int length = text.length();
        if (cursorInRow()) {
            int start = Math.max(0, -cursorX);
            int end = Math.min(length, width - cursorX);
            byte colour = colourByte(textColour, backgroundColour);
            int z = cursorZ;
            if (start < end && chars[z] == null) {
                // Writing blank cells into a blank layer changes nothing.
                for (int i = start; i < end; i++) {
                    if (!isBlank(terminalChar(text.charAt(i)) & 0xFF, colour)) {
                        allocateLayer(z);
                        break;
                    }
                }
            }
            if (start < end && chars[z] != null) {
                int base = cursorY * width + cursorX;
                for (int i = start; i < end; i++) {
                    chars[z][base + i] = terminalChar(text.charAt(i));
                    colours[z][base + i] = colour;
                }
                changedLayers.set(z);
            }
        }
        cursorX += length;
        stateChanged = true;
    }

    /**
     * Writes text with a text and background colour digit per character, then moves the cursor past it. The three
     * buffers must have the same number of bytes remaining.
     */
    public synchronized void blit(ByteBuffer text, ByteBuffer textColours, ByteBuffer backgroundColours) {
        int length = text.remaining();
        if (cursorInRow()) {
            int start = Math.max(0, -cursorX);
            int end = Math.min(length, width - cursorX);
            int z = cursorZ;
            int tp = text.position(), fp = textColours.position(), bp = backgroundColours.position();
            if (start < end && chars[z] == null) {
                for (int i = start; i < end; i++) {
                    byte colour = colourByte(parseColourDigit(textColours.get(fp + i)),
                            parseColourDigit(backgroundColours.get(bp + i)));
                    if (!isBlank(text.get(tp + i) & 0xFF, colour)) {
                        allocateLayer(z);
                        break;
                    }
                }
            }
            if (start < end && chars[z] != null) {
                int base = cursorY * width + cursorX;
                for (int i = start; i < end; i++) {
                    chars[z][base + i] = text.get(tp + i);
                    colours[z][base + i] = colourByte(parseColourDigit(textColours.get(fp + i)),
                            parseColourDigit(backgroundColours.get(bp + i)));
                }
                changedLayers.set(z);
            }
        }
        cursorX += length;
        stateChanged = true;
    }

    /** Fills every cell of the volume with a space in the current colours. */
    public synchronized void clear() {
        byte colour = colourByte(textColour, backgroundColour);
        for (int z = 0; z < depth; z++) {
            fillLayer(z, colour);
        }
        allLayersChanged = true;
    }

    /** Fills every cell of the cursor's layer with a space in the current colours. */
    public synchronized void clearLayer() {
        if (cursorZ < 0 || cursorZ >= depth) return;
        fillLayer(cursorZ, colourByte(textColour, backgroundColour));
        changedLayers.set(cursorZ);
    }

    private void fillLayer(int z, byte colour) {
        if ((colour & 0xF) == BLACK) {
            chars[z] = null;
            colours[z] = null;
        } else {
            if (chars[z] == null) allocateLayer(z);
            Arrays.fill(chars[z], SPACE);
            Arrays.fill(colours[z], colour);
        }
    }

    /** Fills the cursor's row, in the cursor's layer, with spaces in the current colours. */
    public synchronized void clearLine() {
        if (!cursorInRow()) return;
        byte colour = colourByte(textColour, backgroundColour);
        int z = cursorZ;
        if (chars[z] == null) {
            if ((colour & 0xF) == BLACK) return;
            allocateLayer(z);
        }
        int from = cursorY * width;
        Arrays.fill(chars[z], from, from + width, SPACE);
        Arrays.fill(colours[z], from, from + width, colour);
        changedLayers.set(z);
    }

    /**
     * Moves the contents of every layer up by {@code lines} rows (down if negative). Rows that scroll in are spaces in
     * the current colours.
     */
    public synchronized void scroll(int lines) {
        if (lines == 0) return;
        byte colour = colourByte(textColour, backgroundColour);
        boolean blankFill = (colour & 0xF) == BLACK;
        int shift = (int) Math.max(-height, Math.min(height, (long) lines));
        int kept = height - Math.abs(shift);
        for (int z = 0; z < depth; z++) {
            if (chars[z] == null) {
                if (blankFill) continue;
                allocateLayer(z);
            }
            byte[] c = chars[z], col = colours[z];
            int fillFrom, fillTo;
            if (shift > 0) {
                System.arraycopy(c, shift * width, c, 0, kept * width);
                System.arraycopy(col, shift * width, col, 0, kept * width);
                fillFrom = kept * width;
                fillTo = height * width;
            } else {
                System.arraycopy(c, 0, c, -shift * width, kept * width);
                System.arraycopy(col, 0, col, -shift * width, kept * width);
                fillFrom = 0;
                fillTo = -shift * width;
            }
            Arrays.fill(c, fillFrom, fillTo, SPACE);
            Arrays.fill(col, fillFrom, fillTo, colour);
        }
        allLayersChanged = true;
    }

    // Queries used by touch and rendering

    /** Whether the cell shows anything: a coloured background or a glyph. */
    public synchronized boolean isVisible(int x, int y, int z) {
        if (x < 0 || x >= width || y < 0 || y >= height || z < 0 || z >= depth || chars[z] == null) return false;
        int i = y * width + x;
        return !isBlank(chars[z][i] & 0xFF, colours[z][i]);
    }

    /**
     * What a layer draws, as packed ints, or null if the layer draws nothing.
     *
     * @param backgrounds runs of equal, non-black background colour in a row:
     *                    {@code x | length << 8 | y << 16 | colour << 24}
     * @param glyphs      visible characters: {@code x | y << 8 | character << 16 | colour << 24}
     */
    public record LayerMesh(int[] backgrounds, int[] glyphs) {
    }

    @Nullable
    public synchronized LayerMesh buildMesh(int z) {
        if (z < 0 || z >= depth || chars[z] == null) return null;
        byte[] c = chars[z], col = colours[z];
        int[] backgrounds = new int[16];
        int[] glyphs = new int[16];
        int backgroundCount = 0, glyphCount = 0;

        for (int y = 0; y < height; y++) {
            int row = y * width;
            int runStart = -1, runColour = BLACK;
            for (int x = 0; x <= width; x++) {
                int background = x < width ? col[row + x] & 0xF : BLACK;
                if (runStart >= 0 && background != runColour) {
                    if (backgroundCount == backgrounds.length) backgrounds = Arrays.copyOf(backgrounds, backgroundCount * 2);
                    backgrounds[backgroundCount++] = runStart | (x - runStart) << 8 | y << 16 | runColour << 24;
                    runStart = -1;
                }
                if (runStart < 0 && background != BLACK) {
                    runStart = x;
                    runColour = background;
                }
                if (x < width) {
                    int character = c[row + x] & 0xFF;
                    if (character != ' ' && character != 0) {
                        if (glyphCount == glyphs.length) glyphs = Arrays.copyOf(glyphs, glyphCount * 2);
                        glyphs[glyphCount++] = x | y << 8 | character << 16 | ((col[row + x] >> 4) & 0xF) << 24;
                    }
                }
            }
        }
        if (backgroundCount == 0 && glyphCount == 0) return null;
        return new LayerMesh(Arrays.copyOf(backgrounds, backgroundCount), Arrays.copyOf(glyphs, glyphCount));
    }

    // Synchronisation

    /**
     * The volume's state for a client, or part of it.
     *
     * @param reset     blank every layer before applying {@code layers}
     * @param layers    the layers included, each with its run-length encoded contents in {@code layerData}. Empty
     *                  data means a blank layer.
     * @param palette   the palette as 0xRRGGBB, indexed like {@link Palette}
     */
    public record Snapshot(boolean reset, int width, int height, int depth, int cursorX, int cursorY, int cursorZ,
                           boolean cursorBlink, int textColour, int[] palette, int[] layers, byte[][] layerData) {
        /** Splits the snapshot into parts of at most about {@code maxBytes} of layer data each. */
        public java.util.List<Snapshot> split(int maxBytes) {
            java.util.List<Snapshot> parts = new java.util.ArrayList<>();
            int start = 0;
            do {
                int end = start, bytes = 0;
                while (end < layers.length && (end == start || bytes + layerData[end].length <= maxBytes)) {
                    bytes += layerData[end].length;
                    end++;
                }
                parts.add(new Snapshot(reset && start == 0, width, height, depth, cursorX, cursorY, cursorZ,
                        cursorBlink, textColour, palette,
                        Arrays.copyOfRange(layers, start, end), Arrays.copyOfRange(layerData, start, end)));
                start = end;
            } while (start < layers.length);
            return parts;
        }
    }

    /** The changes since the last call, or null if there are none. Server side. */
    @Nullable
    public synchronized Snapshot takeChanges() {
        if (!allLayersChanged && !stateChanged && changedLayers.isEmpty()) return null;
        Snapshot snapshot = snapshot(allLayersChanged, allLayersChanged ? null : changedLayers);
        discardChanges();
        return snapshot;
    }

    /** Forgets the pending changes, when no client would receive them. Server side. */
    public synchronized void discardChanges() {
        allLayersChanged = false;
        stateChanged = false;
        changedLayers.clear();
    }

    /** The whole state, for a client that doesn't have it yet. Server side. */
    public synchronized Snapshot fullSnapshot() {
        return snapshot(true, null);
    }

    /** @param only the layers to include, or null for every allocated layer */
    private Snapshot snapshot(boolean reset, @Nullable BitSet only) {
        int[] layerIndices = new int[depth];
        byte[][] data = new byte[depth][];
        int count = 0;
        for (int z = 0; z < depth; z++) {
            if (only == null ? chars[z] == null : !only.get(z)) continue;
            byte[] encoded = encodeLayer(chars[z], colours[z]);
            if (encoded.length == 0) {
                // Free layers that have become blank.
                chars[z] = null;
                colours[z] = null;
                if (only == null) continue;
            }
            layerIndices[count] = z;
            data[count] = encoded;
            count++;
        }

        int[] rgb = new int[PALETTE_SIZE];
        for (int i = 0; i < PALETTE_SIZE; i++) rgb[i] = Palette.encodeRGB8(palette.getColour(i));

        return new Snapshot(reset, width, height, depth, cursorX, cursorY, cursorZ, cursorBlink, textColour, rgb,
                Arrays.copyOf(layerIndices, count), Arrays.copyOf(data, count));
    }

    /**
     * Applies a snapshot from the server. Client side.
     *
     * @return true if every layer was reset, false if only {@code snapshot.layers()} changed
     */
    public synchronized boolean apply(Snapshot snapshot) {
        boolean reset = snapshot.reset();
        if (snapshot.width() != width || snapshot.height() != height || snapshot.depth() != depth) {
            setSize(snapshot.width(), snapshot.height(), snapshot.depth());
            reset = true;
        } else if (reset) {
            Arrays.fill(chars, null);
            Arrays.fill(colours, null);
        }

        int size = width * height;
        for (int i = 0; i < snapshot.layers().length; i++) {
            int z = snapshot.layers()[i];
            if (z < 0 || z >= depth) continue;
            byte[] data = snapshot.layerData()[i];
            if (data.length == 0) {
                chars[z] = null;
                colours[z] = null;
                continue;
            }
            byte[] c = new byte[size], col = new byte[size];
            if (decodeLayer(data, c, col)) {
                chars[z] = c;
                colours[z] = col;
            } else {
                chars[z] = null;
                colours[z] = null;
            }
        }

        cursorX = snapshot.cursorX();
        cursorY = snapshot.cursorY();
        cursorZ = snapshot.cursorZ();
        cursorBlink = snapshot.cursorBlink();
        textColour = snapshot.textColour() & 0xF;
        for (int i = 0; i < PALETTE_SIZE && i < snapshot.palette().length; i++) {
            double[] rgb = Palette.decodeRGB8(snapshot.palette()[i]);
            palette.setColour(i, rgb[0], rgb[1], rgb[2]);
        }
        return reset;
    }

    // Run-length encoding: a sequence of (run length as a varint, character, colours).

    private static byte[] encodeLayer(@Nullable byte[] c, @Nullable byte[] col) {
        if (c == null || col == null) return NO_DATA;
        ByteArrayOutputStream out = new ByteArrayOutputStream(64);
        boolean blank = true;
        int i = 0;
        while (i < c.length) {
            byte character = c[i], colour = col[i];
            int j = i + 1;
            while (j < c.length && c[j] == character && col[j] == colour) j++;
            if (!isBlank(character & 0xFF, colour)) blank = false;
            int run = j - i;
            while ((run & ~0x7F) != 0) {
                out.write((run & 0x7F) | 0x80);
                run >>>= 7;
            }
            out.write(run);
            out.write(character);
            out.write(colour);
            i = j;
        }
        return blank ? NO_DATA : out.toByteArray();
    }

    /** @return false if the data is malformed or doesn't fill the layer exactly */
    private static boolean decodeLayer(byte[] data, byte[] c, byte[] col) {
        int p = 0, cell = 0;
        while (p < data.length) {
            int run = 0, shift = 0;
            byte b;
            do {
                if (p >= data.length || shift > 28) return false;
                b = data[p++];
                run |= (b & 0x7F) << shift;
                shift += 7;
            } while ((b & 0x80) != 0);
            if (p + 2 > data.length || run <= 0 || cell + run > c.length) return false;
            byte character = data[p++], colour = data[p++];
            Arrays.fill(c, cell, cell + run, character);
            Arrays.fill(col, cell, cell + run, colour);
            cell += run;
        }
        return cell == c.length;
    }
}

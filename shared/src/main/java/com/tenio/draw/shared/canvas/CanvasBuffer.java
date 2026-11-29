package com.tenio.draw.shared.canvas;

import java.util.Arrays;

/**
 * Indexed-color pixel buffer storing the logical drawing canvas ({@code width * height} bytes).
 *
 * <p>Each byte stores a palette index in {@code [0, ColorPalette.size() - 1]}.
 * Includes a pure-Java CRC32 calculation (no {@code java.util.zip} dependency) so checksum
 * verification works identically on Server, Desktop, and Web (TeaVM).
 */
public final class CanvasBuffer {

    private static final int[] CRC32_TABLE = buildCrc32Table();

    private final int width;
    private final int height;
    private final byte[] pixels;

    /**
     * Creates a blank canvas with the default logical resolution (1280x720).
     */
    public CanvasBuffer() {
        this(CanvasConfig.CANVAS_WIDTH, CanvasConfig.CANVAS_HEIGHT);
    }

    /**
     * Creates a blank canvas with the given dimensions.
     *
     * @param width  width in logical pixels
     * @param height height in logical pixels
     */
    public CanvasBuffer(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Canvas dimensions must be positive");
        }
        this.width = width;
        this.height = height;
        this.pixels = new byte[width * height];
    }

    /**
     * Computes the unsigned IEEE 802.3 CRC32 checksum of an arbitrary byte array.
     */
    public static long computeCrc32(byte[] data) {
        int crc = 0xFFFFFFFF;
        for (int i = 0; i < data.length; i++) {
            int tableIndex = (crc ^ data[i]) & 0xFF;
            crc = (crc >>> 8) ^ CRC32_TABLE[tableIndex];
        }
        return (crc ^ 0xFFFFFFFF) & 0xFFFFFFFFL;
    }

    private static int[] buildCrc32Table() {
        int[] table = new int[256];
        for (int i = 0; i < 256; i++) {
            int c = i;
            for (int k = 0; k < 8; k++) {
                if ((c & 1) != 0) {
                    c = 0xEDB88320 ^ (c >>> 1);
                } else {
                    c = c >>> 1;
                }
            }
            table[i] = c;
        }
        return table;
    }

    /**
     * Canvas width in logical pixels.
     */
    public int getWidth() {
        return width;
    }

    /**
     * Canvas height in logical pixels.
     */
    public int getHeight() {
        return height;
    }

    /**
     * Direct access to the underlying indexed pixel array (row-major, top-to-bottom).
     */
    public byte[] getPixels() {
        return pixels;
    }

    /**
     * Clears all pixels back to the background palette index (0).
     */
    public void clear() {
        Arrays.fill(pixels, (byte) CanvasConfig.BACKGROUND_COLOR_INDEX);
    }

    /**
     * Replaces the entire buffer contents with a copy of {@code source}.
     */
    public void copyFrom(byte[] source) {
        if (source == null || source.length != pixels.length) {
            throw new IllegalArgumentException("Source buffer length mismatch");
        }
        System.arraycopy(source, 0, pixels, 0, pixels.length);
    }

    /**
     * Copies the contents of another {@link CanvasBuffer} of identical dimensions.
     */
    public void copyFrom(CanvasBuffer other) {
        if (other.width != this.width || other.height != this.height) {
            throw new IllegalArgumentException("CanvasBuffer dimension mismatch");
        }
        System.arraycopy(other.pixels, 0, this.pixels, 0, this.pixels.length);
    }

    /**
     * Returns an independent copy of the raw pixel array.
     */
    public byte[] copyPixels() {
        return Arrays.copyOf(pixels, pixels.length);
    }

    /**
     * Returns the unsigned palette index at {@code (x, y)}.
     */
    public int getPixel(int x, int y) {
        return pixels[y * width + x] & 0xFF;
    }

    /**
     * Sets the palette index at {@code (x, y)} if within bounds.
     */
    public void setPixel(int x, int y, byte colorIndex) {
        if (x >= 0 && x < width && y >= 0 && y < height) {
            pixels[y * width + x] = colorIndex;
        }
    }

    /**
     * Computes the unsigned IEEE 802.3 CRC32 checksum of the current pixel buffer.
     */
    public long computeCrc32() {
        return computeCrc32(pixels);
    }
}

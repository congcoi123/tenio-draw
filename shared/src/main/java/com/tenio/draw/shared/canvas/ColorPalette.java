package com.tenio.draw.shared.canvas;

/**
 * Predefined 24-color palette shared deterministically across Server, Desktop, and Web clients.
 *
 * <p>Index {@code 0} is always the canvas background (pure white {@code 0xFFFFFFFF}).
 * Colors are stored in RGBA8888 format ({@code 0xRRGGBBAA}).
 */
public final class ColorPalette {

    /**
     * 24 curated RGBA8888 colors (index 0 = background white).
     */
    private static final int[] RGBA8888 = {
            0xFFFFFFFF, // 0  White (background / eraser)
            0x111827FF, // 1  Charcoal Black
            0x4B5563FF, // 2  Dark Gray
            0x9CA3AFFF, // 3  Light Gray
            0xDC2626FF, // 4  Crimson Red
            0xEF4444FF, // 5  Bright Red
            0xF97316FF, // 6  Orange
            0xF59E0BFF, // 7  Amber
            0xEAB308FF, // 8  Yellow
            0x84CC16FF, // 9  Lime
            0x22C55EFF, // 10 Green
            0x10B981FF, // 11 Emerald
            0x06B6D4FF, // 12 Cyan
            0x0EA5E9FF, // 13 Sky Blue
            0x2563EBFF, // 14 Royal Blue
            0x4F46E5FF, // 15 Indigo
            0x7C3AEDFF, // 16 Violet
            0xA855F7FF, // 17 Purple
            0xEC4899FF, // 18 Pink
            0xF43F5EFF, // 19 Rose
            0x92400EFF, // 20 Saddle Brown
            0xB45309FF, // 21 Ochre
            0xFDBA74FF, // 22 Peach
            0xBAE6FDFF  // 23 Ice Blue
    };

    private ColorPalette() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Returns the total number of colors in the palette.
     */
    public static int size() {
        return RGBA8888.length;
    }

    /**
     * Returns {@code true} if the color index is within palette bounds.
     */
    public static boolean isValidIndex(int index) {
        return index >= 0 && index < RGBA8888.length;
    }

    /**
     * Returns the RGBA8888 value for the given palette index.
     *
     * @param index palette index {@code [0, size() - 1]}
     * @return RGBA8888 integer
     * @throws IllegalArgumentException if the index is out of bounds
     */
    public static int getRgba8888(int index) {
        if (!isValidIndex(index)) {
            throw new IllegalArgumentException("Color index out of bounds: " + index);
        }
        return RGBA8888[index];
    }

    /**
     * Returns red component in {@code [0, 255]}.
     */
    public static int red(int rgba8888) {
        return (rgba8888 >>> 24) & 0xFF;
    }

    /**
     * Returns green component in {@code [0, 255]}.
     */
    public static int green(int rgba8888) {
        return (rgba8888 >>> 16) & 0xFF;
    }

    /**
     * Returns blue component in {@code [0, 255]}.
     */
    public static int blue(int rgba8888) {
        return (rgba8888 >>> 8) & 0xFF;
    }

    /**
     * Returns alpha component in {@code [0, 255]}.
     */
    public static int alpha(int rgba8888) {
        return rgba8888 & 0xFF;
    }
}

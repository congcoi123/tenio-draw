package com.tenio.draw.server.security;

import com.tenio.draw.shared.canvas.CanvasConfig;
import com.tenio.draw.shared.canvas.ColorPalette;

import java.util.regex.Pattern;

/**
 * Server-side input validation rules for display names, rooms, passwords, and drawing coordinates.
 */
public final class InputValidator {

    public static final int MIN_ROOM_CAPACITY = 2;
    public static final int MAX_ROOM_CAPACITY = 32;
    public static final int MAX_PASSWORD_LENGTH = 64;
    private static final Pattern DISPLAY_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_\\- ]{2,24}$");
    private static final Pattern ROOM_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_\\- ]{2,40}$");

    private InputValidator() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Validates and trims a user display name; returns {@code null} if invalid.
     */
    public static String sanitizeDisplayName(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (!DISPLAY_NAME_PATTERN.matcher(trimmed).matches()) {
            return null;
        }
        return trimmed;
    }

    /**
     * Validates and trims a room name; returns {@code null} if invalid.
     */
    public static String sanitizeRoomName(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (!ROOM_NAME_PATTERN.matcher(trimmed).matches()) {
            return null;
        }
        return trimmed;
    }

    /**
     * Returns {@code true} if an optional room password is null/empty (public) or within length limits.
     */
    public static boolean isValidOptionalPassword(String password) {
        return password == null || password.length() <= MAX_PASSWORD_LENGTH;
    }

    /**
     * Clamps room capacity into {@code [MIN_ROOM_CAPACITY, MAX_ROOM_CAPACITY]}.
     */
    public static int clampRoomCapacity(int requested) {
        if (requested <= 0) {
            return 12;
        }
        return Math.clamp(requested, MIN_ROOM_CAPACITY, MAX_ROOM_CAPACITY);
    }

    /**
     * Returns {@code true} if {@code (x, y)} lies inside the logical canvas bounds.
     */
    public static boolean isValidCoordinate(int x, int y) {
        return x >= 0 && x < CanvasConfig.CANVAS_WIDTH && y >= 0 && y < CanvasConfig.CANVAS_HEIGHT;
    }

    /**
     * Returns {@code true} if the brush size is within allowed bounds.
     */
    public static boolean isValidBrushSize(int brushSize) {
        return brushSize >= CanvasConfig.MIN_BRUSH_SIZE && brushSize <= CanvasConfig.MAX_BRUSH_SIZE;
    }

    /**
     * Returns {@code true} if the color index is within the predefined palette.
     */
    public static boolean isValidColorIndex(int colorIndex) {
        return ColorPalette.isValidIndex(colorIndex);
    }
}

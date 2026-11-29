package com.tenio.draw.shared.canvas;

/**
 * Shared logical canvas and protocol sizing constants.
 */
public final class CanvasConfig {

    /**
     * Logical canvas width in pixels (16:9 ratio matching 1920x1080 design target).
     */
    public static final int CANVAS_WIDTH = 1280;

    /**
     * Logical canvas height in pixels (16:9 ratio matching 1920x1080 design target).
     */
    public static final int CANVAS_HEIGHT = 720;

    /**
     * Total number of pixels in the logical canvas.
     */
    public static final int PIXEL_COUNT = CANVAS_WIDTH * CANVAS_HEIGHT;

    /**
     * Palette index representing the blank white canvas background.
     */
    public static final int BACKGROUND_COLOR_INDEX = 0;

    /**
     * Default pen color index (black).
     */
    public static final int DEFAULT_PEN_COLOR_INDEX = 1;

    /**
     * Minimum supported brush/eraser diameter in logical pixels.
     */
    public static final int MIN_BRUSH_SIZE = 1;

    /**
     * Maximum supported brush/eraser diameter in logical pixels.
     */
    public static final int MAX_BRUSH_SIZE = 40;

    /**
     * Default brush size in logical pixels.
     */
    public static final int DEFAULT_BRUSH_SIZE = 6;

    /**
     * Predefined brush size presets offered in the UI.
     */
    public static final int[] BRUSH_SIZE_PRESETS = {2, 6, 12, 20, 32};

    /**
     * Maximum chunk payload size for snapshot transfers (well below Netty's 64 KiB WS frame cap).
     */
    public static final int SNAPSHOT_CHUNK_BYTES = 24 * 1024;

    /**
     * Maximum RLE-compressed snapshot size accepted by client or server (2 MiB).
     */
    public static final int MAX_SNAPSHOT_COMPRESSED_BYTES = 2 * 1024 * 1024;

    /**
     * Minimum interval between fills or clears shared by all participants of a room.
     */
    public static final int BULK_OPERATION_COOLDOWN_SECONDS = 1;

    /**
     * Maximum number of recent operations kept in memory per room for delta catch-up.
     */
    public static final int ROOM_OP_HISTORY_CAPACITY = 512;

    private CanvasConfig() {
        throw new UnsupportedOperationException("Utility class");
    }
}

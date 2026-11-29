package com.tenio.draw.shared.model;

/**
 * Available collaborative drawing tools.
 */
public enum DrawingTool {

    /**
     * Freehand pen tool.
     */
    PEN((byte) 0, "Pen"),
    /**
     * Eraser tool (paints background color index 0).
     */
    ERASER((byte) 1, "Eraser"),
    /**
     * Scanline flood-fill bucket tool.
     */
    BUCKET((byte) 2, "Bucket");

    private final byte code;
    private final String displayName;

    DrawingTool(byte code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    /**
     * Resolves a {@link DrawingTool} from its wire byte code.
     *
     * @param code wire code
     * @return matching tool, or {@code null} if unknown
     */
    public static DrawingTool fromCode(byte code) {
        for (DrawingTool tool : values()) {
            if (tool.code == code) {
                return tool;
            }
        }
        return null;
    }

    /**
     * Wire protocol byte code.
     */
    public byte code() {
        return code;
    }

    /**
     * Human-readable tool name for UI display.
     */
    public String displayName() {
        return displayName;
    }
}

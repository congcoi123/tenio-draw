package com.tenio.draw.shared.model;

/**
 * Types of authoritative canvas mutations.
 */
public enum OpType {

    /**
     * Freehand pen stroke segment from (x0, y0) to (x1, y1).
     */
    STROKE_SEGMENT((byte) 1),
    /**
     * Freehand eraser segment from (x0, y0) to (x1, y1).
     */
    ERASE_SEGMENT((byte) 2),
    /**
     * Scanline flood fill starting at (x0, y0) with colorIndex.
     */
    FLOOD_FILL((byte) 3),
    /**
     * Full canvas clear back to background color index 0.
     */
    CLEAR_CANVAS((byte) 4);

    private final byte code;

    OpType(byte code) {
        this.code = code;
    }

    /**
     * Resolves an {@link OpType} from its wire byte code.
     *
     * @param code wire code
     * @return matching operation type, or {@code null} if unknown
     */
    public static OpType fromCode(byte code) {
        for (OpType type : values()) {
            if (type.code == code) {
                return type;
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
}

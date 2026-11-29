package com.tenio.draw.shared.model;

import java.util.Objects;

/**
 * Immutable drawing operation applied deterministically on both server and clients.
 *
 * @param seq        server-assigned monotonic sequence number (0 if uncommitted local prediction)
 * @param clientOpId client-generated operation ID used for reconciliation and deduplication
 * @param author     display name of the user who initiated the operation
 * @param opType     operation type (stroke, erase, flood fill, clear)
 * @param x0         start X coordinate in logical canvas space {@code [0, CANVAS_WIDTH - 1]}
 * @param y0         start Y coordinate in logical canvas space {@code [0, CANVAS_HEIGHT - 1]}
 * @param x1         end X coordinate in logical canvas space {@code [0, CANVAS_WIDTH - 1]}
 * @param y1         end Y coordinate in logical canvas space {@code [0, CANVAS_HEIGHT - 1]}
 * @param colorIndex palette index {@code [0, ColorPalette.size() - 1]}
 * @param brushSize  brush diameter in logical pixels {@code [MIN_BRUSH_SIZE, MAX_BRUSH_SIZE]}
 */
public record DrawingOp(
        long seq,
        long clientOpId,
        String author,
        OpType opType,
        int x0,
        int y0,
        int x1,
        int y1,
        int colorIndex,
        int brushSize
) {

    /**
     * Validates non-null required fields.
     */
    public DrawingOp {
        Objects.requireNonNull(author, "author must not be null");
        Objects.requireNonNull(opType, "opType must not be null");
    }

    /**
     * Returns a copy of this operation with an authoritative server sequence number.
     */
    public DrawingOp withSeq(long assignedSeq) {
        return new DrawingOp(assignedSeq, clientOpId, author, opType, x0, y0, x1, y1, colorIndex, brushSize);
    }
}

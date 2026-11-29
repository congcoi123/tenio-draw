package com.tenio.draw.shared.canvas;

import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.OpType;

/**
 * Deterministic, allocation-free integer rasterizer shared by Server, Desktop, and Web clients.
 *
 * <p>Because all platforms execute identical integer Bresenham line stepping, disk stamping,
 * and scanline flood fill, applying the same ordered {@link DrawingOp} stream guarantees
 * bit-for-bit identical canvas convergence.
 *
 * <p>Note: Not thread-safe on its own because it reuses a preallocated scanline stack;
 * callers must guard access (e.g., per-room lock on server, render thread on client).
 */
public final class CanvasRasterizer {

    private final int[] floodStack;

    /**
     * Creates a rasterizer with a preallocated scanline stack for zero-GC flood fills.
     */
    public CanvasRasterizer() {
        this(CanvasConfig.CANVAS_WIDTH, CanvasConfig.CANVAS_HEIGHT);
    }

    /**
     * Creates a rasterizer sized for the given canvas dimensions.
     */
    public CanvasRasterizer(int width, int height) {
        // Scanline flood fill stores (x, y) pairs; width * height * 2 ints is safely bounded.
        this.floodStack = new int[Math.max(1024, width * height * 2)];
    }

    /**
     * Applies a {@link DrawingOp} to the target {@link CanvasBuffer}.
     *
     * @param buffer target canvas buffer
     * @param op     drawing operation to apply
     */
    public void apply(CanvasBuffer buffer, DrawingOp op) {
        OpType type = op.opType();
        switch (type) {
            case STROKE_SEGMENT -> drawSegment(buffer, op.x0(), op.y0(), op.x1(), op.y1(),
                    (byte) op.colorIndex(), op.brushSize());
            case ERASE_SEGMENT -> drawSegment(
                    buffer, op.x0(), op.y0(), op.x1(), op.y1(),
                    (byte) CanvasConfig.BACKGROUND_COLOR_INDEX, op.brushSize()
            );
            case FLOOD_FILL -> floodFill(buffer, op.x0(), op.y0(), (byte) op.colorIndex());
            case CLEAR_CANVAS -> buffer.clear();
            default -> throw new IllegalArgumentException("Unsupported opType: " + type);
        }
    }

    /**
     * Draws a thick stroke segment using integer Bresenham stepping and filled circular stamps.
     */
    public void drawSegment(CanvasBuffer buffer, int x0, int y0, int x1, int y1, byte colorIndex, int brushSize) {
        int clampedSize = Math.clamp(brushSize, CanvasConfig.MIN_BRUSH_SIZE, CanvasConfig.MAX_BRUSH_SIZE);
        int radius = clampedSize / 2;

        int dx = Math.abs(x1 - x0);
        int dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;

        int cx = x0;
        int cy = y0;
        while (true) {
            stampCircle(buffer, cx, cy, radius, colorIndex);
            if (cx == x1 && cy == y1) {
                break;
            }
            int e2 = 2 * err;
            if (e2 >= dy) {
                err += dy;
                cx += sx;
            }
            if (e2 <= dx) {
                err += dx;
                cy += sy;
            }
        }
    }

    /**
     * Stamps a filled circle centered at {@code (cx, cy)} with the given integer radius.
     */
    public void stampCircle(CanvasBuffer buffer, int cx, int cy, int radius, byte colorIndex) {
        int width = buffer.getWidth();
        int height = buffer.getHeight();
        byte[] pixels = buffer.getPixels();

        if (radius <= 0) {
            if (cx >= 0 && cx < width && cy >= 0 && cy < height) {
                pixels[cy * width + cx] = colorIndex;
            }
            return;
        }

        int r2 = radius * radius;
        int minY = Math.max(0, cy - radius);
        int maxY = Math.min(height - 1, cy + radius);

        for (int y = minY; y <= maxY; y++) {
            int dy = y - cy;
            int dy2 = dy * dy;
            int minX = Math.max(0, cx - radius);
            int maxX = Math.min(width - 1, cx + radius);
            int rowOffset = y * width;
            for (int x = minX; x <= maxX; x++) {
                int dx = x - cx;
                if (dx * dx + dy2 <= r2) {
                    pixels[rowOffset + x] = colorIndex;
                }
            }
        }
    }

    /**
     * Performs an iterative, allocation-free scanline flood fill starting at {@code (startX, startY)}.
     *
     * @return {@code true} if at least one pixel changed color
     */
    public boolean floodFill(CanvasBuffer buffer, int startX, int startY, byte replacementColor) {
        int width = buffer.getWidth();
        int height = buffer.getHeight();
        if (startX < 0 || startX >= width || startY < 0 || startY >= height) {
            return false;
        }

        byte[] pixels = buffer.getPixels();
        byte targetColor = pixels[startY * width + startX];
        if (targetColor == replacementColor) {
            return false;
        }

        int sp = 0;
        floodStack[sp++] = startX;
        floodStack[sp++] = startY;

        while (sp > 0) {
            int y = floodStack[--sp];
            int x = floodStack[--sp];
            int rowOffset = y * width;

            if (pixels[rowOffset + x] != targetColor) {
                continue;
            }

            int left = x;
            while (left > 0 && pixels[rowOffset + left - 1] == targetColor) {
                left--;
            }

            int right = x;
            while (right < width - 1 && pixels[rowOffset + right + 1] == targetColor) {
                right++;
            }

            for (int px = left; px <= right; px++) {
                pixels[rowOffset + px] = replacementColor;
            }

            if (y > 0) {
                sp = pushSpans(pixels, (y - 1) * width, y - 1, left, right, targetColor, sp);
            }
            if (y < height - 1) {
                sp = pushSpans(pixels, (y + 1) * width, y + 1, left, right, targetColor, sp);
            }
        }

        return true;
    }

    private int pushSpans(byte[] pixels, int rowOffset, int y, int left, int right, byte targetColor, int sp) {
        boolean inSpan = false;
        for (int px = left; px <= right; px++) {
            if (pixels[rowOffset + px] == targetColor) {
                if (!inSpan) {
                    if (sp + 2 <= floodStack.length) {
                        floodStack[sp++] = px;
                        floodStack[sp++] = y;
                    }
                    inSpan = true;
                }
            } else {
                inSpan = false;
            }
        }
        return sp;
    }
}

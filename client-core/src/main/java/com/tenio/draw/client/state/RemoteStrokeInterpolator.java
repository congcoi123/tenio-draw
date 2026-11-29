package com.tenio.draw.client.state;

import com.tenio.draw.shared.canvas.CanvasBuffer;
import com.tenio.draw.shared.canvas.CanvasRasterizer;
import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.OpType;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Smoothly interpolates incoming remote stroke segments across a short visual window (~35 ms)
 * so remote strokes appear fluid even under UDP/network jitter, while always completing
 * deterministically at exact integer endpoints.
 */
public final class RemoteStrokeInterpolator {

    private static final float INTERPOLATION_DURATION_SECONDS = 0.035f;

    private final Deque<ActiveStroke> activeStrokes = new ArrayDeque<>();

    /**
     * Queues a remote stroke/erase segment for smooth interpolation onto {@code displayBuffer}.
     */
    public void enqueue(DrawingOp op) {
        activeStrokes.addLast(new ActiveStroke(op));
    }

    /**
     * Advances interpolation by {@code delta} seconds and stamps newly reached pixels onto
     * {@code displayBuffer}.
     *
     * @return {@code true} if any pixel was modified
     */
    public boolean advance(float delta, CanvasBuffer displayBuffer, CanvasRasterizer rasterizer) {
        if (activeStrokes.isEmpty()) {
            return false;
        }
        boolean changed = false;
        int count = activeStrokes.size();
        for (int i = 0; i < count; i++) {
            ActiveStroke stroke = activeStrokes.pollFirst();
            if (stroke == null) {
                break;
            }
            stroke.elapsed += delta;
            float t = Math.min(1.0f, stroke.elapsed / INTERPOLATION_DURATION_SECONDS);
            int targetX = Math.round(stroke.op.x0() + (stroke.op.x1() - stroke.op.x0()) * t);
            int targetY = Math.round(stroke.op.y0() + (stroke.op.y1() - stroke.op.y0()) * t);

            byte color = (stroke.op.opType() == OpType.ERASE_SEGMENT) ? (byte) 0 : (byte) stroke.op.colorIndex();
            rasterizer.drawSegment(displayBuffer, stroke.lastX, stroke.lastY, targetX, targetY, color,
                    stroke.op.brushSize());
            stroke.lastX = targetX;
            stroke.lastY = targetY;
            changed = true;

            if (t < 1.0f) {
                activeStrokes.addLast(stroke);
            }
        }
        return changed;
    }

    /**
     * Immediately finishes all in-flight interpolated strokes (e.g., before a flood fill or clear).
     */
    public void flushAll(CanvasBuffer displayBuffer, CanvasRasterizer rasterizer) {
        while (!activeStrokes.isEmpty()) {
            ActiveStroke stroke = activeStrokes.pollFirst();
            byte color = (stroke.op.opType() == OpType.ERASE_SEGMENT)
                    ? (byte) 0 : (byte) stroke.op.colorIndex();
            rasterizer.drawSegment(
                    displayBuffer, stroke.lastX, stroke.lastY,
                    stroke.op.x1(), stroke.op.y1(), color, stroke.op.brushSize());
        }
    }

    /**
     * @return whether all visual interpolation segments have finished
     */
    public boolean isIdle() {
        return activeStrokes.isEmpty();
    }

    public void clear() {
        activeStrokes.clear();
    }

    private static final class ActiveStroke {
        final DrawingOp op;
        float elapsed;
        int lastX;
        int lastY;

        ActiveStroke(DrawingOp op) {
            this.op = op;
            this.lastX = op.x0();
            this.lastY = op.y0();
        }
    }
}

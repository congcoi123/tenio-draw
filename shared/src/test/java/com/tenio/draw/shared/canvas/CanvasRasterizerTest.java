package com.tenio.draw.shared.canvas;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.OpType;
import org.junit.jupiter.api.Test;

class CanvasRasterizerTest {

  @Test
  void identicalOpStreamsProduceBitForBitIdenticalCanvases() {
    CanvasBuffer canvasA = new CanvasBuffer(128, 72);
    CanvasBuffer canvasB = new CanvasBuffer(128, 72);
    CanvasRasterizer rastA = new CanvasRasterizer(128, 72);
    CanvasRasterizer rastB = new CanvasRasterizer(128, 72);

    DrawingOp[] ops = {
        new DrawingOp(1, 1, "alice", OpType.STROKE_SEGMENT, 10, 10, 60, 10, 4, 4),
        new DrawingOp(2, 2, "alice", OpType.STROKE_SEGMENT, 60, 10, 60, 50, 4, 4),
        new DrawingOp(3, 3, "alice", OpType.STROKE_SEGMENT, 60, 50, 10, 50, 4, 4),
        new DrawingOp(4, 4, "alice", OpType.STROKE_SEGMENT, 10, 50, 10, 10, 4, 4),
        new DrawingOp(5, 1, "bob", OpType.FLOOD_FILL, 30, 30, 30, 30, 14, 1),
        new DrawingOp(6, 2, "bob", OpType.ERASE_SEGMENT, 20, 20, 40, 40, 0, 8)
    };

    for (DrawingOp op : ops) {
      rastA.apply(canvasA, op);
      rastB.apply(canvasB, op);
    }

    assertArrayEquals(canvasA.getPixels(), canvasB.getPixels());
    assertEquals(canvasA.computeCrc32(), canvasB.computeCrc32());
    assertEquals(14, canvasA.getPixel(50, 20));
    assertEquals(0, canvasA.getPixel(30, 30)); // erased diagonal
  }

  @Test
  void floodFillRespectsEnclosedBoundaryAndRejectsSameColor() {
    CanvasBuffer buffer = new CanvasBuffer(64, 64);
    CanvasRasterizer rasterizer = new CanvasRasterizer(64, 64);

    // Draw closed box around [10..30, 10..30]
    rasterizer.drawSegment(buffer, 10, 10, 30, 10, (byte) 1, 2);
    rasterizer.drawSegment(buffer, 30, 10, 30, 30, (byte) 1, 2);
    rasterizer.drawSegment(buffer, 30, 30, 10, 30, (byte) 1, 2);
    rasterizer.drawSegment(buffer, 10, 30, 10, 10, (byte) 1, 2);

    assertTrue(rasterizer.floodFill(buffer, 20, 20, (byte) 6));
    assertFalse(rasterizer.floodFill(buffer, 20, 20, (byte) 6));
    assertEquals(6, buffer.getPixel(20, 20));
    assertEquals(0, buffer.getPixel(2, 2)); // outside box untouched
  }

  @Test
  void clearResetsAllPixelsToZero() {
    CanvasBuffer buffer = new CanvasBuffer(64, 64);
    CanvasRasterizer rasterizer = new CanvasRasterizer(64, 64);
    rasterizer.floodFill(buffer, 0, 0, (byte) 9);
    assertEquals(9, buffer.getPixel(32, 32));

    rasterizer.apply(buffer, new DrawingOp(2, 1, "alice", OpType.CLEAR_CANVAS, 0, 0, 0, 0, 0, 1));
    assertEquals(0, buffer.getPixel(32, 32));
  }
}

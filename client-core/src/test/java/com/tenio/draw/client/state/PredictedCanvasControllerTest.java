package com.tenio.draw.client.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tenio.draw.shared.canvas.CanvasBuffer;
import com.tenio.draw.shared.canvas.CanvasRasterizer;
import com.tenio.draw.shared.canvas.RleCodec;
import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.OpType;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Verifies client-side prediction, server reconciliation, duplicate detection,
 * out-of-order UDP delivery, and packet-loss recovery without requiring an OpenGL context.
 */
class PredictedCanvasControllerTest {

  @Test
  void outOfOrderUdpAndPacketLossRecoveryConvergeToServerAuthoritativeState() {
    int width = 128;
    int height = 72;
    CanvasBuffer serverBuffer = new CanvasBuffer(width, height);
    CanvasRasterizer serverRast = new CanvasRasterizer(width, height);

    PredictedCanvasController client = new PredictedCanvasController(width, height);
    client.reset("Alice");

    // Load initial blank snapshot at seq=0
    byte[] blankRle = RleCodec.encode(serverBuffer.getPixels());
    client.beginSnapshot(0L, 1);
    client.addSnapshotChunk(0L, 0, blankRle);
    assertTrue(client.endSnapshot(0L, serverBuffer.computeCrc32()));

    // Local user predicts op clientOpId=1
    DrawingOp localPred = new DrawingOp(0, 1L, "Alice", OpType.STROKE_SEGMENT, 10, 10, 50, 10, 4, 4);
    client.predictLocalOp(localPred);
    assertEquals(1, client.getPendingLocalCount());

    // Server receives Bob's op first (seq=1), then Alice's op (seq=2), then Bob's op (seq=3)
    DrawingOp op1 = new DrawingOp(1L, 1L, "Bob", OpType.STROKE_SEGMENT, 20, 5, 20, 40, 14, 4);
    DrawingOp op2 = localPred.withSeq(2L);
    DrawingOp op3 = new DrawingOp(3L, 2L, "Bob", OpType.FLOOD_FILL, 60, 60, 60, 60, 8, 1);

    serverRast.apply(serverBuffer, op1);
    serverRast.apply(serverBuffer, op2);
    serverRast.apply(serverBuffer, op3);

    // Simulate UDP packet loss: op1 is dropped, op3 arrives before op2, and duplicate op3 arrives!
    client.onAuthoritativeOp(op3);
    client.onAuthoritativeOp(op3); // duplicate
    client.onAuthoritativeOp(op2);

    List<Long> requestedFromSeqs = new ArrayList<>();
    client.update(0.100f, requestedFromSeqs::add);
    assertEquals(List.of(1L), requestedFromSeqs, "Client should request missed seq=1 over TCP");

    // Server delivers missed op1 via OP_SYNC_BATCH
    client.onAuthoritativeOp(op1);
    // Advance interpolation window so all strokes finish
    client.update(0.100f, requestedFromSeqs::add);

    assertEquals(3L, client.getLastAppliedSeq());
    assertEquals(0, client.getPendingLocalCount());
    assertEquals(serverBuffer.computeCrc32(), client.getAuthoritativeBuffer().computeCrc32());
    assertEquals(serverBuffer.computeCrc32(), client.getDisplayBuffer().computeCrc32());
  }
}

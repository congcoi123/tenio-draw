package com.tenio.draw.server.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tenio.draw.shared.canvas.CanvasBuffer;
import com.tenio.draw.shared.canvas.CanvasRasterizer;
import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.OpType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class RoomCanvasStateConcurrencyTest {

  @Test
  void sixteenConcurrentWritersProduceDeterministicContiguousSequenceAndConvergentCanvas()
      throws Exception {
    int threads = 16;
    int opsPerThread = 40;
    RoomCanvasState state = new RoomCanvasState(256, 144);

    List<DrawingOp> committed = Collections.synchronizedList(new ArrayList<>());
    CountDownLatch startGate = new CountDownLatch(1);
    CountDownLatch doneGate = new CountDownLatch(threads);
    ExecutorService pool = Executors.newFixedThreadPool(threads);

    try {
      for (int t = 0; t < threads; t++) {
        final int workerId = t;
        pool.submit(() -> {
          try {
            startGate.await();
            String author = "user-" + workerId;
            for (int i = 1; i <= opsPerThread; i++) {
              OpType type = (i % 15 == 0) ? OpType.FLOOD_FILL
                  : (i % 7 == 0 ? OpType.ERASE_SEGMENT : OpType.STROKE_SEGMENT);
              int x0 = (workerId * 13 + i * 3) % 256;
              int y0 = (workerId * 7 + i * 5) % 144;
              int x1 = (x0 + 11) % 256;
              int y1 = (y0 + 9) % 144;
              DrawingOp req = new DrawingOp(0, i, author, type, x0, y0, x1, y1, (workerId % 20) + 1, 4);
              Optional<DrawingOp> result = state.applyOperation(req);
              result.ifPresent(committed::add);
            }
          } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
          } finally {
            doneGate.countDown();
          }
        });
      }

      startGate.countDown();
      assertTrue(doneGate.await(15, TimeUnit.SECONDS), "Concurrent writers should finish without deadlock");
    } finally {
      pool.shutdownNow();
    }

    int expectedTotal = threads * opsPerThread;
    assertEquals(expectedTotal, committed.size());
    assertEquals(expectedTotal, state.getCurrentSeq());

    // Replay all committed ops in authoritative seq order on an independent CanvasBuffer
    committed.sort(Comparator.comparingLong(DrawingOp::seq));
    CanvasBuffer replayBuffer = new CanvasBuffer(256, 144);
    CanvasRasterizer replayRasterizer = new CanvasRasterizer(256, 144);
    for (int i = 0; i < committed.size(); i++) {
      assertEquals(i + 1L, committed.get(i).seq());
      replayRasterizer.apply(replayBuffer, committed.get(i));
    }

    assertEquals(state.getCurrentCrc32(), replayBuffer.computeCrc32());
  }

  @Test
  void duplicateClientOpIdIsRejected() {
    RoomCanvasState state = new RoomCanvasState(64, 64);
    DrawingOp op = new DrawingOp(0, 10L, "alice", OpType.STROKE_SEGMENT, 1, 1, 5, 5, 4, 2);

    assertTrue(state.applyOperation(op).isPresent());
    assertFalse(state.applyOperation(op).isPresent());
    assertEquals(1L, state.getCurrentSeq());
  }
}

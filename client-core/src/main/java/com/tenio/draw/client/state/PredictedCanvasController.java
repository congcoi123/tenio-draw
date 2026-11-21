package com.tenio.draw.client.state;

import com.tenio.draw.shared.canvas.CanvasBuffer;
import com.tenio.draw.shared.canvas.CanvasConfig;
import com.tenio.draw.shared.canvas.CanvasRasterizer;
import com.tenio.draw.shared.canvas.RleCodec;
import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.OpType;
import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.LongConsumer;

/**
 * Pure-Java client-side canvas synchronization engine implementing:
 * <ul>
 *   <li><b>Client-side prediction</b>: immediate local stroke rendering with 0 ms latency.</li>
 *   <li><b>Remote stroke interpolation</b>: smooth playback of incoming remote segments.</li>
 *   <li><b>Authoritative ordering &amp; deduplication</b>: {@code TreeMap} reorder buffer + sequence tracking.</li>
 *   <li><b>UDP packet-loss recovery</b>: automatic {@code OP_SYNC_REQ} after a short gap timeout.</li>
 *   <li><b>Server reconciliation</b>: replays unconfirmed local ops over authoritative state when interleaved.</li>
 *   <li><b>Chunked snapshot reassembly</b>: CRC32-verified snapshot load + live op replay.</li>
 * </ul>
 */
public final class PredictedCanvasController {

  private static final float GAP_SYNC_TIMEOUT_SECONDS = 0.080f;
  private static final int GAP_SYNC_IMMEDIATE_BUFFER_THRESHOLD = 12;

  private final CanvasBuffer authoritativeBuffer;
  private final CanvasBuffer displayBuffer;
  private final CanvasRasterizer rasterizer;
  private final RemoteStrokeInterpolator interpolator = new RemoteStrokeInterpolator();

  private final Deque<DrawingOp> pendingLocalOps = new ArrayDeque<>();
  private final TreeMap<Long, DrawingOp> reorderBuffer = new TreeMap<>();

  private String localUser;
  private long lastAppliedSeq;
  private boolean snapshotReady;
  private boolean dirty;
  private float gapTimer;
  private boolean syncRequestedForGap;

  // Snapshot reassembly state
  private long incomingSnapshotSeq;
  private int incomingSnapshotChunks;
  private byte[][] snapshotChunkSlots;
  private int receivedSnapshotChunks;

  public PredictedCanvasController() {
    this(CanvasConfig.CANVAS_WIDTH, CanvasConfig.CANVAS_HEIGHT);
  }

  public PredictedCanvasController(int width, int height) {
    this.authoritativeBuffer = new CanvasBuffer(width, height);
    this.displayBuffer = new CanvasBuffer(width, height);
    this.rasterizer = new CanvasRasterizer(width, height);
  }

  /** Resets all state when entering a new room. */
  public void reset(String localUser) {
    this.localUser = localUser;
    this.authoritativeBuffer.clear();
    this.displayBuffer.clear();
    this.pendingLocalOps.clear();
    this.reorderBuffer.clear();
    this.interpolator.clear();
    this.lastAppliedSeq = 0L;
    this.snapshotReady = false;
    this.dirty = true;
    this.gapTimer = 0f;
    this.syncRequestedForGap = false;
    this.snapshotChunkSlots = null;
  }

  /** Begins receiving a chunked RLE canvas snapshot from the server. */
  public void beginSnapshot(long seq, int totalChunks) {
    this.incomingSnapshotSeq = seq;
    this.incomingSnapshotChunks = Math.max(1, totalChunks);
    this.snapshotChunkSlots = new byte[this.incomingSnapshotChunks][];
    this.receivedSnapshotChunks = 0;
  }

  /** Stores a single snapshot chunk. */
  public void addSnapshotChunk(long seq, int chunkIndex, byte[] data) {
    if (snapshotChunkSlots == null || seq != incomingSnapshotSeq) {
      return;
    }
    if (chunkIndex >= 0 && chunkIndex < snapshotChunkSlots.length && snapshotChunkSlots[chunkIndex] == null) {
      snapshotChunkSlots[chunkIndex] = data;
      receivedSnapshotChunks++;
    }
  }

  /**
   * Finalizes snapshot assembly, verifies CRC32, and replays any live operations buffered
   * with {@code seq > snapshotSeq}.
   *
   * @return {@code true} if snapshot decoded and verified cleanly
   */
  public boolean endSnapshot(long seq, long expectedCrc32) {
    if (snapshotChunkSlots == null || seq != incomingSnapshotSeq || receivedSnapshotChunks != incomingSnapshotChunks) {
      return false;
    }
    ByteArrayOutputStream combined = new ByteArrayOutputStream();
    for (byte[] slot : snapshotChunkSlots) {
      if (slot != null) {
        combined.write(slot, 0, slot.length);
      }
    }
    snapshotChunkSlots = null;

    byte[] raw = RleCodec.decode(
        combined.toByteArray(), authoritativeBuffer.getWidth() * authoritativeBuffer.getHeight());
    authoritativeBuffer.copyFrom(raw);
    if (authoritativeBuffer.computeCrc32() != expectedCrc32) {
      return false;
    }

    lastAppliedSeq = seq;
    snapshotReady = true;
    pendingLocalOps.clear();
    interpolator.clear();
    displayBuffer.copyFrom(authoritativeBuffer);

    // Drop stale buffered ops <= snapshotSeq and apply any contiguous ops > snapshotSeq.
    reorderBuffer.headMap(seq, true).clear();
    drainContiguousAuthoritativeOps(false);
    dirty = true;
    return true;
  }

  /**
   * Applies a local stroke/erase immediately to {@code displayBuffer} for 0 ms visual latency
   * while tracking it in {@code pendingLocalOps} for server reconciliation.
   */
  public void predictLocalOp(DrawingOp localOp) {
    if (!snapshotReady) {
      return;
    }
    if (localOp.opType() == OpType.STROKE_SEGMENT || localOp.opType() == OpType.ERASE_SEGMENT) {
      pendingLocalOps.addLast(localOp);
      rasterizer.apply(displayBuffer, localOp);
      dirty = true;
    }
  }

  /**
   * Handles an authoritative operation received from the server (via UDP, WebSocket, or OP_SYNC_BATCH).
   */
  public void onAuthoritativeOp(DrawingOp op) {
    if (op.seq() <= 0) {
      return;
    }
    if (snapshotReady && op.seq() <= lastAppliedSeq) {
      return; // Duplicate packet
    }
    if (reorderBuffer.containsKey(op.seq())) {
      return; // Already buffered
    }
    reorderBuffer.put(op.seq(), op);

    if (snapshotReady) {
      drainContiguousAuthoritativeOps(true);
    }
  }

  /**
   * Advances remote stroke interpolation and checks for UDP sequence gaps.
   *
   * @param delta         frame delta in seconds
   * @param syncRequester callback invoked with {@code fromSeq} when a gap requires TCP recovery
   */
  public void update(float delta, LongConsumer syncRequester) {
    if (!snapshotReady) {
      return;
    }
    if (interpolator.advance(delta, displayBuffer, rasterizer)) {
      dirty = true;
    }

    if (!reorderBuffer.isEmpty()) {
      gapTimer += delta;
      boolean exceedsBuffer = reorderBuffer.size() >= GAP_SYNC_IMMEDIATE_BUFFER_THRESHOLD;
      if (!syncRequestedForGap && (gapTimer >= GAP_SYNC_TIMEOUT_SECONDS || exceedsBuffer)) {
        syncRequestedForGap = true;
        syncRequester.accept(lastAppliedSeq + 1L);
      }
    } else {
      gapTimer = 0f;
      syncRequestedForGap = false;
    }
  }

  private void drainContiguousAuthoritativeOps(boolean interpolateRemote) {
    boolean reconciledRebuildNeeded = false;

    while (!reorderBuffer.isEmpty()) {
      Map.Entry<Long, DrawingOp> first = reorderBuffer.firstEntry();
      if (first.getKey() != lastAppliedSeq + 1L) {
        break;
      }
      reorderBuffer.pollFirstEntry();
      DrawingOp op = first.getValue();
      lastAppliedSeq = op.seq();
      gapTimer = 0f;
      syncRequestedForGap = false;

      // Apply to authoritative buffer in exact server seq order.
      rasterizer.apply(authoritativeBuffer, op);

      boolean isLocal = localUser != null && localUser.equals(op.author());
      if (isLocal && !pendingLocalOps.isEmpty()
          && pendingLocalOps.peekFirst().clientOpId() == op.clientOpId()) {
        // Exact prediction match — no visual rebuild needed!
        pendingLocalOps.pollFirst();
      } else if (isLocal && removeMatchingPending(op.clientOpId())) {
        reconciledRebuildNeeded = true;
      } else {
        // Remote op (or non-predicted local flood fill / clear).
        if (!pendingLocalOps.isEmpty() || op.opType() == OpType.FLOOD_FILL
            || op.opType() == OpType.CLEAR_CANVAS) {
          reconciledRebuildNeeded = true;
        } else if (interpolateRemote
            && (op.opType() == OpType.STROKE_SEGMENT || op.opType() == OpType.ERASE_SEGMENT)) {
          interpolator.enqueue(op);
        } else {
          rasterizer.apply(displayBuffer, op);
          dirty = true;
        }
      }
    }

    if (reconciledRebuildNeeded) {
      interpolator.clear();
      displayBuffer.copyFrom(authoritativeBuffer);
      for (DrawingOp pending : pendingLocalOps) {
        rasterizer.apply(displayBuffer, pending);
      }
      dirty = true;
    }
  }

  private boolean removeMatchingPending(long clientOpId) {
    return pendingLocalOps.removeIf(op -> op.clientOpId() == clientOpId);
  }

  public boolean isSnapshotReady() {
    return snapshotReady;
  }

  public long getLastAppliedSeq() {
    return lastAppliedSeq;
  }

  public int getPendingLocalCount() {
    return pendingLocalOps.size();
  }

  public CanvasBuffer getAuthoritativeBuffer() {
    return authoritativeBuffer;
  }

  public CanvasBuffer getDisplayBuffer() {
    return displayBuffer;
  }

  public boolean consumeDirtyFlag() {
    boolean wasDirty = dirty;
    dirty = false;
    return wasDirty;
  }
}

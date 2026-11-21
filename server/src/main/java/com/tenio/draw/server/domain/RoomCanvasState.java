package com.tenio.draw.server.domain;

import com.tenio.draw.shared.canvas.CanvasBuffer;
import com.tenio.draw.shared.canvas.CanvasConfig;
import com.tenio.draw.shared.canvas.CanvasRasterizer;
import com.tenio.draw.shared.canvas.RleCodec;
import com.tenio.draw.shared.model.DrawingOp;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Authoritative, thread-safe canvas state owned by a single {@link DrawingRoom}.
 *
 * <p>All mutations and snapshot reads are serialized under a single per-room {@link ReentrantLock}.
 * Network I/O and database persistence must never be performed while holding this lock.
 */
public final class RoomCanvasState {

  /** Immutable compressed canvas snapshot for network transfer or database persistence. */
  public record SnapshotData(long seq, int width, int height, byte[] rleBytes, long crc32) {
  }

  /** Result of attempting to fetch missed operations starting at {@code fromSeq}. */
  public record DeltaResult(boolean requiresSnapshot, long currentSeq, List<DrawingOp> ops) {
  }

  private final ReentrantLock lock = new ReentrantLock();
  private final CanvasBuffer buffer;
  private final CanvasRasterizer rasterizer;
  private final ArrayDeque<DrawingOp> history;
  private final Map<String, Long> lastClientOpByAuthor = new HashMap<>();
  private long seq;
  private boolean dirty;

  /** Creates a blank room canvas state at sequence 0. */
  public RoomCanvasState() {
    this(CanvasConfig.CANVAS_WIDTH, CanvasConfig.CANVAS_HEIGHT);
  }

  /** Creates a room canvas state with custom dimensions (useful for unit tests). */
  public RoomCanvasState(int width, int height) {
    this.buffer = new CanvasBuffer(width, height);
    this.rasterizer = new CanvasRasterizer(width, height);
    this.history = new ArrayDeque<>(CanvasConfig.ROOM_OP_HISTORY_CAPACITY);
    this.seq = 0L;
    this.dirty = false;
  }

  /** Restores persisted RLE snapshot bytes on server startup. */
  public void restoreSnapshot(long restoredSeq, byte[] rleBytes) {
    lock.lock();
    try {
      byte[] raw = RleCodec.decode(rleBytes, buffer.getWidth() * buffer.getHeight());
      buffer.copyFrom(raw);
      this.seq = restoredSeq;
      this.history.clear();
      this.lastClientOpByAuthor.clear();
      this.dirty = false;
    } finally {
      lock.unlock();
    }
  }

  /**
   * Atomically validates deduplication, assigns the next monotonic sequence number,
   * rasterizes the operation into the authoritative canvas, and appends to history.
   *
   * @param incoming uncommitted drawing operation from a client
   * @return committed {@link DrawingOp} with authoritative {@code seq}, or {@link Optional#empty()}
   *         if this {@code (author, clientOpId)} was already processed (duplicate)
   */
  public Optional<DrawingOp> applyOperation(DrawingOp incoming) {
    lock.lock();
    try {
      Long prevClientOp = lastClientOpByAuthor.get(incoming.author());
      if (incoming.clientOpId() > 0 && prevClientOp != null && incoming.clientOpId() <= prevClientOp) {
        return Optional.empty();
      }

      long nextSeq = ++seq;
      DrawingOp committed = incoming.withSeq(nextSeq);
      rasterizer.apply(buffer, committed);

      if (incoming.clientOpId() > 0) {
        lastClientOpByAuthor.put(incoming.author(), incoming.clientOpId());
      }
      if (history.size() >= CanvasConfig.ROOM_OP_HISTORY_CAPACITY) {
        history.removeFirst();
      }
      history.addLast(committed);
      dirty = true;
      return Optional.of(committed);
    } finally {
      lock.unlock();
    }
  }

  /**
   * Returns missed operations with {@code seq >= fromSeq} if they are still inside the ring buffer;
   * otherwise signals that the client must receive a full chunked snapshot.
   */
  public DeltaResult getOperationsSince(long fromSeq) {
    lock.lock();
    try {
      if (fromSeq > seq) {
        return new DeltaResult(false, seq, List.of());
      }
      if (history.isEmpty() || fromSeq < history.peekFirst().seq()) {
        return new DeltaResult(true, seq, List.of());
      }
      List<DrawingOp> result = new ArrayList<>();
      for (DrawingOp op : history) {
        if (op.seq() >= fromSeq) {
          result.add(op);
        }
      }
      return new DeltaResult(false, seq, result);
    } finally {
      lock.unlock();
    }
  }

  /** Captures an immutable RLE-compressed snapshot + CRC32 under the room lock. */
  public SnapshotData captureSnapshot() {
    lock.lock();
    try {
      byte[] rle = RleCodec.encode(buffer.getPixels());
      long crc = buffer.computeCrc32();
      return new SnapshotData(seq, buffer.getWidth(), buffer.getHeight(), rle, crc);
    } finally {
      lock.unlock();
    }
  }

  /**
   * Captures a snapshot only if the canvas has been modified since the last persistence flush,
   * and clears the dirty flag atomically.
   */
  public Optional<SnapshotData> captureSnapshotIfDirty() {
    lock.lock();
    try {
      if (!dirty) {
        return Optional.empty();
      }
      byte[] rle = RleCodec.encode(buffer.getPixels());
      long crc = buffer.computeCrc32();
      dirty = false;
      return Optional.of(new SnapshotData(seq, buffer.getWidth(), buffer.getHeight(), rle, crc));
    } finally {
      lock.unlock();
    }
  }

  /** Returns the current authoritative sequence number. */
  public long getCurrentSeq() {
    lock.lock();
    try {
      return seq;
    } finally {
      lock.unlock();
    }
  }

  /** Returns the current CRC32 checksum of the authoritative canvas. */
  public long getCurrentCrc32() {
    lock.lock();
    try {
      return buffer.computeCrc32();
    } finally {
      lock.unlock();
    }
  }

  /** Removes per-author dedup tracking when a user leaves permanently. */
  public void clearAuthorState(String author) {
    lock.lock();
    try {
      lastClientOpByAuthor.remove(author);
    } finally {
      lock.unlock();
    }
  }
}

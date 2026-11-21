package com.tenio.draw.server.persistence;

import com.tenio.common.logger.SystemLogger;
import com.tenio.draw.server.domain.DrawingRoom;
import com.tenio.draw.server.domain.RoomCanvasState;
import java.util.Collection;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Non-blocking asynchronous database worker that decouples H2/MySQL I/O from TenIO network
 * and per-session drawing threads.
 *
 * <p>Uses a bounded queue for room metadata writes and a periodic 5-second debounced flusher
 * for dirty canvas snapshots, plus synchronous {@link #flushAndShutdown(Collection)} on teardown.
 */
public final class PersistenceWorker extends SystemLogger {

  private static final int MAX_PENDING_TASKS = 512;
  private static final long SNAPSHOT_FLUSH_INTERVAL_SECONDS = 5L;

  private final RoomRepository roomRepository;
  private final CanvasSnapshotRepository snapshotRepository;
  private final ExecutorService writeExecutor;
  private final ScheduledExecutorService flushScheduler;

  public PersistenceWorker(
      RoomRepository roomRepository,
      CanvasSnapshotRepository snapshotRepository,
      Supplier<Collection<DrawingRoom>> activeRoomsSupplier) {
    this.roomRepository = roomRepository;
    this.snapshotRepository = snapshotRepository;
    this.writeExecutor = new ThreadPoolExecutor(
        1,
        1,
        0L,
        TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(MAX_PENDING_TASKS),
        runnable -> {
          Thread thread = new Thread(runnable, "tenio-draw-db-writer");
          thread.setDaemon(true);
          return thread;
        },
        new ThreadPoolExecutor.CallerRunsPolicy());

    this.flushScheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
      Thread thread = new Thread(runnable, "tenio-draw-snapshot-flusher");
      thread.setDaemon(true);
      return thread;
    });

    this.flushScheduler.scheduleWithFixedDelay(
        () -> flushDirtyRooms(activeRoomsSupplier.get()),
        SNAPSHOT_FLUSH_INTERVAL_SECONDS,
        SNAPSHOT_FLUSH_INTERVAL_SECONDS,
        TimeUnit.SECONDS);
  }

  /** Asynchronously persists room metadata. */
  public void saveRoomAsync(DrawingRoom room) {
    long now = System.currentTimeMillis();
    PersistedRoom record = new PersistedRoom(
        room.getId(),
        room.getName(),
        room.getPasswordHash(),
        room.getMaxParticipants(),
        room.getOwnerIdentity(),
        now,
        now);
    writeExecutor.execute(() -> {
      try {
        roomRepository.save(record);
      } catch (RuntimeException exception) {
        error(exception, "Failed to persist room ", room.getName());
      }
    });
  }

  /** Asynchronously deletes a room and its cascade-linked snapshot. */
  public void deleteRoomAsync(long roomId) {
    writeExecutor.execute(() -> {
      try {
        roomRepository.deleteById(roomId);
      } catch (RuntimeException exception) {
        error(exception, "Failed to delete room ", roomId);
      }
    });
  }

  /** Asynchronously persists a room's snapshot immediately if dirty (e.g., on clear or empty). */
  public void flushRoomAsync(DrawingRoom room) {
    Optional<RoomCanvasState.SnapshotData> snapshotOpt = room.getCanvasState().captureSnapshotIfDirty();
    if (snapshotOpt.isEmpty()) {
      return;
    }
    RoomCanvasState.SnapshotData snap = snapshotOpt.get();
    PersistedSnapshot record = new PersistedSnapshot(
        room.getId(), snap.seq(), snap.width(), snap.height(), snap.rleBytes(), snap.crc32(),
        System.currentTimeMillis());
    writeExecutor.execute(() -> {
      try {
        snapshotRepository.save(record);
      } catch (RuntimeException exception) {
        error(exception, "Failed to persist snapshot for room ", room.getId());
      }
    });
  }

  private void flushDirtyRooms(Collection<DrawingRoom> rooms) {
    if (rooms == null) {
      return;
    }
    for (DrawingRoom room : rooms) {
      try {
        flushRoomAsync(room);
      } catch (RuntimeException exception) {
        error(exception, "Error scheduling snapshot flush for room ", room.getId());
      }
    }
  }

  /** Flushes all dirty rooms and gracefully shuts down persistence executors. */
  public void flushAndShutdown(Collection<DrawingRoom> rooms) {
    flushScheduler.shutdownNow();
    if (rooms != null) {
      for (DrawingRoom room : rooms) {
        flushRoomAsync(room);
      }
    }
    writeExecutor.shutdown();
    try {
      if (!writeExecutor.awaitTermination(10, TimeUnit.SECONDS)) {
        writeExecutor.shutdownNow();
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      writeExecutor.shutdownNow();
    }
  }
}

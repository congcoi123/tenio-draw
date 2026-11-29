package com.tenio.draw.server.persistence;

import com.tenio.common.logger.SystemLogger;
import com.tenio.draw.server.domain.DrawingRoom;
import com.tenio.draw.server.domain.RoomCanvasState;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Non-blocking asynchronous database worker that decouples H2/MySQL I/O from TenIO network
 * and room command lanes.
 *
 * <p>Uses a bounded queue for room metadata writes and a periodic 5-second debounced flusher
 * for dirty canvas snapshots, plus synchronous {@link #flushAndShutdown(Collection)} on teardown.
 */
public final class PersistenceWorker extends SystemLogger {

    private static final int MAX_PENDING_TASKS = 512;

    private final RoomRepository roomRepository;
    private final CanvasSnapshotRepository snapshotRepository;
    private final ExecutorService writeExecutor;
    private final Set<Long> pendingSnapshots = ConcurrentHashMap.newKeySet();

    /**
     * Creates the bounded database writer; periodic flushing is managed by PersistenceJob.
     *
     * @param roomRepository     repository for room metadata
     * @param snapshotRepository repository for authoritative canvas snapshots
     */
    public PersistenceWorker(RoomRepository roomRepository, CanvasSnapshotRepository snapshotRepository) {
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
                new ThreadPoolExecutor.AbortPolicy()
        );

    }

    /**
     * Asynchronously persists room metadata.
     */
    public void saveRoomAsync(DrawingRoom room) {
        long now = System.currentTimeMillis();
        PersistedRoom record = new PersistedRoom(
                room.getId(),
                room.getName(),
                room.getPasswordHash(),
                room.getMaxParticipants(),
                room.getOwnerIdentity(),
                now,
                now
        );
        writeExecutor.execute(() -> {
            try {
                roomRepository.save(record);
            } catch (RuntimeException exception) {
                error(exception, "Failed to persist room ", room.getName());
            }
        });
    }

    /**
     * Asynchronously deletes a room and its cascade-linked snapshot.
     */
    public void deleteRoomAsync(long roomId) {
        writeExecutor.execute(() -> {
            try {
                roomRepository.deleteById(roomId);
            } catch (RuntimeException exception) {
                error(exception, "Failed to delete room ", roomId);
            }
        });
    }

    /**
     * Asynchronously persists a room's snapshot immediately if dirty (e.g., on clear or empty).
     */
    public void flushRoomAsync(DrawingRoom room) {
        if (!pendingSnapshots.add(room.getId())) {
            return;
        }
        try {
            writeExecutor.execute(() -> {
                try {
                    persistSnapshot(room);
                } finally {
                    pendingSnapshots.remove(room.getId());
                }
            });
        } catch (RejectedExecutionException exception) {
            pendingSnapshots.remove(room.getId());
            // Keep the room dirty for the next periodic flush; never fall back to room-thread I/O.
        }
    }

    private void persistSnapshot(DrawingRoom room) {
        Optional<RoomCanvasState.SnapshotData> snapshotOpt = room.getCanvasState().captureSnapshotIfDirty();
        if (snapshotOpt.isEmpty()) {
            return;
        }
        RoomCanvasState.SnapshotData snap = snapshotOpt.get();
        PersistedSnapshot record = new PersistedSnapshot(
                room.getId(), snap.seq(), snap.width(), snap.height(), snap.rleBytes(), snap.crc32(),
                System.currentTimeMillis());
        try {
            snapshotRepository.save(record);
        } catch (RuntimeException exception) {
            room.getCanvasState().markDirty();
            error(exception, "Failed to persist snapshot for room ", room.getId());
        }
    }

    /**
     * Queues coalesced snapshot saves for the managed persistence schedule.
     *
     * @param rooms current drawing rooms to consider
     */
    public void flushDirtyRooms(Collection<DrawingRoom> rooms) {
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

    /**
     * Flushes all dirty rooms and gracefully shuts down persistence executors.
     */
    public void flushAndShutdown(Collection<DrawingRoom> rooms) {
        writeExecutor.shutdown();
        try {
            if (!writeExecutor.awaitTermination(10, TimeUnit.SECONDS)) {
                writeExecutor.shutdownNow();
            } else if (rooms != null) {
                // Only teardown may block for the final flush, after queued metadata writes finish.
                for (DrawingRoom room : rooms) {
                    persistSnapshot(room);
                }
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            writeExecutor.shutdownNow();
        }
    }
}

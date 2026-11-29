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
    private static final float SYNC_RETRY_SECONDS = 1.0f;
    private static final float PERIODIC_SYNC_SECONDS = 2.0f;
    private static final int MAX_PENDING_PREDICTIONS = 256;
    private static final int MAX_BUFFERED_OPERATIONS = 1024;
    private static final int MAX_OPERATIONS_PER_UPDATE = 64;
    private static final int MAX_SNAPSHOT_CHUNKS =
            (CanvasConfig.MAX_SNAPSHOT_COMPRESSED_BYTES + CanvasConfig.SNAPSHOT_CHUNK_BYTES - 1)
                    / CanvasConfig.SNAPSHOT_CHUNK_BYTES;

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
    private float syncTimer;
    private boolean displayNeedsRebuild;
    private long acknowledgedClientOp;
    private long acknowledgedServerSeq;
    private int receivedSnapshotBytes;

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

    /**
     * Resets all state when entering a new room.
     */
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
        this.syncTimer = 0f;
        this.displayNeedsRebuild = false;
        this.acknowledgedClientOp = 0L;
        this.acknowledgedServerSeq = 0L;
    }

    /**
     * Begins receiving a chunked RLE canvas snapshot from the server.
     */
    public void beginSnapshot(long seq, int totalChunks) {
        if (seq < lastAppliedSeq || totalChunks < 1 || totalChunks > MAX_SNAPSHOT_CHUNKS) {
            return;
        }
        this.incomingSnapshotSeq = seq;
        this.incomingSnapshotChunks = totalChunks;
        this.snapshotChunkSlots = new byte[totalChunks][];
        this.receivedSnapshotChunks = 0;
        this.receivedSnapshotBytes = 0;
        this.snapshotReady = false;
        this.syncTimer = 0f;
    }

    /**
     * Stores a single snapshot chunk.
     */
    public void addSnapshotChunk(long seq, int chunkIndex, byte[] data) {
        if (snapshotChunkSlots == null || seq != incomingSnapshotSeq || data == null
                || data.length > CanvasConfig.SNAPSHOT_CHUNK_BYTES) {
            return;
        }
        if (chunkIndex >= 0 && chunkIndex < snapshotChunkSlots.length && snapshotChunkSlots[chunkIndex] == null) {
            if (data.length > CanvasConfig.MAX_SNAPSHOT_COMPRESSED_BYTES - receivedSnapshotBytes) {
                snapshotChunkSlots = null;
                return;
            }
            receivedSnapshotBytes += data.length;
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
        return endSnapshot(seq, expectedCrc32, 0L);
    }

    /**
     * Installs a validated snapshot and retires only predictions examined before its capture.
     *
     * @param seq           authoritative snapshot sequence
     * @param expectedCrc32 expected checksum of decoded pixels
     * @param acknowledged  highest client operation examined by the server
     * @return whether the complete snapshot passed size, encoding and checksum validation
     */
    public boolean endSnapshot(long seq, long expectedCrc32, long acknowledged) {
        if (snapshotChunkSlots == null || seq != incomingSnapshotSeq
                || receivedSnapshotChunks != incomingSnapshotChunks) {
            return false;
        }
        ByteArrayOutputStream combined = new ByteArrayOutputStream();
        for (byte[] slot : snapshotChunkSlots) {
            if (slot != null) {
                combined.write(slot, 0, slot.length);
            }
        }
        snapshotChunkSlots = null;

        byte[] raw;
        try {
            raw = RleCodec.decode(combined.toByteArray(),
                    authoritativeBuffer.getWidth() * authoritativeBuffer.getHeight());
        } catch (IllegalArgumentException exception) {
            return false;
        }
        if (CanvasBuffer.computeCrc32(raw) != expectedCrc32) {
            return false;
        }
        authoritativeBuffer.copyFrom(raw);
        lastAppliedSeq = seq;
        snapshotReady = true;
        pendingLocalOps.removeIf(op -> op.clientOpId() <= acknowledged);
        interpolator.clear();
        displayNeedsRebuild = true;
        syncRequestedForGap = false;
        syncTimer = 0f;

        // Drop stale buffered ops <= snapshotSeq and apply any contiguous ops > snapshotSeq.
        reorderBuffer.headMap(seq, true).clear();
        drainContiguousAuthoritativeOps(false);
        rebuildDisplay();
        dirty = true;
        return true;
    }

    /**
     * Applies a local stroke/erase immediately to {@code displayBuffer} for 0 ms visual latency
     * while tracking it in {@code pendingLocalOps} for server reconciliation.
     */
    public void predictLocalOp(DrawingOp localOp) {
        if (!canPredictLocalOp()) {
            return;
        }
        if (displayNeedsRebuild || !interpolator.isIdle()) {
            rebuildDisplay();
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
        if (reorderBuffer.size() >= MAX_BUFFERED_OPERATIONS) {
            reorderBuffer.clear();
            snapshotReady = false;
            snapshotChunkSlots = null;
            syncTimer = SYNC_RETRY_SECONDS;
            return;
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
        syncTimer += delta;
        if (!snapshotReady) {
            if (syncTimer >= SYNC_RETRY_SECONDS) {
                syncTimer = 0f;
                syncRequester.accept(0L);
            }
            return;
        }
        drainContiguousAuthoritativeOps(true);
        if (lastAppliedSeq >= acknowledgedServerSeq) {
            if (pendingLocalOps.removeIf(op -> op.clientOpId() <= acknowledgedClientOp)) {
                displayNeedsRebuild = true;
            }
        }
        if (displayNeedsRebuild) {
            rebuildDisplay();
        } else if (interpolator.advance(delta, displayBuffer, rasterizer)) {
            dirty = true;
            if (interpolator.isIdle()) {
                // Partial Bresenham paths are presentation only; finish with exact authoritative pixels.
                rebuildDisplay();
            }
        }

        boolean gap = !reorderBuffer.isEmpty() && reorderBuffer.firstKey() > lastAppliedSeq + 1L;
        gapTimer = gap ? gapTimer + delta : 0f;
        boolean recoverGap = gap && !syncRequestedForGap
                && (gapTimer >= GAP_SYNC_TIMEOUT_SECONDS
                || reorderBuffer.size() >= GAP_SYNC_IMMEDIATE_BUFFER_THRESHOLD);
        if (recoverGap || syncTimer >= (syncRequestedForGap ? SYNC_RETRY_SECONDS : PERIODIC_SYNC_SECONDS)) {
            syncRequestedForGap = true;
            syncTimer = 0f;
            syncRequester.accept(lastAppliedSeq + 1L);
        }
    }

    /**
     * Records the server's synchronization barrier, including rejected or rate-limited predictions.
     *
     * @param serverSeq  last authoritative sequence covered by the response
     * @param clientOpId last local operation examined before that barrier
     */
    public void onSyncComplete(long serverSeq, long clientOpId) {
        acknowledgedServerSeq = serverSeq;
        acknowledgedClientOp = Math.max(acknowledgedClientOp, clientOpId);
        syncRequestedForGap = false;
        syncTimer = 0f;
    }

    /**
     * @return whether another local stroke can be tracked safely before acknowledgment
     */
    public boolean canPredictLocalOp() {
        return snapshotReady && pendingLocalOps.size() < MAX_PENDING_PREDICTIONS;
    }

    private void drainContiguousAuthoritativeOps(boolean interpolateRemote) {
        int applied = 0;
        while (!reorderBuffer.isEmpty() && applied < MAX_OPERATIONS_PER_UPDATE) {
            Map.Entry<Long, DrawingOp> first = reorderBuffer.firstEntry();
            if (first.getKey() != lastAppliedSeq + 1L) {
                break;
            }
            reorderBuffer.pollFirstEntry();
            DrawingOp op = first.getValue();
            rasterizer.apply(authoritativeBuffer, op);
            lastAppliedSeq = op.seq();
            applied++;
            boolean isLocal = localUser != null && localUser.equals(op.author());
            if (isLocal) {
                removeMatchingPending(op.clientOpId());
            }
            boolean stroke = op.opType() == OpType.STROKE_SEGMENT || op.opType() == OpType.ERASE_SEGMENT;
            if (interpolateRemote && !isLocal && pendingLocalOps.isEmpty() && stroke && !displayNeedsRebuild) {
                interpolator.enqueue(op);
            } else {
                // Acknowledgments, fills and clears must reconcile against exactly the same server ordering.
                displayNeedsRebuild = true;
            }
        }
    }

    private void rebuildDisplay() {
        interpolator.clear();
        displayBuffer.copyFrom(authoritativeBuffer);
        for (DrawingOp pending : pendingLocalOps) {
            rasterizer.apply(displayBuffer, pending);
        }
        displayNeedsRebuild = false;
        dirty = true;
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

package com.tenio.draw.server.persistence;

import java.util.Optional;

/**
 * Repository abstraction for room canvas snapshot persistence (H2 initially, MySQL-portable).
 */
public interface CanvasSnapshotRepository {

    /**
     * Inserts or updates a room's latest RLE-compressed canvas snapshot.
     */
    void save(PersistedSnapshot snapshot);

    /**
     * Loads the latest snapshot for a room, if present.
     */
    Optional<PersistedSnapshot> findByRoomId(long roomId);

    /**
     * Deletes the snapshot associated with a room.
     */
    void deleteByRoomId(long roomId);
}

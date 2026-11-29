package com.tenio.draw.server.persistence;

import java.util.List;
import java.util.Optional;

/**
 * Repository abstraction for room metadata persistence (H2 initially, MySQL-portable).
 */
public interface RoomRepository {

    /**
     * Inserts or updates a room record.
     */
    void save(PersistedRoom room);

    /**
     * Finds a room by its unique ID.
     */
    Optional<PersistedRoom> findById(long roomId);

    /**
     * Loads all persisted rooms ordered by creation timestamp.
     */
    List<PersistedRoom> findAll();

    /**
     * Deletes a room by its unique ID.
     */
    void deleteById(long roomId);
}

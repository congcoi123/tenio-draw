package com.tenio.draw.server.persistence;

/**
 * Immutable persistence record representing a saved room row.
 */
public record PersistedRoom(
        long id,
        String name,
        String passwordHash,
        int maxPlayers,
        String ownerName,
        long createdAt,
        long updatedAt
) {
}

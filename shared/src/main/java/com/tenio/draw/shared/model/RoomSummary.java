package com.tenio.draw.shared.model;

import java.util.Objects;

/**
 * Immutable room summary displayed in the room browser.
 *
 * @param id                unique server room identifier
 * @param name              room display name
 * @param playerCount       number of currently connected players
 * @param maxPlayers        maximum allowed participants
 * @param passwordProtected {@code true} if joining requires a password
 */
public record RoomSummary(
        long id,
        String name,
        int playerCount,
        int maxPlayers,
        boolean passwordProtected
) {

    /**
     * Validates non-null room name.
     */
    public RoomSummary {
        Objects.requireNonNull(name, "name must not be null");
    }
}

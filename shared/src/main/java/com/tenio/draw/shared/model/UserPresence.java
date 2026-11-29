package com.tenio.draw.shared.model;

import java.util.Objects;

/**
 * Immutable presence record for a connected user inside a room.
 *
 * @param name       unique display name
 * @param tool       currently selected drawing tool
 * @param colorIndex currently selected palette color index
 * @param brushSize  currently selected brush size
 * @param online     {@code true} if actively connected; {@code false} if temporarily disconnected
 */
public record UserPresence(
        String name,
        DrawingTool tool,
        int colorIndex,
        int brushSize,
        boolean online
) {

    /**
     * Validates required non-null fields.
     */
    public UserPresence {
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(tool, "tool must not be null");
    }
}

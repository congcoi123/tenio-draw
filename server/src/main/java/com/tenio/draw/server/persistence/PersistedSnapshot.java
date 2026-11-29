package com.tenio.draw.server.persistence;

/**
 * Immutable persistence record representing a saved RLE-compressed canvas snapshot.
 */
public record PersistedSnapshot(
        long roomId,
        long seq,
        int width,
        int height,
        byte[] rleData,
        long crc32,
        long updatedAt
) {
}

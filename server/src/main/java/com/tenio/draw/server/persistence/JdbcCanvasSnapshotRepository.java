package com.tenio.draw.server.persistence;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/**
 * Portable ANSI-SQL JDBC implementation of {@link CanvasSnapshotRepository}.
 */
public final class JdbcCanvasSnapshotRepository implements CanvasSnapshotRepository {

    private final DataSource dataSource;

    public JdbcCanvasSnapshotRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void save(PersistedSnapshot snapshot) {
        String updateSql = "UPDATE canvas_snapshots SET seq = ?, width = ?, height = ?, "
                + "rle_data = ?, crc32 = ?, updated_at = ? WHERE room_id = ?";
        String insertSql = "INSERT INTO canvas_snapshots (room_id, seq, width, height, rle_data, "
                + "crc32, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = dataSource.getConnection()) {
            int updated;
            try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                ps.setLong(1, snapshot.seq());
                ps.setInt(2, snapshot.width());
                ps.setInt(3, snapshot.height());
                ps.setBytes(4, snapshot.rleData());
                ps.setLong(5, snapshot.crc32());
                ps.setLong(6, snapshot.updatedAt());
                ps.setLong(7, snapshot.roomId());
                updated = ps.executeUpdate();
            }
            if (updated == 0) {
                try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                    ps.setLong(1, snapshot.roomId());
                    ps.setLong(2, snapshot.seq());
                    ps.setInt(3, snapshot.width());
                    ps.setInt(4, snapshot.height());
                    ps.setBytes(5, snapshot.rleData());
                    ps.setLong(6, snapshot.crc32());
                    ps.setLong(7, snapshot.updatedAt());
                    ps.executeUpdate();
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to save canvas snapshot for room " + snapshot.roomId(), exception);
        }
    }

    @Override
    public Optional<PersistedSnapshot> findByRoomId(long roomId) {
        String sql = "SELECT room_id, seq, width, height, rle_data, crc32, updated_at "
                + "FROM canvas_snapshots WHERE room_id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, roomId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(new PersistedSnapshot(
                            rs.getLong("room_id"),
                            rs.getLong("seq"),
                            rs.getInt("width"),
                            rs.getInt("height"),
                            rs.getBytes("rle_data"),
                            rs.getLong("crc32"),
                            rs.getLong("updated_at")));
                }
                return Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to load canvas snapshot for room " + roomId, exception);
        }
    }

    @Override
    public void deleteByRoomId(long roomId) {
        String sql = "DELETE FROM canvas_snapshots WHERE room_id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, roomId);
            ps.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to delete canvas snapshot for room " + roomId, exception);
        }
    }
}

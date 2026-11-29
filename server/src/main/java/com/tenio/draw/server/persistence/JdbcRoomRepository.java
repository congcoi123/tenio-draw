package com.tenio.draw.server.persistence;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Portable ANSI-SQL JDBC implementation of {@link RoomRepository} (compatible with H2 and MySQL).
 */
public final class JdbcRoomRepository implements RoomRepository {

    private final DataSource dataSource;

    public JdbcRoomRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    private static PersistedRoom mapRow(ResultSet rs) throws SQLException {
        return new PersistedRoom(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("password_hash"),
                rs.getInt("max_players"),
                rs.getString("owner_name"),
                rs.getLong("created_at"),
                rs.getLong("updated_at"));
    }

    @Override
    public void save(PersistedRoom room) {
        String updateSql = "UPDATE rooms SET name = ?, password_hash = ?, max_players = ?, "
                + "owner_name = ?, updated_at = ? WHERE id = ?";
        String insertSql = "INSERT INTO rooms (id, name, password_hash, max_players, owner_name, "
                + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = dataSource.getConnection()) {
            int updated;
            try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                ps.setString(1, room.name());
                ps.setString(2, room.passwordHash());
                ps.setInt(3, room.maxPlayers());
                ps.setString(4, room.ownerName());
                ps.setLong(5, room.updatedAt());
                ps.setLong(6, room.id());
                updated = ps.executeUpdate();
            }
            if (updated == 0) {
                try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                    ps.setLong(1, room.id());
                    ps.setString(2, room.name());
                    ps.setString(3, room.passwordHash());
                    ps.setInt(4, room.maxPlayers());
                    ps.setString(5, room.ownerName());
                    ps.setLong(6, room.createdAt());
                    ps.setLong(7, room.updatedAt());
                    ps.executeUpdate();
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to save room id=" + room.id(), exception);
        }
    }

    @Override
    public Optional<PersistedRoom> findById(long roomId) {
        String sql = "SELECT id, name, password_hash, max_players, owner_name, created_at, updated_at "
                + "FROM rooms WHERE id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, roomId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
                return Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to find room id=" + roomId, exception);
        }
    }

    @Override
    public List<PersistedRoom> findAll() {
        String sql = "SELECT id, name, password_hash, max_players, owner_name, created_at, updated_at "
                + "FROM rooms ORDER BY created_at ASC";
        List<PersistedRoom> rooms = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                rooms.add(mapRow(rs));
            }
            return rooms;
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to load rooms", exception);
        }
    }

    @Override
    public void deleteById(long roomId) {
        String sql = "DELETE FROM rooms WHERE id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, roomId);
            ps.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to delete room id=" + roomId, exception);
        }
    }
}

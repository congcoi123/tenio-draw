-- Initial schema for TenIO Multiplayer Drawing Application.
-- Written in ANSI/MySQL-portable SQL so switching from H2 to MySQL requires only JDBC configuration.

CREATE TABLE IF NOT EXISTS rooms (
    id BIGINT PRIMARY KEY,
    name VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(256),
    max_players INT NOT NULL,
    owner_name VARCHAR(32),
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS canvas_snapshots (
    room_id BIGINT PRIMARY KEY,
    seq BIGINT NOT NULL,
    width INT NOT NULL,
    height INT NOT NULL,
    rle_data BLOB NOT NULL,
    crc32 BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT fk_canvas_room FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE CASCADE
);

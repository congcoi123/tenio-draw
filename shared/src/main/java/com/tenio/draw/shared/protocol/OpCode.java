package com.tenio.draw.shared.protocol;

/**
 * Application-level message operation codes shared across Desktop (TCP/UDP) and Web (WebSocket).
 */
public final class OpCode {

    /**
     * Initial login request (display name).
     */
    public static final byte LOGIN_REQ = 1;
    /**
     * Reconnection request (display name + reconnect token).
     */
    public static final byte RECONNECT_REQ = 2;
    /**
     * Login or reconnect response (success/error, tokens, UDP port).
     */
    public static final byte LOGIN_RES = 3;
    /**
     * Keepalive heartbeat ping/pong.
     */
    public static final byte HEARTBEAT = 4;

    /**
     * Request list of available rooms.
     */
    public static final byte ROOM_LIST_REQ = 10;
    /**
     * Response containing available rooms.
     */
    public static final byte ROOM_LIST_RES = 11;
    /**
     * Request to create a new public or private room.
     */
    public static final byte ROOM_CREATE_REQ = 12;
    /**
     * Request to join an existing room (optional password).
     */
    public static final byte ROOM_JOIN_REQ = 13;
    /**
     * Request to leave the current room.
     */
    public static final byte ROOM_LEAVE_REQ = 14;
    /**
     * Join/create result with room metadata and current users.
     */
    public static final byte ROOM_JOIN_RES = 15;
    /**
     * Authoritative broadcast of room users and their selected tools.
     */
    public static final byte ROOM_USERS_SYNC = 16;

    /**
     * Tool / color / brush size update (client -> server -> room broadcast).
     */
    public static final byte TOOL_UPDATE = 20;

    /**
     * Client drawing operation request (TCP / WebSocket).
     */
    public static final byte DRAW_OP_REQ = 30;
    /**
     * Authoritative drawing operation broadcast (UDP on Desktop, WS on Web).
     */
    public static final byte DRAW_OP_BROADCAST = 31;
    /**
     * Authoritative reliable clear-canvas broadcast (TCP on Desktop, WS on Web).
     */
    public static final byte CLEAR_CANVAS_BROADCAST = 32;
    /**
     * Client request for missed operations starting at {@code fromSeq} (reliable TCP / WS).
     */
    public static final byte OP_SYNC_REQ = 33;
    /**
     * Rate-limited, room-serialized bucket fill request.
     */
    public static final byte FLOOD_FILL_REQ = 35;
    /**
     * Rate-limited, room-serialized owner clear request.
     */
    public static final byte CLEAR_CANVAS_REQ = 36;

    /**
     * Server response delivering missed ordered operations.
     */
    public static final byte OP_SYNC_BATCH = 34;

    /**
     * Begins a chunked RLE canvas snapshot transfer.
     */
    public static final byte SNAPSHOT_BEGIN = 40;
    /**
     * Single chunk of an RLE canvas snapshot transfer.
     */
    public static final byte SNAPSHOT_CHUNK = 41;
    /**
     * Completes a chunked RLE canvas snapshot transfer with CRC32 checksum.
     */
    public static final byte SNAPSHOT_END = 42;

    /**
     * UDP channel registration confirmation sent over TCP after server validates UDP token.
     */
    public static final byte UDP_READY = 50;

    /**
     * Generic server error notification.
     */
    public static final byte ERROR = 99;

    private OpCode() {
        throw new UnsupportedOperationException("Utility class");
    }
}

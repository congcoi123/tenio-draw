package com.tenio.draw.shared.protocol;

/**
 * Compact wire map keys used in TenIO {@code ZeroMap} payloads.
 */
public final class ProtocolKeys {

    /**
     * Message opcode ({@code byte}).
     */
    public static final String OP = "op";
    /**
     * Success flag ({@code boolean}).
     */
    public static final String OK = "ok";
    /**
     * Error code ({@code String}).
     */
    public static final String ERR = "err";
    /**
     * Human-readable message ({@code String}).
     */
    public static final String MSG = "msg";

    /**
     * Display name / player identity ({@code String}).
     */
    public static final String NAME = "n";
    /**
     * Reconnection token ({@code String}).
     */
    public static final String TOKEN = "tk";
    /**
     * UDP authentication token ({@code String}).
     */
    public static final String UDP_TOKEN = "utk";
    /**
     * Server UDP port ({@code int}).
     */
    public static final String UDP_PORT = "up";
    /**
     * TenIO built-in UDP convey ID key (matches {@code CoreConstant.DEFAULT_KEY_UDP_CONVEY_ID} = "u").
     */
    public static final String TENIO_UDP_CONVEY_ID = "u";
    /**
     * TenIO built-in UDP message data key (matches {@code CoreConstant.DEFAULT_KEY_UDP_MESSAGE_DATA} = "d").
     */
    public static final String TENIO_UDP_MESSAGE_DATA = "d";

    /**
     * Room identifier ({@code long}).
     */
    public static final String ROOM_ID = "rid";
    /**
     * Room name ({@code String}).
     */
    public static final String ROOM_NAME = "nm";
    /**
     * Room password ({@code String}) or password-protected flag ({@code boolean}).
     */
    public static final String PASSWORD = "pw";
    /**
     * Current player count ({@code int}).
     */
    public static final String PLAYER_COUNT = "cnt";
    /**
     * Maximum room capacity ({@code int}).
     */
    public static final String MAX_PLAYERS = "max";
    /**
     * Room owner display name ({@code String}).
     */
    public static final String OWNER = "own";
    /**
     * Rooms array ({@code DataArray}).
     */
    public static final String ROOMS = "r";
    /**
     * Users array ({@code DataArray}).
     */
    public static final String USERS = "us";

    /**
     * Selected tool code ({@code byte}).
     */
    public static final String TOOL = "tl";
    /**
     * Selected palette color index ({@code int}).
     */
    public static final String COLOR = "col";
    /**
     * Selected brush size ({@code int}).
     */
    public static final String BRUSH_SIZE = "sz";
    /**
     * Online status flag ({@code boolean}).
     */
    public static final String ONLINE = "on";

    /**
     * Authoritative sequence number ({@code long}).
     */
    public static final String SEQ = "seq";
    /**
     * Highest client operation examined before this synchronization response ({@code long}).
     */
    public static final String ACK_CLIENT_OP_ID = "ack";
    /**
     * Client-generated operation ID ({@code long}).
     */
    public static final String CLIENT_OP_ID = "cid";
    /**
     * Drawing operation type code ({@code byte}).
     */
    public static final String OP_TYPE = "ot";
    /**
     * Start X coordinate ({@code int}).
     */
    public static final String X0 = "x0";
    /**
     * Start Y coordinate ({@code int}).
     */
    public static final String Y0 = "y0";
    /**
     * End X coordinate ({@code int}).
     */
    public static final String X1 = "x1";
    /**
     * End Y coordinate ({@code int}).
     */
    public static final String Y1 = "y1";
    /**
     * Requested starting sequence for delta sync ({@code long}).
     */
    public static final String FROM_SEQ = "fs";
    /**
     * Array of serialized drawing ops ({@code DataArray}).
     */
    public static final String OPS = "ops";

    /**
     * Snapshot width ({@code int}).
     */
    public static final String WIDTH = "w";
    /**
     * Snapshot height ({@code int}).
     */
    public static final String HEIGHT = "h";
    /**
     * Total snapshot chunks ({@code int}).
     */
    public static final String TOTAL_CHUNKS = "tot";
    /**
     * Chunk index ({@code int}).
     */
    public static final String CHUNK_INDEX = "idx";
    /**
     * Total compressed byte length ({@code int}).
     */
    public static final String TOTAL_LENGTH = "len";
    /**
     * Binary payload chunk ({@code byte[]}).
     */
    public static final String DATA = "dat";
    /**
     * CRC32 checksum ({@code long}).
     */
    public static final String CRC32 = "crc";
    /**
     * Timestamp ({@code long}).
     */
    public static final String TIMESTAMP = "ts";

    private ProtocolKeys() {
        throw new UnsupportedOperationException("Utility class");
    }
}

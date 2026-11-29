package com.tenio.draw.shared.protocol;

/**
 * Standardized server error codes returned to clients.
 */
public final class ErrorCode {

    public static final String INVALID_NAME = "INVALID_NAME";
    public static final String DUPLICATE_NAME = "DUPLICATE_NAME";
    public static final String INVALID_TOKEN = "INVALID_TOKEN";
    public static final String SERVER_FULL = "SERVER_FULL";
    public static final String INVALID_ROOM_NAME = "INVALID_ROOM_NAME";
    public static final String DUPLICATE_ROOM_NAME = "DUPLICATE_ROOM_NAME";
    public static final String ROOM_NOT_FOUND = "ROOM_NOT_FOUND";
    public static final String ROOM_FULL = "ROOM_FULL";
    public static final String INVALID_PASSWORD = "INVALID_PASSWORD";
    public static final String NOT_IN_ROOM = "NOT_IN_ROOM";
    public static final String UNAUTHORIZED = "UNAUTHORIZED";
    public static final String RATE_LIMITED = "RATE_LIMITED";
    public static final String INVALID_PAYLOAD = "INVALID_PAYLOAD";

    private ErrorCode() {
        throw new UnsupportedOperationException("Utility class");
    }
}

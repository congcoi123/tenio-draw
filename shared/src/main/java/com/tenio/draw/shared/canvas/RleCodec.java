package com.tenio.draw.shared.canvas;

import java.io.ByteArrayOutputStream;

/**
 * Compact, deterministic Run-Length Encoding (RLE) codec for indexed-color canvas snapshots.
 *
 * <p>Format: repeated pairs of {@code [unsignedByte runLength (1..255), byte colorIndex]}.
 * A blank 1280x720 canvas compresses from 921,600 bytes to ~7.2 KiB, and typical drawings
 * compress to 15–60 KiB with zero external dependencies (100% TeaVM/Web compatible).
 */
public final class RleCodec {

    private static final int MAX_RUN_LENGTH = 255;

    private RleCodec() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Compresses raw pixel bytes using RLE.
     *
     * @param raw raw pixel bytes
     * @return RLE-encoded byte array
     */
    public static byte[] encode(byte[] raw) {
        if (raw == null) {
            throw new IllegalArgumentException("raw buffer must not be null");
        }
        if (raw.length == 0) {
            return new byte[0];
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(256, raw.length / 16));
        byte current = raw[0];
        int run = 1;

        for (int i = 1; i < raw.length; i++) {
            byte value = raw[i];
            if (value == current && run < MAX_RUN_LENGTH) {
                run++;
            } else {
                out.write(run);
                out.write(current & 0xFF);
                current = value;
                run = 1;
            }
        }
        out.write(run);
        out.write(current & 0xFF);
        return out.toByteArray();
    }

    /**
     * Decodes RLE-encoded bytes into a pixel array of exact {@code expectedLength}.
     *
     * @param encoded        RLE-encoded bytes
     * @param expectedLength exact expected decoded length (e.g. {@link CanvasConfig#PIXEL_COUNT})
     * @return decoded raw pixel array
     * @throws IllegalArgumentException if input is malformed, truncated, or exceeds expected length
     */
    public static byte[] decode(byte[] encoded, int expectedLength) {
        if (encoded == null) {
            throw new IllegalArgumentException("encoded buffer must not be null");
        }
        if (expectedLength < 0) {
            throw new IllegalArgumentException("expectedLength must be non-negative");
        }
        if ((encoded.length & 1) != 0) {
            throw new IllegalArgumentException("Malformed RLE payload: odd byte length");
        }

        byte[] result = new byte[expectedLength];
        int writePos = 0;

        for (int i = 0; i < encoded.length; i += 2) {
            int run = encoded[i] & 0xFF;
            byte color = encoded[i + 1];
            if (run == 0) {
                throw new IllegalArgumentException("Malformed RLE payload: zero run length");
            }
            if (writePos + run > expectedLength) {
                throw new IllegalArgumentException("Malformed RLE payload: exceeds expected length");
            }
            for (int k = 0; k < run; k++) {
                result[writePos++] = color;
            }
        }

        if (writePos != expectedLength) {
            throw new IllegalArgumentException(
                    "Malformed RLE payload: decoded " + writePos + " bytes, expected " + expectedLength);
        }
        return result;
    }
}

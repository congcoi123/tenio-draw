package com.tenio.draw.shared.protocol;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Pure-Java binary wire codec bit-for-bit compatible with TenIO's {@code ZeroUtility} and
 * {@code BinaryPacketEncoderImpl} / {@code BinaryPacketDecoderImpl}.
 *
 * <p>Uses zero external dependencies so it runs identically on Server JVM, Desktop LWJGL3,
 * and Web (TeaVM).
 */
public final class WireCodec {

  /** TenIO header bit flags (matching {@code PacketHeaderType}). */
  public static final byte FLAG_LENGTH_PREFIXED = (byte) 0b1000_0000;
  public static final byte FLAG_BIG_SIZE = (byte) 0b0100_0000;
  public static final byte FLAG_COMPRESSION = (byte) 0b0010_0000;
  public static final byte FLAG_ENCRYPTION = (byte) 0b0001_0000;
  public static final byte DATA_TYPE_MASK = 0b0000_0011;
  /** TenIO {@code DataType.ZERO} = 0. */
  public static final byte DATA_TYPE_ZERO = 0;

  /** TenIO {@code ZeroType} codes. */
  private static final byte TYPE_NULL = 0;
  private static final byte TYPE_BOOLEAN = 1;
  private static final byte TYPE_BYTE = 2;
  private static final byte TYPE_SHORT = 3;
  private static final byte TYPE_INTEGER = 4;
  private static final byte TYPE_LONG = 5;
  private static final byte TYPE_FLOAT = 6;
  private static final byte TYPE_DOUBLE = 7;
  private static final byte TYPE_STRING = 8;
  private static final byte TYPE_BYTE_ARRAY = 10;
  private static final byte TYPE_ZERO_ARRAY = 17;
  private static final byte TYPE_ZERO_MAP = 18;

  private static final int MAX_NORMAL_SIZE = Short.MAX_VALUE;
  private static final int MAX_PAYLOAD_BYTES = 4 * 1024 * 1024;
  private static final int MAX_DEPTH = 32;

  private WireCodec() {
    throw new UnsupportedOperationException("Utility class");
  }

  /**
   * Encodes a {@link WireMap} into a TenIO packet frame.
   *
   * @param map            message payload
   * @param lengthPrefixed {@code true} for TCP stream framing; {@code false} for UDP / WebSocket
   * @return encoded packet bytes ready to transmit
   */
  public static byte[] encodePacket(WireMap map, boolean lengthPrefixed) {
    byte[] body = encodeMap(map);
    if (body.length > MAX_PAYLOAD_BYTES) {
      throw new IllegalArgumentException("Packet payload exceeds limit: " + body.length);
    }

    byte header = DATA_TYPE_ZERO;
    int lengthFieldBytes = 0;
    if (lengthPrefixed) {
      header |= FLAG_LENGTH_PREFIXED;
      if (body.length > MAX_NORMAL_SIZE) {
        header |= FLAG_BIG_SIZE;
        lengthFieldBytes = Integer.BYTES;
      } else {
        lengthFieldBytes = Short.BYTES;
      }
    }

    ByteBuffer out = ByteBuffer.allocate(1 + lengthFieldBytes + body.length).order(ByteOrder.BIG_ENDIAN);
    out.put(header);
    if (lengthPrefixed) {
      if (lengthFieldBytes == Integer.BYTES) {
        out.putInt(body.length);
      } else {
        out.putShort((short) body.length);
      }
    }
    out.put(body);
    return out.array();
  }

  /**
   * Decodes an unprefixed TenIO packet (UDP datagram or WebSocket binary frame) into a {@link WireMap}.
   */
  public static WireMap decodeUnprefixedPacket(byte[] frame) {
    if (frame == null || frame.length < 4) {
      throw new IllegalArgumentException("Packet too short");
    }
    byte header = frame[0];
    if ((header & FLAG_LENGTH_PREFIXED) != 0) {
      throw new IllegalArgumentException("Expected unprefixed packet");
    }
    if ((header & (FLAG_COMPRESSION | FLAG_ENCRYPTION)) != 0) {
      throw new IllegalArgumentException("Unsupported compressed/encrypted wire header");
    }
    if ((header & DATA_TYPE_MASK) != DATA_TYPE_ZERO) {
      throw new IllegalArgumentException("Unsupported DataType in header: " + (header & DATA_TYPE_MASK));
    }
    ByteBuffer buf = ByteBuffer.wrap(frame, 1, frame.length - 1).order(ByteOrder.BIG_ENDIAN);
    return decodeMap(buf, 0);
  }

  /**
   * Reads a single length-prefixed TenIO TCP packet from a {@link DataInputStream}.
   *
   * @return decoded {@link WireMap}, or {@code null} on clean EOF
   */
  public static WireMap readTcpPacket(DataInputStream in) throws IOException {
    int first = in.read();
    if (first == -1) {
      return null;
    }
    byte header = (byte) first;
    if ((header & FLAG_LENGTH_PREFIXED) == 0) {
      throw new IOException("TCP packet must be length-prefixed");
    }
    if ((header & (FLAG_COMPRESSION | FLAG_ENCRYPTION)) != 0) {
      throw new IOException("Unsupported compressed/encrypted TCP packet");
    }
    if ((header & DATA_TYPE_MASK) != DATA_TYPE_ZERO) {
      throw new IOException("Unsupported DataType in TCP header: " + (header & DATA_TYPE_MASK));
    }

    int size = (header & FLAG_BIG_SIZE) != 0 ? in.readInt() : in.readUnsignedShort();
    if (size <= 0 || size > MAX_PAYLOAD_BYTES) {
      throw new IOException("Invalid TCP payload size: " + size);
    }

    byte[] body = new byte[size];
    in.readFully(body);
    WireMap map = decodeMap(ByteBuffer.wrap(body).order(ByteOrder.BIG_ENDIAN), 0);
    if (map == null) {
      throw new EOFException("Empty TCP payload");
    }
    return map;
  }

  /** Serializes a {@link WireMap} to raw TenIO {@code ZeroMap} bytes (without 1-byte packet header). */
  public static byte[] encodeMap(WireMap map) {
    ByteArrayOutputStream out = new ByteArrayOutputStream(128);
    writeMap(out, map);
    return out.toByteArray();
  }

  /** Deserializes raw TenIO {@code ZeroMap} bytes (without 1-byte packet header). */
  public static WireMap decodeMap(byte[] bytes) {
    ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
    return decodeMap(buf, 0);
  }

  private static void writeMap(ByteArrayOutputStream out, WireMap map) {
    out.write(TYPE_ZERO_MAP);
    writeShort(out, (short) map.size());
    for (String key : map.keys()) {
      byte[] keyBytes = key.getBytes(StandardCharsets.UTF_8);
      writeShort(out, (short) keyBytes.length);
      out.write(keyBytes, 0, keyBytes.length);
      writeElement(out, map.getRaw(key));
    }
  }

  private static void writeArray(ByteArrayOutputStream out, WireArray array) {
    out.write(TYPE_ZERO_ARRAY);
    writeShort(out, (short) array.size());
    for (int i = 0; i < array.size(); i++) {
      writeElement(out, array.getRaw(i));
    }
  }

  private static void writeElement(ByteArrayOutputStream out, Object value) {
    if (value == null) {
      out.write(TYPE_NULL);
    } else if (value instanceof Boolean b) {
      out.write(TYPE_BOOLEAN);
      out.write(b ? 1 : 0);
    } else if (value instanceof Byte b) {
      out.write(TYPE_BYTE);
      out.write(b & 0xFF);
    } else if (value instanceof Short s) {
      out.write(TYPE_SHORT);
      writeShort(out, s);
    } else if (value instanceof Integer i) {
      out.write(TYPE_INTEGER);
      writeInt(out, i);
    } else if (value instanceof Long l) {
      out.write(TYPE_LONG);
      writeLong(out, l);
    } else if (value instanceof Float f) {
      out.write(TYPE_FLOAT);
      writeInt(out, Float.floatToRawIntBits(f));
    } else if (value instanceof Double d) {
      out.write(TYPE_DOUBLE);
      writeLong(out, Double.doubleToRawLongBits(d));
    } else if (value instanceof String s) {
      byte[] utf8 = s.getBytes(StandardCharsets.UTF_8);
      out.write(TYPE_STRING);
      writeShort(out, (short) utf8.length);
      out.write(utf8, 0, utf8.length);
    } else if (value instanceof byte[] bytes) {
      out.write(TYPE_BYTE_ARRAY);
      writeInt(out, bytes.length);
      out.write(bytes, 0, bytes.length);
    } else if (value instanceof WireArray arr) {
      writeArray(out, arr);
    } else if (value instanceof WireMap map) {
      writeMap(out, map);
    } else {
      throw new IllegalArgumentException("Unsupported WireCodec type: " + value.getClass().getName());
    }
  }

  private static WireMap decodeMap(ByteBuffer buf, int depth) {
    checkDepth(depth);
    requireRemaining(buf, 3);
    byte type = buf.get();
    if (type != TYPE_ZERO_MAP) {
      throw new IllegalArgumentException("Expected ZERO_MAP (18), got: " + type);
    }
    int size = buf.getShort();
    if (size < 0) {
      throw new IllegalArgumentException("Negative map size: " + size);
    }
    WireMap map = new WireMap();
    for (int i = 0; i < size; i++) {
      requireRemaining(buf, 2);
      int keyLen = buf.getShort();
      if (keyLen < 0) {
        throw new IllegalArgumentException("Negative key length: " + keyLen);
      }
      requireRemaining(buf, keyLen);
      byte[] keyBytes = new byte[keyLen];
      buf.get(keyBytes);
      String key = new String(keyBytes, StandardCharsets.UTF_8);
      Object val = decodeElement(buf, depth);
      map.putRaw(key, val);
    }
    return map;
  }

  private static WireArray decodeArray(ByteBuffer buf, int depth) {
    checkDepth(depth);
    requireRemaining(buf, 3);
    byte type = buf.get();
    if (type != TYPE_ZERO_ARRAY) {
      throw new IllegalArgumentException("Expected ZERO_ARRAY (17), got: " + type);
    }
    int size = buf.getShort();
    if (size < 0) {
      throw new IllegalArgumentException("Negative array size: " + size);
    }
    WireArray array = new WireArray();
    for (int i = 0; i < size; i++) {
      array.addRaw(decodeElement(buf, depth));
    }
    return array;
  }

  private static Object decodeElement(ByteBuffer buf, int depth) {
    checkDepth(depth);
    requireRemaining(buf, 1);
    byte type = buf.get();
    return switch (type) {
      case TYPE_NULL -> null;
      case TYPE_BOOLEAN -> {
        requireRemaining(buf, 1);
        byte b = buf.get();
        if (b != 0 && b != 1) {
          throw new IllegalArgumentException("Invalid boolean byte: " + b);
        }
        yield b == 1;
      }
      case TYPE_BYTE -> {
        requireRemaining(buf, 1);
        yield buf.get();
      }
      case TYPE_SHORT -> {
        requireRemaining(buf, 2);
        yield buf.getShort();
      }
      case TYPE_INTEGER -> {
        requireRemaining(buf, 4);
        yield buf.getInt();
      }
      case TYPE_LONG -> {
        requireRemaining(buf, 8);
        yield buf.getLong();
      }
      case TYPE_FLOAT -> {
        requireRemaining(buf, 4);
        yield buf.getFloat();
      }
      case TYPE_DOUBLE -> {
        requireRemaining(buf, 8);
        yield buf.getDouble();
      }
      case TYPE_STRING -> {
        requireRemaining(buf, 2);
        int len = buf.getShort();
        if (len < 0) {
          throw new IllegalArgumentException("Negative string length: " + len);
        }
        requireRemaining(buf, len);
        byte[] bytes = new byte[len];
        buf.get(bytes);
        yield new String(bytes, StandardCharsets.UTF_8);
      }
      case TYPE_BYTE_ARRAY -> {
        requireRemaining(buf, 4);
        int len = buf.getInt();
        if (len < 0 || len > MAX_PAYLOAD_BYTES) {
          throw new IllegalArgumentException("Invalid byte array length: " + len);
        }
        requireRemaining(buf, len);
        byte[] bytes = new byte[len];
        buf.get(bytes);
        yield bytes;
      }
      case TYPE_ZERO_ARRAY -> {
        buf.position(buf.position() - 1);
        yield decodeArray(buf, depth + 1);
      }
      case TYPE_ZERO_MAP -> {
        buf.position(buf.position() - 1);
        yield decodeMap(buf, depth + 1);
      }
      default -> throw new IllegalArgumentException("Unsupported ZeroType code: " + type);
    };
  }

  private static void writeShort(ByteArrayOutputStream out, short v) {
    out.write((v >>> 8) & 0xFF);
    out.write(v & 0xFF);
  }

  private static void writeInt(ByteArrayOutputStream out, int v) {
    out.write((v >>> 24) & 0xFF);
    out.write((v >>> 16) & 0xFF);
    out.write((v >>> 8) & 0xFF);
    out.write(v & 0xFF);
  }

  private static void writeLong(ByteArrayOutputStream out, long v) {
    writeInt(out, (int) (v >>> 32));
    writeInt(out, (int) v);
  }

  private static void requireRemaining(ByteBuffer buf, int bytes) {
    if (buf.remaining() < bytes) {
      throw new IllegalArgumentException(
          "Truncated wire payload: needed " + bytes + " bytes, remaining " + buf.remaining());
    }
  }

  private static void checkDepth(int depth) {
    if (depth > MAX_DEPTH) {
      throw new IllegalArgumentException("Wire nesting depth exceeded: " + depth);
    }
  }
}

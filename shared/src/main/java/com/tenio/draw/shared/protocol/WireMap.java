package com.tenio.draw.shared.protocol;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Lightweight, dependency-free key/value map wire-compatible with TenIO {@code ZeroMap}.
 */
public final class WireMap {

  private final Map<String, Object> entries = new LinkedHashMap<>();

  public WireMap putBoolean(String key, boolean value) {
    entries.put(key, value);
    return this;
  }

  public WireMap putByte(String key, byte value) {
    entries.put(key, value);
    return this;
  }

  public WireMap putShort(String key, short value) {
    entries.put(key, value);
    return this;
  }

  public WireMap putInt(String key, int value) {
    entries.put(key, value);
    return this;
  }

  public WireMap putLong(String key, long value) {
    entries.put(key, value);
    return this;
  }

  public WireMap putFloat(String key, float value) {
    entries.put(key, value);
    return this;
  }

  public WireMap putDouble(String key, double value) {
    entries.put(key, value);
    return this;
  }

  public WireMap putString(String key, String value) {
    entries.put(key, value);
    return this;
  }

  public WireMap putBytes(String key, byte[] value) {
    entries.put(key, value);
    return this;
  }

  public WireMap putArray(String key, WireArray value) {
    entries.put(key, value);
    return this;
  }

  public WireMap putMap(String key, WireMap value) {
    entries.put(key, value);
    return this;
  }

  public void putRaw(String key, Object value) {
    entries.put(key, value);
  }

  public boolean containsKey(String key) {
    return entries.containsKey(key);
  }

  public int size() {
    return entries.size();
  }

  public Set<String> keys() {
    return Collections.unmodifiableSet(entries.keySet());
  }

  public Object getRaw(String key) {
    return entries.get(key);
  }

  public boolean getBoolean(String key) {
    Object val = entries.get(key);
    return val instanceof Boolean b && b;
  }

  public byte getByte(String key) {
    Object val = entries.get(key);
    return val instanceof Number n ? n.byteValue() : 0;
  }

  public short getShort(String key) {
    Object val = entries.get(key);
    return val instanceof Number n ? n.shortValue() : 0;
  }

  public int getInt(String key) {
    Object val = entries.get(key);
    return val instanceof Number n ? n.intValue() : 0;
  }

  public long getLong(String key) {
    Object val = entries.get(key);
    return val instanceof Number n ? n.longValue() : 0L;
  }

  public String getString(String key) {
    Object val = entries.get(key);
    return val instanceof String s ? s : null;
  }

  public byte[] getBytes(String key) {
    Object val = entries.get(key);
    return val instanceof byte[] b ? b : null;
  }

  public WireArray getArray(String key) {
    Object val = entries.get(key);
    return val instanceof WireArray a ? a : null;
  }

  public WireMap getMap(String key) {
    Object val = entries.get(key);
    return val instanceof WireMap m ? m : null;
  }
}

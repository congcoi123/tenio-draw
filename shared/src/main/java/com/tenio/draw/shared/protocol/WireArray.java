package com.tenio.draw.shared.protocol;

import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight, dependency-free array wire-compatible with TenIO {@code ZeroArray}.
 */
public final class WireArray {

  private final List<Object> items = new ArrayList<>();

  public WireArray addBoolean(boolean value) {
    items.add(value);
    return this;
  }

  public WireArray addByte(byte value) {
    items.add(value);
    return this;
  }

  public WireArray addInt(int value) {
    items.add(value);
    return this;
  }

  public WireArray addLong(long value) {
    items.add(value);
    return this;
  }

  public WireArray addString(String value) {
    items.add(value);
    return this;
  }

  public WireArray addBytes(byte[] value) {
    items.add(value);
    return this;
  }

  public WireArray addMap(WireMap value) {
    items.add(value);
    return this;
  }

  public WireArray addArray(WireArray value) {
    items.add(value);
    return this;
  }

  public void addRaw(Object value) {
    items.add(value);
  }

  public int size() {
    return items.size();
  }

  public Object getRaw(int index) {
    return items.get(index);
  }

  public WireMap getMap(int index) {
    Object val = items.get(index);
    return val instanceof WireMap m ? m : null;
  }

  public int getInt(int index) {
    Object val = items.get(index);
    return val instanceof Number n ? n.intValue() : 0;
  }

  public byte getByte(int index) {
    Object val = items.get(index);
    return val instanceof Number n ? n.byteValue() : 0;
  }

  public String getString(int index) {
    Object val = items.get(index);
    return val instanceof String s ? s : null;
  }
}

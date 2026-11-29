package com.tenio.draw.desktop;

import com.tenio.client.data.DataArray;
import com.tenio.client.data.DataMap;
import com.tenio.draw.shared.protocol.WireArray;
import com.tenio.draw.shared.protocol.WireMap;

/** Maps the portable browser protocol containers to the official desktop SDK containers. */
final class SdkMessageMapper {

  private SdkMessageMapper() {
    throw new UnsupportedOperationException("Utility class");
  }

  /**
   * Copies a portable request and nested containers into SDK data containers.
   *
   * @param source browser-portable application request
   * @return equivalent SDK map preserving numeric wire types
   */
  static DataMap toSdk(WireMap source) {
    DataMap result = new DataMap();
    for (String key : source.keys()) {
      result.put(key, toSdkValue(source.getRaw(key)));
    }
    return result;
  }

  private static Object toSdkValue(Object value) {
    if (value instanceof WireMap map) {
      return toSdk(map);
    }
    if (value instanceof WireArray array) {
      DataArray result = new DataArray();
      for (int i = 0; i < array.size(); i++) {
        result.add(toSdkValue(array.getRaw(i)));
      }
      return result;
    }
    return value;
  }

  /**
   * Converts a decoded SDK payload to the common client-facing protocol containers.
   *
   * @param source decoded SDK map
   * @return equivalent portable map, including nested arrays and maps
   */
  static WireMap fromSdk(DataMap source) {
    WireMap result = new WireMap();
    for (String key : source.getKeys()) {
      result.putRaw(key, fromSdkValue(source.get(key)));
    }
    return result;
  }

  private static Object fromSdkValue(Object value) {
    if (value instanceof DataMap map) {
      return fromSdk(map);
    }
    if (value instanceof DataArray array) {
      WireArray result = new WireArray();
      for (int i = 0; i < array.size(); i++) {
        result.addRaw(fromSdkValue(array.get(i)));
      }
      return result;
    }
    return value;
  }
}

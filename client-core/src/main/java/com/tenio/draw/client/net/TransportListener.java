package com.tenio.draw.client.net;

import com.tenio.draw.shared.protocol.WireMap;

/**
 * Low-level transport callback interface implemented by {@link NetworkClient}.
 */
public interface TransportListener {

  void onConnected();

  void onMessage(WireMap message, boolean fromUdp);

  void onDisconnected(String reason);

  void onError(String message);
}

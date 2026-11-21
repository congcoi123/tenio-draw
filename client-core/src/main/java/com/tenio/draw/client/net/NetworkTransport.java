package com.tenio.draw.client.net;

import com.tenio.draw.shared.protocol.WireMap;

/**
 * Platform-specific transport abstraction.
 *
 * <p>Desktop implements TCP (reliable) + UDP (high-frequency drawing updates).
 * Web implements bidirectional binary WebSocket frames.
 */
public interface NetworkTransport {

  /** Initiates an asynchronous connection to the drawing server. */
  void connect(String host, int port, TransportListener listener);

  /** Sends a message over the reliable channel (TCP on Desktop, WebSocket on Web). */
  void sendReliable(WireMap message);

  /**
   * Registers the optional UDP channel after TCP login succeeds (no-op on Web).
   */
  void enableUdp(String host, int udpPort, String playerName, String udpToken);

  /** Returns the default server port for this platform (8032 Desktop TCP, 8033 Web WS). */
  int getDefaultPort();

  /** Returns a short transport badge label (e.g. {@code "TCP+UDP"} or {@code "WebSocket"}). */
  String getTransportLabel();

  /** Cleanly closes all sockets/channels and background threads. */
  void disconnect();
}

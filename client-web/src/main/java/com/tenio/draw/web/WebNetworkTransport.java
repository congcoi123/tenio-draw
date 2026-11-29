package com.tenio.draw.web;

import com.tenio.draw.client.net.NetworkTransport;
import com.tenio.draw.client.net.TransportListener;
import com.tenio.draw.shared.protocol.WireCodec;
import com.tenio.draw.shared.protocol.WireMap;
import org.teavm.jso.browser.Window;
import org.teavm.jso.typedarrays.Int8Array;
import org.teavm.jso.websocket.WebSocket;

/** Browser-native WebSocket adapter sharing Draw's command protocol with the Java SDK. */
public final class WebNetworkTransport implements NetworkTransport {

  public static final int DEFAULT_WS_PORT = 8033;
  private static final int OPEN_STATE = 1;
  private static final int MAX_BUFFERED_BYTES = 2 * 1024 * 1024;

  private WebSocket socket;

  @Override
  public void connect(String host, int port, TransportListener listener) {
    disconnect();
    String scheme = "https:".equals(Window.current().getLocation().getProtocol()) ? "wss://" : "ws://";
    String authority = host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
    WebSocket connection = new WebSocket(scheme + authority + ":" + port + "/");
    socket = connection;
    connection.setBinaryType("arraybuffer");
    connection.onOpen(event -> {
      if (socket == connection) {
        listener.onConnected();
      }
    });
    connection.onMessage(event -> {
      if (socket != connection) {
        return;
      }
      try {
        Int8Array view = Int8Array.create(event.getDataAsArray());
        byte[] bytes = new byte[view.getLength()];
        for (int i = 0; i < bytes.length; i++) {
          bytes[i] = view.get(i);
        }
        listener.onMessage(WireCodec.decodeUnprefixedPacket(bytes), false);
      } catch (RuntimeException exception) {
        listener.onError("WebSocket decode error: " + exception.getMessage());
      }
    });
    connection.onClose(event -> {
      if (socket == connection) {
        socket = null;
        listener.onDisconnected("WebSocket closed (code=" + event.getCode() + ")");
      }
    });
    connection.onError(event -> {
      if (socket == connection) {
        listener.onError("WebSocket connection error");
      }
    });
  }

  @Override
  public boolean sendReliable(WireMap message) {
    WebSocket connection = socket;
    if (connection == null || connection.getReadyState() != OPEN_STATE
        || connection.getBufferedAmount() > MAX_BUFFERED_BYTES) {
      return false;
    }
    byte[] encoded = WireCodec.encodePacket(message, false);
    Int8Array array = Int8Array.create(encoded.length);
    for (int i = 0; i < encoded.length; i++) {
      array.set(i, encoded[i]);
    }
    connection.send(array.getBuffer());
    return true;
  }

  @Override
  public void enableUdp(String host, int udpPort, String playerName, String udpToken) {
    // Browsers use their reliable WebSocket connection for every canvas message.
  }

  @Override
  public int getDefaultPort() {
    return DEFAULT_WS_PORT;
  }

  @Override
  public String getTransportLabel() {
    return "WebSocket";
  }

  @Override
  public void disconnect() {
    WebSocket connection = socket;
    socket = null;
    if (connection != null) {
      connection.close();
    }
  }
}

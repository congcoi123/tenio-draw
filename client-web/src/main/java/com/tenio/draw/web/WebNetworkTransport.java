package com.tenio.draw.web;

import com.tenio.client.codec.WireFormat;
import com.tenio.client.codec.ZeroCodec;
import com.tenio.client.data.DataMap;
import com.tenio.draw.client.net.NetworkTransport;
import com.tenio.draw.client.net.TransportListener;
import org.teavm.jso.browser.Window;
import org.teavm.jso.typedarrays.Int8Array;
import org.teavm.jso.websocket.WebSocket;
import java.io.IOException;

/** Browser-native WebSocket adapter sharing Draw's command protocol with the Java SDK. */
public final class WebNetworkTransport implements NetworkTransport {

  public static final int DEFAULT_WS_PORT = 8033;
  private static final int OPEN_STATE = 1;
  private static final int MAX_BUFFERED_BYTES = 2 * 1024 * 1024;
  private static final int MAX_PAYLOAD_BYTES = 4 * 1024 * 1024;
  private static final int PACKET_HEADER_BYTES = 1;

  // Draw uses Zero only; avoid bringing JVM-only MessagePack internals into the browser bundle.
  private final ZeroCodec codec = new ZeroCodec(MAX_PAYLOAD_BYTES);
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
        int payloadSize = view.getLength() - PACKET_HEADER_BYTES;
        if (payloadSize <= 0 || payloadSize > MAX_PAYLOAD_BYTES || view.get(0) != WireFormat.ZERO.getValue()) {
          throw new IOException("Expected a bounded uncompressed Zero WebSocket packet");
        }
        byte[] payload = new byte[payloadSize];
        for (int i = 0; i < payloadSize; i++) {
          payload[i] = view.get(i + PACKET_HEADER_BYTES);
        }
        Object data = codec.decode(payload);
        if (!(data instanceof DataMap message)) {
          throw new IOException("Expected a drawing message map");
        }
        listener.onMessage(message, false);
      } catch (IOException | RuntimeException exception) {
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
  public boolean sendReliable(DataMap message) {
    WebSocket connection = socket;
    if (connection == null || connection.getReadyState() != OPEN_STATE
        || connection.getBufferedAmount() > MAX_BUFFERED_BYTES) {
      return false;
    }
    byte[] encoded;
    try {
      encoded = codec.encode(message);
    } catch (IOException exception) {
      throw new IllegalArgumentException("Invalid drawing message", exception);
    }
    Int8Array array = Int8Array.create(encoded.length + PACKET_HEADER_BYTES);
    array.set(0, (byte) WireFormat.ZERO.getValue());
    for (int i = 0; i < encoded.length; i++) {
      array.set(i + PACKET_HEADER_BYTES, encoded[i]);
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

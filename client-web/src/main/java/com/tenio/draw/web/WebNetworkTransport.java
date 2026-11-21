package com.tenio.draw.web;

import com.tenio.draw.client.net.NetworkTransport;
import com.tenio.draw.client.net.TransportListener;
import com.tenio.draw.shared.protocol.WireCodec;
import com.tenio.draw.shared.protocol.WireMap;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSObject;
import org.teavm.jso.typedarrays.ArrayBuffer;
import org.teavm.jso.typedarrays.Int8Array;

/**
 * Web {@link NetworkTransport} using the browser's native binary {@code WebSocket} API
 * via TeaVM JSO bindings.
 *
 * <p>Sends and receives unprefixed TenIO {@code BinaryWebSocketFrame} packets encoded by
 * {@link WireCodec} — identical application protocol to Desktop TCP/UDP.
 */
public final class WebNetworkTransport implements NetworkTransport {

  public static final int DEFAULT_WS_PORT = 8033;

  private JSObject socket;
  private TransportListener activeListener;
  private boolean connected;

  @Override
  public void connect(String host, int port, TransportListener listener) {
    disconnect();
    this.activeListener = listener;
    this.connected = false;
    String scheme = isPageHttps() ? "wss://" : "ws://";
    String url = scheme + host + ":" + port + "/";
    this.socket = openWebSocket(url, this);
  }

  @Override
  public void sendReliable(WireMap message) {
    if (socket == null || !connected) {
      return;
    }
    byte[] encoded = WireCodec.encodePacket(message, false);
    Int8Array array = Int8Array.create(encoded.length);
    for (int i = 0; i < encoded.length; i++) {
      array.set(i, encoded[i]);
    }
    sendBinary(socket, array.getBuffer());
  }

  @Override
  public void enableUdp(String host, int udpPort, String playerName, String udpToken) {
    // Web uses bidirectional WebSocket for all drawing and control traffic.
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
    connected = false;
    JSObject s = this.socket;
    this.socket = null;
    if (s != null) {
      closeWebSocket(s);
    }
  }

  /** Invoked from JS {@code socket.onopen}. */
  void handleOpen() {
    connected = true;
    if (activeListener != null) {
      activeListener.onConnected();
    }
  }

  /** Invoked from JS {@code socket.onmessage} with binary {@link ArrayBuffer}. */
  void handleBinaryMessage(ArrayBuffer buffer) {
    if (activeListener == null || buffer == null) {
      return;
    }
    try {
      Int8Array view = Int8Array.create(buffer);
      int len = view.getLength();
      byte[] bytes = new byte[len];
      for (int i = 0; i < len; i++) {
        bytes[i] = view.get(i);
      }
      WireMap decoded = WireCodec.decodeUnprefixedPacket(bytes);
      activeListener.onMessage(decoded, false);
    } catch (RuntimeException exception) {
      activeListener.onError("WebSocket decode error: " + exception.getMessage());
    }
  }

  /** Invoked from JS {@code socket.onclose}. */
  void handleClose(int code) {
    connected = false;
    socket = null;
    if (activeListener != null) {
      activeListener.onDisconnected("WebSocket closed (code=" + code + ")");
    }
  }

  /** Invoked from JS {@code socket.onerror}. */
  void handleError() {
    if (activeListener != null) {
      activeListener.onError("WebSocket connection error");
    }
  }

  @JSBody(script = "return window.location && window.location.protocol === 'https:';")
  private static native boolean isPageHttps();

  @JSBody(
      params = {"url", "bridge"},
      script = """
          var ws = new WebSocket(url);
          ws.binaryType = 'arraybuffer';
          ws.onopen = function() { bridge.$handleOpen(); };
          ws.onmessage = function(ev) {
            if (ev.data instanceof ArrayBuffer) {
              bridge.$handleBinaryMessage(ev.data);
            }
          };
          ws.onclose = function(ev) { bridge.$handleClose(ev.code || 0); };
          ws.onerror = function() { bridge.$handleError(); };
          return ws;
          """)
  private static native JSObject openWebSocket(String url, WebNetworkTransport bridge);

  @JSBody(params = {"ws", "buffer"}, script = "if (ws.readyState === 1) { ws.send(buffer); }")
  private static native void sendBinary(JSObject ws, ArrayBuffer buffer);

  @JSBody(params = {"ws"}, script = "try { ws.close(); } catch (e) {}")
  private static native void closeWebSocket(JSObject ws);
}

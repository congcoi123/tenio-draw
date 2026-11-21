package com.tenio.draw.desktop;

import com.tenio.draw.client.net.NetworkTransport;
import com.tenio.draw.client.net.TransportListener;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import com.tenio.draw.shared.protocol.WireCodec;
import com.tenio.draw.shared.protocol.WireMap;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Desktop {@link NetworkTransport} using TCP for reliable control/login/room/drawing-send
 * traffic and UDP for high-frequency server-to-client drawing broadcasts.
 *
 * <p>All socket I/O runs on daemon threads so the LibGDX render thread never blocks.
 */
public final class DesktopNetworkTransport implements NetworkTransport {

  public static final int DEFAULT_TCP_PORT = 8032;
  private static final int CONNECT_TIMEOUT_MS = 5000;
  private static final int MAX_DATAGRAM = 65507;

  private final AtomicBoolean active = new AtomicBoolean(false);
  private volatile Socket tcpSocket;
  private volatile DataOutputStream tcpOut;
  private volatile DatagramSocket udpSocket;
  private volatile boolean udpEnabled;
  private volatile ExecutorService writeExecutor;
  private volatile TransportListener activeListener;

  @Override
  public void connect(String host, int port, TransportListener listener) {
    disconnect();
    active.set(true);
    udpEnabled = false;
    activeListener = listener;

    ExecutorService writer = new ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(512),
        r -> {
          Thread t = new Thread(r, "tenio-draw-tcp-writer");
          t.setDaemon(true);
          return t;
        },
        new ThreadPoolExecutor.DiscardOldestPolicy());
    this.writeExecutor = writer;

    Thread connector = new Thread(() -> {
      try {
        Socket socket = new Socket();
        socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        socket.setTcpNoDelay(true);
        socket.setKeepAlive(true);
        this.tcpSocket = socket;
        this.tcpOut = new DataOutputStream(socket.getOutputStream());
        DataInputStream in = new DataInputStream(socket.getInputStream());

        listener.onConnected();
        readTcpLoop(socket, in, listener);
      } catch (IOException exception) {
        if (active.getAndSet(false)) {
          listener.onDisconnected("Connection failed: " + exception.getMessage());
        }
      }
    }, "tenio-draw-tcp-reader");
    connector.setDaemon(true);
    connector.start();
  }

  private void readTcpLoop(Socket socket, DataInputStream in, TransportListener listener) {
    try {
      while (active.get() && !socket.isClosed()) {
        WireMap msg = WireCodec.readTcpPacket(in);
        if (msg == null) {
          break;
        }
        listener.onMessage(msg, false);
      }
    } catch (IOException | RuntimeException exception) {
      if (active.get()) {
        listener.onError("TCP read error: " + exception.getMessage());
      }
    } finally {
      closeSocketsOnly();
      if (active.getAndSet(false)) {
        listener.onDisconnected("Disconnected from server");
      }
    }
  }

  @Override
  public void sendReliable(WireMap message) {
    ExecutorService writer = this.writeExecutor;
    if (!active.get() || writer == null || writer.isShutdown()) {
      return;
    }
    byte[] encoded = WireCodec.encodePacket(message, true);
    writer.execute(() -> {
      DataOutputStream out = this.tcpOut;
      if (out == null || !active.get()) {
        return;
      }
      try {
        out.write(encoded);
        out.flush();
      } catch (IOException ignored) {
        closeSocketsOnly();
      }
    });
  }

  @Override
  public void enableUdp(String host, int udpPort, String playerName, String udpToken) {
    TransportListener listener = this.activeListener;
    if (listener != null) {
      enableUdpWithListener(host, udpPort, playerName, udpToken, listener);
    }
  }

  /** Starts the UDP receive loop bound to the active listener. */
  public void enableUdpWithListener(
      String host, int udpPort, String playerName, String udpToken, TransportListener listener) {
    if (!active.get()) {
      return;
    }
    Thread udpThread = new Thread(() -> {
      try {
        InetAddress addr = InetAddress.getByName(host);
        DatagramSocket sock = new DatagramSocket();
        sock.connect(addr, udpPort);
        this.udpSocket = sock;
        this.udpEnabled = true;

        WireMap authBody = new WireMap()
            .putString(ProtocolKeys.NAME, playerName)
            .putString(ProtocolKeys.UDP_TOKEN, udpToken);
        WireMap wrapper = new WireMap()
            .putMap(ProtocolKeys.TENIO_UDP_MESSAGE_DATA, authBody);
        byte[] bytes = WireCodec.encodePacket(wrapper, false);
        sock.send(new DatagramPacket(bytes, bytes.length, addr, udpPort));

        byte[] buf = new byte[MAX_DATAGRAM];
        DatagramPacket packet = new DatagramPacket(buf, buf.length);
        while (active.get() && !sock.isClosed()) {
          packet.setLength(buf.length);
          sock.receive(packet);
          try {
            byte[] slice = Arrays.copyOfRange(
                packet.getData(), packet.getOffset(), packet.getOffset() + packet.getLength());
            WireMap msg = WireCodec.decodeUnprefixedPacket(slice);
            listener.onMessage(msg, true);
          } catch (RuntimeException ignored) {
            // Ignore malformed datagram without stopping loop
          }
        }
      } catch (IOException ignored) {
        this.udpEnabled = false;
      }
    }, "tenio-draw-udp-reader");
    udpThread.setDaemon(true);
    udpThread.start();
  }

  @Override
  public int getDefaultPort() {
    return DEFAULT_TCP_PORT;
  }

  @Override
  public String getTransportLabel() {
    return udpEnabled ? "TCP+UDP" : "TCP";
  }

  @Override
  public void disconnect() {
    active.set(false);
    udpEnabled = false;
    closeSocketsOnly();
    ExecutorService writer = this.writeExecutor;
    if (writer != null) {
      writer.shutdownNow();
      this.writeExecutor = null;
    }
  }

  private void closeSocketsOnly() {
    Socket s = this.tcpSocket;
    this.tcpSocket = null;
    this.tcpOut = null;
    if (s != null) {
      try {
        s.close();
      } catch (IOException ignored) {
        // Best-effort close
      }
    }
    DatagramSocket u = this.udpSocket;
    this.udpSocket = null;
    if (u != null) {
      u.close();
    }
  }
}

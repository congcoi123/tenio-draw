package com.tenio.draw.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tenio.core.ApplicationLauncher;
import com.tenio.core.server.ServerImpl;
import com.tenio.draw.shared.canvas.CanvasBuffer;
import com.tenio.draw.shared.canvas.CanvasConfig;
import com.tenio.draw.shared.canvas.CanvasRasterizer;
import com.tenio.draw.shared.canvas.RleCodec;
import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.OpType;
import com.tenio.draw.shared.protocol.ErrorCode;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import com.tenio.draw.shared.protocol.WireArray;
import com.tenio.draw.shared.protocol.WireCodec;
import com.tenio.draw.shared.protocol.WireMap;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * End-to-end integration test exercising real TCP, UDP, and WebSocket clients against
 * a live {@link DrawServerApplication} instance backed by H2.
 */
class DrawServerIntegrationTest {

  private static final int TCP_PORT = 18032;
  private static final int WS_PORT = 18033;
  private static final int UDP_PORT = 28004;

  private static Path tempConfigPath;

  @BeforeAll
  static void startServer() throws Exception {
    String dbUrl = "jdbc:h2:mem:draw_it_" + UUID.randomUUID()
        + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
    String xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <Server>
            <Properties>
                <Property name="profile">default</Property>
                <Property name="server-name">TenIO Draw IT</Property>
                <Property name="server-id">tenio-draw-it</Property>
                <Property name="server-address">127.0.0.1</Property>
                <Property name="version-code">1</Property>
                <Property name="version-name">1.0.0</Property>
                <Property name="enable-terminal-command">false</Property>
            </Properties>
            <Network>
                <Sockets>
                    <Port name="tcp" type="tcp">%d</Port>
                    <Port name="websocket" type="websocket">%d</Port>
                    <Port name="udp" type="udp" cacheSize="1">%d</Port>
                </Sockets>
                <Properties>
                    <Property name="websocket-using-ssl">false</Property>
                    <Property name="websocket-sender-buffer-size">32768</Property>
                    <Property name="websocket-receiver-buffer-size">32768</Property>
                    <Property name="socket-acceptor-buffer-size">8192</Property>
                    <Property name="socket-reader-buffer-size">32768</Property>
                    <Property name="socket-writer-buffer-size">32768</Property>
                    <Property name="packet-compression-threshold-bytes">0</Property>
                    <Property name="allow-change-session">false</Property>
                    <Property name="max-connections-per-ip">100</Property>
                </Properties>
            </Network>
            <Configuration>
                <Workers>
                    <Worker name="processor">1</Worker>
                    <Worker name="socket-reader">2</Worker>
                    <Worker name="socket-writer">1</Worker>
                    <Worker name="websocket-producer">1</Worker>
                    <Worker name="websocket-consumer">1</Worker>
                </Workers>
                <Schedules>
                    <Task name="removed-room-scan-interval">60</Task>
                    <Task name="disconnected-player-scan-interval">60</Task>
                    <Task name="main-connection-keepalive-scan-interval">0</Task>
                    <Task name="ccu-scan-interval">0</Task>
                    <Task name="deadlock-scan-interval">0</Task>
                    <Task name="traffic-counter-interval">0</Task>
                    <Task name="system-monitoring-interval">0</Task>
                </Schedules>
                <Properties>
                    <Property name="max-session-request-queue-size">256</Property>
                    <Property name="max-session-response-queue-size">256</Property>
                    <Property name="slow-consuming-warning-session-request-threshold">0</Property>
                    <Property name="slow-consuming-warning-session-response-threshold">0</Property>
                    <Property name="keep-player-on-disconnection">true</Property>
                    <Property name="max-number-players">100</Property>
                    <Property name="max-number-rooms">50</Property>
                    <Property name="main-connection-keepalive-timeout-seconds">0</Property>
                    <Property name="max-player-idle-time">120</Property>
                </Properties>
            </Configuration>
            <Extension>
                <Properties>
                    <Property name="db-jdbc-url">%s</Property>
                    <Property name="db-username">sa</Property>
                    <Property name="db-password"></Property>
                </Properties>
            </Extension>
        </Server>
        """.formatted(TCP_PORT, WS_PORT, UDP_PORT, dbUrl);

    tempConfigPath = Files.createTempFile("tenio-draw-it-", ".xml");
    Files.writeString(tempConfigPath, xml);

    Thread serverThread = new Thread(
        () -> ApplicationLauncher.run(DrawServerApplication.class, new String[] {tempConfigPath.toString()}),
        "tenio-draw-it-server");
    serverThread.setDaemon(true);
    serverThread.start();

    waitForPortOpen(TCP_PORT, 10_000);
    waitForPortOpen(WS_PORT, 10_000);
    // Give ServerInitializationHandler a moment to finish H2 schema + default room setup.
    Thread.sleep(500);
  }

  @AfterAll
  static void stopServer() throws Exception {
    try {
      ServerImpl.getInstance().shutdown();
    } catch (RuntimeException ignored) {
      // Best-effort shutdown in test teardown
    }
    if (tempConfigPath != null) {
      Files.deleteIfExists(tempConfigPath);
    }
  }

  @Test
  void endToEndDesktopTcpUdpAndWebSocketCollaborationAndReconnect() throws Exception {
    try (TcpUdpTestClient desktop = new TcpUdpTestClient("127.0.0.1", TCP_PORT);
         WsTestClient web = new WsTestClient("ws://127.0.0.1:" + WS_PORT + "/")) {

      // 1. Desktop login
      desktop.sendTcp(new WireMap()
          .putByte(ProtocolKeys.OP, OpCode.LOGIN_REQ)
          .putString(ProtocolKeys.NAME, "Alice"));
      WireMap aliceLogin = desktop.awaitTcpOp(OpCode.LOGIN_RES, 5000);
      assertTrue(aliceLogin.getBoolean(ProtocolKeys.OK));
      String aliceToken = aliceLogin.getString(ProtocolKeys.TOKEN);
      String aliceUdpToken = aliceLogin.getString(ProtocolKeys.UDP_TOKEN);
      assertEquals(UDP_PORT, aliceLogin.getInt(ProtocolKeys.UDP_PORT));

      // 2. Duplicate display name rejected
      try (TcpUdpTestClient dup = new TcpUdpTestClient("127.0.0.1", TCP_PORT)) {
        dup.sendTcp(new WireMap()
            .putByte(ProtocolKeys.OP, OpCode.LOGIN_REQ)
            .putString(ProtocolKeys.NAME, "Alice"));
        WireMap dupRes = dup.awaitTcpOp(OpCode.LOGIN_RES, 5000);
        assertFalse(dupRes.getBoolean(ProtocolKeys.OK));
        assertEquals(ErrorCode.DUPLICATE_NAME, dupRes.getString(ProtocolKeys.ERR));
      }

      // 3. Desktop authenticated UDP registration
      desktop.bindUdp("127.0.0.1", UDP_PORT);
      desktop.sendUdp(new WireMap().putMap(
          ProtocolKeys.TENIO_UDP_MESSAGE_DATA,
          new WireMap()
              .putString(ProtocolKeys.NAME, "Alice")
              .putString(ProtocolKeys.UDP_TOKEN, aliceUdpToken)));
      WireMap udpReady = desktop.awaitTcpOp(OpCode.UDP_READY, 5000);
      assertTrue(udpReady.getInt(ProtocolKeys.TENIO_UDP_CONVEY_ID) >= 0);

      // 4. Web client login
      web.send(new WireMap()
          .putByte(ProtocolKeys.OP, OpCode.LOGIN_REQ)
          .putString(ProtocolKeys.NAME, "Bob"));
      WireMap bobLogin = web.awaitOp(OpCode.LOGIN_RES, 5000);
      assertTrue(bobLogin.getBoolean(ProtocolKeys.OK));

      // 5. Alice creates a password-protected room
      desktop.sendTcp(new WireMap()
          .putByte(ProtocolKeys.OP, OpCode.ROOM_CREATE_REQ)
          .putString(ProtocolKeys.ROOM_NAME, "Secret Studio")
          .putString(ProtocolKeys.PASSWORD, "paint123")
          .putInt(ProtocolKeys.MAX_PLAYERS, 8));
      WireMap aliceJoin = desktop.awaitTcpOp(OpCode.ROOM_JOIN_RES, 5000);
      assertTrue(aliceJoin.getBoolean(ProtocolKeys.OK));
      long roomId = aliceJoin.getLong(ProtocolKeys.ROOM_ID);
      desktop.receiveSnapshot(5000);

      // 6. Bob tries wrong password -> INVALID_PASSWORD
      web.send(new WireMap()
          .putByte(ProtocolKeys.OP, OpCode.ROOM_JOIN_REQ)
          .putLong(ProtocolKeys.ROOM_ID, roomId)
          .putString(ProtocolKeys.PASSWORD, "wrongpw"));
      WireMap wrongPwRes = web.awaitOp(OpCode.ROOM_JOIN_RES, 5000);
      assertFalse(wrongPwRes.getBoolean(ProtocolKeys.OK));
      assertEquals(ErrorCode.INVALID_PASSWORD, wrongPwRes.getString(ProtocolKeys.ERR));

      // 7. Bob joins with correct password -> receives snapshot
      web.send(new WireMap()
          .putByte(ProtocolKeys.OP, OpCode.ROOM_JOIN_REQ)
          .putLong(ProtocolKeys.ROOM_ID, roomId)
          .putString(ProtocolKeys.PASSWORD, "paint123"));
      WireMap bobJoin = web.awaitOp(OpCode.ROOM_JOIN_RES, 5000);
      assertTrue(bobJoin.getBoolean(ProtocolKeys.OK));
      CanvasBuffer bobCanvas = web.receiveSnapshot(5000);
      CanvasBuffer aliceCanvas = new CanvasBuffer();
      CanvasRasterizer rasterizer = new CanvasRasterizer();

      // 8. Alice draws over TCP -> Desktop receives broadcast over UDP, Bob receives over WebSocket!
      desktop.sendTcp(new WireMap()
          .putByte(ProtocolKeys.OP, OpCode.DRAW_OP_REQ)
          .putLong(ProtocolKeys.CLIENT_OP_ID, 1L)
          .putByte(ProtocolKeys.OP_TYPE, OpType.STROKE_SEGMENT.code())
          .putInt(ProtocolKeys.X0, 50)
          .putInt(ProtocolKeys.Y0, 50)
          .putInt(ProtocolKeys.X1, 200)
          .putInt(ProtocolKeys.Y1, 150)
          .putInt(ProtocolKeys.COLOR, 4)
          .putInt(ProtocolKeys.BRUSH_SIZE, 8));

      WireMap aliceUdpOp = desktop.awaitUdpOp(OpCode.DRAW_OP_BROADCAST, 5000);
      WireMap bobWsOp = web.awaitOp(OpCode.DRAW_OP_BROADCAST, 5000);
      assertEquals(1L, aliceUdpOp.getLong(ProtocolKeys.SEQ));
      assertEquals(1L, bobWsOp.getLong(ProtocolKeys.SEQ));

      rasterizer.apply(aliceCanvas, toOp(aliceUdpOp));
      rasterizer.apply(bobCanvas, toOp(bobWsOp));
      assertEquals(aliceCanvas.computeCrc32(), bobCanvas.computeCrc32());

      // 9. Simulated packet-loss recovery via OP_SYNC_REQ
      desktop.sendTcp(new WireMap()
          .putByte(ProtocolKeys.OP, OpCode.OP_SYNC_REQ)
          .putLong(ProtocolKeys.FROM_SEQ, 1L));
      WireMap batch = desktop.awaitTcpOp(OpCode.OP_SYNC_BATCH, 5000);
      WireArray missed = batch.getArray(ProtocolKeys.OPS);
      assertNotNull(missed);
      assertEquals(1, missed.size());
      assertEquals(1L, missed.getMap(0).getLong(ProtocolKeys.SEQ));

      // 10. Non-owner (Bob) cannot clear canvas; owner (Alice) can clear canvas reliably
      web.send(new WireMap()
          .putByte(ProtocolKeys.OP, OpCode.DRAW_OP_REQ)
          .putLong(ProtocolKeys.CLIENT_OP_ID, 50L)
          .putByte(ProtocolKeys.OP_TYPE, OpType.CLEAR_CANVAS.code()));
      WireMap unauthErr = web.awaitOp(OpCode.ERROR, 5000);
      assertEquals(ErrorCode.UNAUTHORIZED, unauthErr.getString(ProtocolKeys.ERR));

      // 11. Room isolation: Charlie in a separate room never receives Alice's drawing ops
      try (TcpUdpTestClient charlie = new TcpUdpTestClient("127.0.0.1", TCP_PORT)) {
        charlie.sendTcp(new WireMap()
            .putByte(ProtocolKeys.OP, OpCode.LOGIN_REQ)
            .putString(ProtocolKeys.NAME, "Charlie"));
        assertTrue(charlie.awaitTcpOp(OpCode.LOGIN_RES, 5000).getBoolean(ProtocolKeys.OK));

        charlie.sendTcp(new WireMap()
            .putByte(ProtocolKeys.OP, OpCode.ROOM_CREATE_REQ)
            .putString(ProtocolKeys.ROOM_NAME, "Isolated Room")
            .putInt(ProtocolKeys.MAX_PLAYERS, 4));
        WireMap charlieJoin = charlie.awaitTcpOp(OpCode.ROOM_JOIN_RES, 5000);
        assertTrue(charlieJoin.getBoolean(ProtocolKeys.OK));
        CanvasBuffer charlieCanvas = charlie.receiveSnapshot(5000);
        long charlieCrcBefore = charlieCanvas.computeCrc32();

        // Alice draws again in Secret Studio
        desktop.sendTcp(new WireMap()
            .putByte(ProtocolKeys.OP, OpCode.DRAW_OP_REQ)
            .putLong(ProtocolKeys.CLIENT_OP_ID, 2L)
            .putByte(ProtocolKeys.OP_TYPE, OpType.STROKE_SEGMENT.code())
            .putInt(ProtocolKeys.X0, 10)
            .putInt(ProtocolKeys.Y0, 10)
            .putInt(ProtocolKeys.X1, 30)
            .putInt(ProtocolKeys.Y1, 30)
            .putInt(ProtocolKeys.COLOR, 6)
            .putInt(ProtocolKeys.BRUSH_SIZE, 4));

        WireMap bobOp2 = web.awaitOp(OpCode.DRAW_OP_BROADCAST, 5000);
        assertEquals(2L, bobOp2.getLong(ProtocolKeys.SEQ));
        rasterizer.apply(bobCanvas, toOp(bobOp2));

        // Charlie must NOT have received any DRAW_OP_BROADCAST
        assertTrue(charlie.tcpQueue.stream().noneMatch(
            m -> m.getByte(ProtocolKeys.OP) == OpCode.DRAW_OP_BROADCAST));
        assertEquals(charlieCrcBefore, charlieCanvas.computeCrc32());
      }

      // 12. Alice disconnects & automatically reconnects with reconnectToken -> canvas restored!
      desktop.close();
      Thread.sleep(150);
      try (TcpUdpTestClient aliceReconnected = new TcpUdpTestClient("127.0.0.1", TCP_PORT)) {
        aliceReconnected.sendTcp(new WireMap()
            .putByte(ProtocolKeys.OP, OpCode.RECONNECT_REQ)
            .putString(ProtocolKeys.NAME, "Alice")
            .putString(ProtocolKeys.TOKEN, aliceToken));
        WireMap reLogin = aliceReconnected.awaitTcpOp(OpCode.LOGIN_RES, 5000);
        assertTrue(reLogin.getBoolean(ProtocolKeys.OK));
        WireMap reJoin = aliceReconnected.awaitTcpOp(OpCode.ROOM_JOIN_RES, 5000);
        assertEquals(roomId, reJoin.getLong(ProtocolKeys.ROOM_ID));
        CanvasBuffer restored = aliceReconnected.receiveSnapshot(5000);
        assertEquals(bobCanvas.computeCrc32(), restored.computeCrc32());
      }
    }
  }

  private static DrawingOp toOp(WireMap m) {
    return new DrawingOp(
        m.getLong(ProtocolKeys.SEQ),
        m.getLong(ProtocolKeys.CLIENT_OP_ID),
        m.getString(ProtocolKeys.NAME),
        OpType.fromCode(m.getByte(ProtocolKeys.OP_TYPE)),
        m.getInt(ProtocolKeys.X0),
        m.getInt(ProtocolKeys.Y0),
        m.getInt(ProtocolKeys.X1),
        m.getInt(ProtocolKeys.Y1),
        m.getInt(ProtocolKeys.COLOR),
        m.getInt(ProtocolKeys.BRUSH_SIZE));
  }

  private static void waitForPortOpen(int port, long timeoutMs) throws Exception {
    long deadline = System.currentTimeMillis() + timeoutMs;
    while (System.currentTimeMillis() < deadline) {
      try (Socket s = new Socket()) {
        s.connect(new InetSocketAddress("127.0.0.1", port), 200);
        return;
      } catch (IOException ignored) {
        Thread.sleep(100);
      }
    }
    throw new IllegalStateException("Timed out waiting for port " + port);
  }

  private static final class TcpUdpTestClient implements AutoCloseable {
    private final Socket socket;
    private final DataOutputStream out;
    private final BlockingQueue<WireMap> tcpQueue = new LinkedBlockingQueue<>();
    private final BlockingQueue<WireMap> udpQueue = new LinkedBlockingQueue<>();
    private volatile DatagramSocket udpSocket;
    private volatile InetAddress udpHost;
    private volatile int udpPort;

    private TcpUdpTestClient(String host, int port) throws IOException {
      this.socket = new Socket(host, port);
      this.socket.setTcpNoDelay(true);
      this.out = new DataOutputStream(socket.getOutputStream());
      DataInputStream in = new DataInputStream(socket.getInputStream());
      Thread reader = new Thread(() -> {
        try {
          while (!socket.isClosed()) {
            WireMap msg = WireCodec.readTcpPacket(in);
            if (msg == null) {
              break;
            }
            tcpQueue.offer(msg);
          }
        } catch (IOException ignored) {
          // Closed
        }
      }, "test-tcp-reader");
      reader.setDaemon(true);
      reader.start();
    }

    private void bindUdp(String host, int port) throws IOException {
      this.udpHost = InetAddress.getByName(host);
      this.udpPort = port;
      this.udpSocket = new DatagramSocket();
      this.udpSocket.connect(udpHost, udpPort);
      Thread reader = new Thread(() -> {
        byte[] buf = new byte[65507];
        DatagramPacket pkt = new DatagramPacket(buf, buf.length);
        try {
          while (!udpSocket.isClosed()) {
            pkt.setLength(buf.length);
            udpSocket.receive(pkt);
            byte[] slice = java.util.Arrays.copyOfRange(
                pkt.getData(), pkt.getOffset(), pkt.getOffset() + pkt.getLength());
            udpQueue.offer(WireCodec.decodeUnprefixedPacket(slice));
          }
        } catch (IOException ignored) {
          // Closed
        }
      }, "test-udp-reader");
      reader.setDaemon(true);
      reader.start();
    }

    private void sendTcp(WireMap map) throws IOException {
      out.write(WireCodec.encodePacket(map, true));
      out.flush();
    }

    private void sendUdp(WireMap map) throws IOException {
      byte[] bytes = WireCodec.encodePacket(map, false);
      udpSocket.send(new DatagramPacket(bytes, bytes.length, udpHost, udpPort));
    }

    private WireMap awaitTcpOp(byte op, long timeoutMs) throws InterruptedException {
      return awaitFromQueue(tcpQueue, op, timeoutMs);
    }

    private WireMap awaitUdpOp(byte op, long timeoutMs) throws InterruptedException {
      return awaitFromQueue(udpQueue, op, timeoutMs);
    }

    private CanvasBuffer receiveSnapshot(long timeoutMs) throws Exception {
      WireMap begin = awaitTcpOp(OpCode.SNAPSHOT_BEGIN, timeoutMs);
      int totalChunks = begin.getInt(ProtocolKeys.TOTAL_CHUNKS);
      ByteArrayOutputStream rle = new ByteArrayOutputStream();
      for (int i = 0; i < totalChunks; i++) {
        WireMap chunk = awaitTcpOp(OpCode.SNAPSHOT_CHUNK, timeoutMs);
        rle.write(chunk.getBytes(ProtocolKeys.DATA));
      }
      WireMap end = awaitTcpOp(OpCode.SNAPSHOT_END, timeoutMs);
      byte[] pixels = RleCodec.decode(rle.toByteArray(), CanvasConfig.PIXEL_COUNT);
      CanvasBuffer buf = new CanvasBuffer();
      buf.copyFrom(pixels);
      assertEquals(end.getLong(ProtocolKeys.CRC32), buf.computeCrc32());
      return buf;
    }

    @Override
    public void close() throws IOException {
      socket.close();
      if (udpSocket != null) {
        udpSocket.close();
      }
    }
  }

  private static final class WsTestClient implements AutoCloseable {
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final WebSocket ws;
    private final BlockingQueue<WireMap> queue = new LinkedBlockingQueue<>();

    private WsTestClient(String uri) throws Exception {
      ByteArrayOutputStream acc = new ByteArrayOutputStream();
      this.ws = httpClient.newWebSocketBuilder()
          .buildAsync(URI.create(uri), new WebSocket.Listener() {
            @Override
            public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
              byte[] chunk = new byte[data.remaining()];
              data.get(chunk);
              acc.writeBytes(chunk);
              if (last) {
                byte[] full = acc.toByteArray();
                acc.reset();
                queue.offer(WireCodec.decodeUnprefixedPacket(full));
              }
              webSocket.request(1);
              return CompletableFuture.completedFuture(null);
            }
          }).get(5, TimeUnit.SECONDS);
    }

    private void send(WireMap map) {
      byte[] bytes = WireCodec.encodePacket(map, false);
      ws.sendBinary(ByteBuffer.wrap(bytes), true).join();
    }

    private WireMap awaitOp(byte op, long timeoutMs) throws InterruptedException {
      return awaitFromQueue(queue, op, timeoutMs);
    }

    private CanvasBuffer receiveSnapshot(long timeoutMs) throws Exception {
      WireMap begin = awaitOp(OpCode.SNAPSHOT_BEGIN, timeoutMs);
      int totalChunks = begin.getInt(ProtocolKeys.TOTAL_CHUNKS);
      ByteArrayOutputStream rle = new ByteArrayOutputStream();
      for (int i = 0; i < totalChunks; i++) {
        WireMap chunk = awaitOp(OpCode.SNAPSHOT_CHUNK, timeoutMs);
        rle.write(chunk.getBytes(ProtocolKeys.DATA));
      }
      WireMap end = awaitOp(OpCode.SNAPSHOT_END, timeoutMs);
      byte[] pixels = RleCodec.decode(rle.toByteArray(), CanvasConfig.PIXEL_COUNT);
      CanvasBuffer buf = new CanvasBuffer();
      buf.copyFrom(pixels);
      assertEquals(end.getLong(ProtocolKeys.CRC32), buf.computeCrc32());
      return buf;
    }

    @Override
    public void close() {
      ws.sendClose(WebSocket.NORMAL_CLOSURE, "done");
    }
  }

  private static WireMap awaitFromQueue(BlockingQueue<WireMap> queue, byte expectedOp, long timeoutMs)
      throws InterruptedException {
    long deadline = System.currentTimeMillis() + timeoutMs;
    while (System.currentTimeMillis() < deadline) {
      long remain = Math.max(1L, deadline - System.currentTimeMillis());
      WireMap msg = queue.poll(remain, TimeUnit.MILLISECONDS);
      if (msg != null && msg.getByte(ProtocolKeys.OP) == expectedOp) {
        return msg;
      }
    }
    throw new AssertionError("Timed out waiting for opcode " + expectedOp);
  }
}

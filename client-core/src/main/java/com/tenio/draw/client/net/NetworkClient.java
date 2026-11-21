package com.tenio.draw.client.net;

import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.DrawingTool;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import com.tenio.draw.shared.protocol.WireMap;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Thread-safe client networking facade that marshals transport callbacks onto the LibGDX
 * render thread, manages heartbeat keepalives, and drives automatic token-based reconnection.
 */
public final class NetworkClient implements TransportListener {

  /** High-level listener invoked strictly on the LibGDX render thread via {@link #update(float)}. */
  public interface ClientEventListener {
    void onStatusChanged(ConnectionStatus status, String detail);

    void onMessageReceived(WireMap message, boolean fromUdp);
  }

  private static final float HEARTBEAT_INTERVAL_SECONDS = 15.0f;
  private static final float INITIAL_RECONNECT_DELAY_SECONDS = 1.5f;
  private static final float MAX_RECONNECT_DELAY_SECONDS = 6.0f;

  private final NetworkTransport transport;
  private final Deque<Runnable> pendingEvents = new ArrayDeque<>();
  private final Object queueLock = new Object();

  private ClientEventListener listener;
  private ConnectionStatus status = ConnectionStatus.DISCONNECTED;
  private String host = "localhost";
  private int port;
  private String displayName;
  private String reconnectToken;
  private boolean intentionalDisconnect;
  private boolean udpReady;
  private float heartbeatTimer;
  private float reconnectTimer;
  private float reconnectDelay = INITIAL_RECONNECT_DELAY_SECONDS;
  private long clientOpCounter;

  public NetworkClient(NetworkTransport transport) {
    this.transport = transport;
    this.port = transport.getDefaultPort();
  }

  public void setListener(ClientEventListener listener) {
    this.listener = listener;
  }

  public ConnectionStatus getStatus() {
    return status;
  }

  public String getDisplayName() {
    return displayName;
  }

  public int getDefaultPort() {
    return transport.getDefaultPort();
  }

  public String getTransportBadge() {
    if (status == ConnectionStatus.CONNECTED) {
      return status.label() + " (" + transport.getTransportLabel() + ")";
    }
    return status.label();
  }

  public long nextClientOpId() {
    return ++clientOpCounter;
  }

  /** Connects to the server and sends {@code LOGIN_REQ}. */
  public void connectAndLogin(String host, int port, String displayName) {
    this.host = host;
    this.port = port;
    this.displayName = displayName;
    this.reconnectToken = null;
    this.intentionalDisconnect = false;
    this.udpReady = false;
    this.reconnectDelay = INITIAL_RECONNECT_DELAY_SECONDS;
    setStatus(ConnectionStatus.CONNECTING, "Connecting to " + host + ":" + port);
    transport.connect(host, port, this);
  }

  /** Intentionally disconnects and cancels automatic reconnection. */
  public void disconnect() {
    this.intentionalDisconnect = true;
    this.reconnectToken = null;
    this.udpReady = false;
    transport.disconnect();
    setStatus(ConnectionStatus.DISCONNECTED, "Disconnected");
  }

  public void sendRoomListRequest() {
    sendReliable(new WireMap().putByte(ProtocolKeys.OP, OpCode.ROOM_LIST_REQ));
  }

  public void sendCreateRoom(String roomName, String password, int maxPlayers) {
    WireMap map = new WireMap()
        .putByte(ProtocolKeys.OP, OpCode.ROOM_CREATE_REQ)
        .putString(ProtocolKeys.ROOM_NAME, roomName)
        .putInt(ProtocolKeys.MAX_PLAYERS, maxPlayers);
    if (password != null && !password.isEmpty()) {
      map.putString(ProtocolKeys.PASSWORD, password);
    }
    sendReliable(map);
  }

  public void sendJoinRoom(long roomId, String password) {
    WireMap map = new WireMap()
        .putByte(ProtocolKeys.OP, OpCode.ROOM_JOIN_REQ)
        .putLong(ProtocolKeys.ROOM_ID, roomId);
    if (password != null && !password.isEmpty()) {
      map.putString(ProtocolKeys.PASSWORD, password);
    }
    sendReliable(map);
  }

  public void sendLeaveRoom() {
    sendReliable(new WireMap().putByte(ProtocolKeys.OP, OpCode.ROOM_LEAVE_REQ));
  }

  public void sendToolUpdate(DrawingTool tool, int colorIndex, int brushSize) {
    sendReliable(new WireMap()
        .putByte(ProtocolKeys.OP, OpCode.TOOL_UPDATE)
        .putByte(ProtocolKeys.TOOL, tool.code())
        .putInt(ProtocolKeys.COLOR, colorIndex)
        .putInt(ProtocolKeys.BRUSH_SIZE, brushSize));
  }

  public void sendDrawOp(DrawingOp op) {
    sendReliable(new WireMap()
        .putByte(ProtocolKeys.OP, OpCode.DRAW_OP_REQ)
        .putLong(ProtocolKeys.CLIENT_OP_ID, op.clientOpId())
        .putByte(ProtocolKeys.OP_TYPE, op.opType().code())
        .putInt(ProtocolKeys.X0, op.x0())
        .putInt(ProtocolKeys.Y0, op.y0())
        .putInt(ProtocolKeys.X1, op.x1())
        .putInt(ProtocolKeys.Y1, op.y1())
        .putInt(ProtocolKeys.COLOR, op.colorIndex())
        .putInt(ProtocolKeys.BRUSH_SIZE, op.brushSize()));
  }

  public void sendOpSyncRequest(long fromSeq) {
    sendReliable(new WireMap()
        .putByte(ProtocolKeys.OP, OpCode.OP_SYNC_REQ)
        .putLong(ProtocolKeys.FROM_SEQ, fromSeq));
  }

  public void sendReliable(WireMap message) {
    if (status == ConnectionStatus.CONNECTED || status == ConnectionStatus.CONNECTING) {
      transport.sendReliable(message);
    }
  }

  /** Must be called once per frame on the LibGDX render thread. */
  public void update(float delta) {
    while (true) {
      Runnable event;
      synchronized (queueLock) {
        event = pendingEvents.pollFirst();
      }
      if (event == null) {
        break;
      }
      event.run();
    }

    if (status == ConnectionStatus.CONNECTED) {
      heartbeatTimer += delta;
      if (heartbeatTimer >= HEARTBEAT_INTERVAL_SECONDS) {
        heartbeatTimer = 0f;
        sendReliable(new WireMap()
            .putByte(ProtocolKeys.OP, OpCode.HEARTBEAT)
            .putLong(ProtocolKeys.TIMESTAMP, System.currentTimeMillis()));
      }
    } else if (status == ConnectionStatus.RECONNECTING && !intentionalDisconnect) {
      reconnectTimer -= delta;
      if (reconnectTimer <= 0f) {
        reconnectTimer = reconnectDelay;
        reconnectDelay = Math.min(MAX_RECONNECT_DELAY_SECONDS, reconnectDelay * 1.5f);
        transport.connect(host, port, this);
      }
    }
  }

  @Override
  public void onConnected() {
    enqueue(() -> {
      heartbeatTimer = 0f;
      if (reconnectToken != null && displayName != null) {
        transport.sendReliable(new WireMap()
            .putByte(ProtocolKeys.OP, OpCode.RECONNECT_REQ)
            .putString(ProtocolKeys.NAME, displayName)
            .putString(ProtocolKeys.TOKEN, reconnectToken));
      } else if (displayName != null) {
        transport.sendReliable(new WireMap()
            .putByte(ProtocolKeys.OP, OpCode.LOGIN_REQ)
            .putString(ProtocolKeys.NAME, displayName));
      }
    });
  }

  @Override
  public void onMessage(WireMap message, boolean fromUdp) {
    enqueue(() -> handleInboundOnRenderThread(message, fromUdp));
  }

  @Override
  public void onDisconnected(String reason) {
    enqueue(() -> {
      udpReady = false;
      if (intentionalDisconnect) {
        setStatus(ConnectionStatus.DISCONNECTED, reason);
        return;
      }
      if (reconnectToken != null) {
        reconnectTimer = INITIAL_RECONNECT_DELAY_SECONDS;
        setStatus(ConnectionStatus.RECONNECTING, "Connection lost; reconnecting...");
      } else {
        setStatus(ConnectionStatus.DISCONNECTED, reason);
      }
    });
  }

  @Override
  public void onError(String message) {
    enqueue(() -> {
      if (listener != null) {
        listener.onStatusChanged(status, message);
      }
    });
  }

  private void handleInboundOnRenderThread(WireMap message, boolean fromUdp) {
    byte op = message.getByte(ProtocolKeys.OP);
    if (op == OpCode.LOGIN_RES) {
      boolean ok = message.getBoolean(ProtocolKeys.OK);
      if (ok) {
        this.displayName = message.getString(ProtocolKeys.NAME);
        this.reconnectToken = message.getString(ProtocolKeys.TOKEN);
        this.reconnectDelay = INITIAL_RECONNECT_DELAY_SECONDS;
        setStatus(ConnectionStatus.CONNECTED, "Connected as " + displayName);

        int udpPort = message.getInt(ProtocolKeys.UDP_PORT);
        String udpToken = message.getString(ProtocolKeys.UDP_TOKEN);
        if (udpPort > 0 && udpToken != null && !udpToken.isEmpty()) {
          transport.enableUdp(host, udpPort, displayName, udpToken);
        }
      } else {
        // Explicit login/token rejection: stop auto-reconnect so user can re-enter name.
        this.intentionalDisconnect = true;
        this.reconnectToken = null;
        setStatus(ConnectionStatus.DISCONNECTED, message.getString(ProtocolKeys.MSG));
      }
    } else if (op == OpCode.UDP_READY) {
      this.udpReady = true;
      if (listener != null) {
        listener.onStatusChanged(status, getTransportBadge());
      }
    }

    if (listener != null) {
      listener.onMessageReceived(message, fromUdp);
    }
  }

  public boolean isUdpReady() {
    return udpReady;
  }

  private void setStatus(ConnectionStatus newStatus, String detail) {
    this.status = newStatus;
    if (listener != null) {
      listener.onStatusChanged(newStatus, detail);
    }
  }

  private void enqueue(Runnable task) {
    synchronized (queueLock) {
      pendingEvents.addLast(task);
    }
  }
}

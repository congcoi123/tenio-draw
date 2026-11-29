package com.tenio.draw.client.net;

import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.DrawingTool;
import com.tenio.draw.shared.protocol.ErrorCode;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import com.tenio.client.data.DataMap;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Thread-safe client networking facade that marshals transport callbacks onto the LibGDX
 * render thread, manages heartbeat keepalives, and drives automatic token-based reconnection.
 */
public final class NetworkClient implements TransportListener {

    private static final int MAX_EVENTS_PER_FRAME = 128;
    private static final int MAX_PENDING_EVENTS = 1024;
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
    private long roomId;
    private long connectionGeneration;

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

    /**
     * Connects to the server, resuming the previous authenticated player when the host,
     * port and display name match. A different endpoint or name starts a fresh login.
     *
     * @param host server host
     * @param port reliable transport port
     * @param displayName player identity
     */
    public void connectAndLogin(String host, int port, String displayName) {
        boolean resume = reconnectToken != null && this.host.equals(host)
                && this.port == port && displayName.equals(this.displayName);
        this.host = host;
        this.port = port;
        this.displayName = displayName;
        if (!resume) {
            this.reconnectToken = null;
            this.roomId = 0L;
            this.clientOpCounter = 0L;
        }
        this.intentionalDisconnect = false;
        this.udpReady = false;
        this.reconnectDelay = INITIAL_RECONNECT_DELAY_SECONDS;
        setStatus(ConnectionStatus.CONNECTING, "Connecting to " + host + ":" + port);
        connectTransport();
    }

    /**
     * Intentionally disconnects and cancels automatic reconnection. Retains the in-memory
     * recovery token so reconnecting with the same endpoint and name can resume the player
     * retained by the server. Tokens are never sent to a different endpoint.
     */
    public void disconnect() {
        this.intentionalDisconnect = true;
        this.connectionGeneration++;
        this.udpReady = false;
        transport.disconnect();
        setStatus(ConnectionStatus.DISCONNECTED, "Disconnected");
    }

    public void sendRoomListRequest() {
        sendReliable(new DataMap().putByte(ProtocolKeys.OP, OpCode.ROOM_LIST_REQ));
    }

    public void sendCreateRoom(String roomName, String password, int maxPlayers) {
        DataMap map = new DataMap()
                .putByte(ProtocolKeys.OP, OpCode.ROOM_CREATE_REQ)
                .putString(ProtocolKeys.ROOM_NAME, roomName)
                .putInteger(ProtocolKeys.MAX_PLAYERS, maxPlayers);
        if (password != null && !password.isEmpty()) {
            map.putString(ProtocolKeys.PASSWORD, password);
        }
        sendReliable(map);
    }

    public void sendJoinRoom(long roomId, String password) {
        DataMap map = new DataMap()
                .putByte(ProtocolKeys.OP, OpCode.ROOM_JOIN_REQ)
                .putLong(ProtocolKeys.ROOM_ID, roomId);
        if (password != null && !password.isEmpty()) {
            map.putString(ProtocolKeys.PASSWORD, password);
        }
        sendReliable(map);
    }

    public void sendLeaveRoom() {
        sendReliable(new DataMap().putByte(ProtocolKeys.OP, OpCode.ROOM_LEAVE_REQ));
        roomId = 0L;
    }

    public void sendToolUpdate(DrawingTool tool, int colorIndex, int brushSize) {
        sendReliable(new DataMap()
                .putByte(ProtocolKeys.OP, OpCode.TOOL_UPDATE)
                .putLong(ProtocolKeys.ROOM_ID, roomId)
                .putByte(ProtocolKeys.TOOL, tool.code())
                .putInteger(ProtocolKeys.COLOR, colorIndex)
                .putInteger(ProtocolKeys.BRUSH_SIZE, brushSize));
    }

    /**
     * Queues drawing intent using the separate stroke, fill or clear command.
     *
     * @param op local operation with a monotonically increasing client ID
     * @return whether the request was accepted by the transport
     */
    public boolean sendDrawOp(DrawingOp op) {
        byte command = switch (op.opType()) {
            case FLOOD_FILL -> OpCode.FLOOD_FILL_REQ;
            case CLEAR_CANVAS -> OpCode.CLEAR_CANVAS_REQ;
            default -> OpCode.DRAW_OP_REQ;
        };
        return sendReliable(new DataMap()
                .putByte(ProtocolKeys.OP, command)
                .putLong(ProtocolKeys.ROOM_ID, roomId)
                .putLong(ProtocolKeys.CLIENT_OP_ID, op.clientOpId())
                .putByte(ProtocolKeys.OP_TYPE, op.opType().code())
                .putInteger(ProtocolKeys.X0, op.x0())
                .putInteger(ProtocolKeys.Y0, op.y0())
                .putInteger(ProtocolKeys.X1, op.x1())
                .putInteger(ProtocolKeys.Y1, op.y1())
                .putInteger(ProtocolKeys.COLOR, op.colorIndex())
                .putInteger(ProtocolKeys.BRUSH_SIZE, op.brushSize()));
    }

    public void sendOpSyncRequest(long fromSeq) {
        sendReliable(new DataMap()
                .putByte(ProtocolKeys.OP, OpCode.OP_SYNC_REQ)
                .putLong(ProtocolKeys.ROOM_ID, roomId)
                .putLong(ProtocolKeys.CLIENT_OP_ID, clientOpCounter)
                .putLong(ProtocolKeys.FROM_SEQ, fromSeq));
    }

    /**
     * Sends without blocking the render thread or hiding transport backpressure.
     *
     * @param message application request
     * @return whether the connected transport accepted this request locally
     */
    public boolean sendReliable(DataMap message) {
        if (status == ConnectionStatus.CONNECTED || status == ConnectionStatus.CONNECTING) {
            boolean accepted = transport.sendReliable(message);
            if (!accepted && listener != null) {
                listener.onStatusChanged(status, "Send queue busy; request was not sent");
            }
            return accepted;
        }
        return false;
    }

    /**
     * Must be called once per frame on the LibGDX render thread.
     */
    public void update(float delta) {
        transport.update(MAX_EVENTS_PER_FRAME);
        for (int dispatched = 0; dispatched < MAX_EVENTS_PER_FRAME; dispatched++) {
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
                sendReliable(new DataMap()
                        .putByte(ProtocolKeys.OP, OpCode.HEARTBEAT)
                        .putLong(ProtocolKeys.TIMESTAMP, System.currentTimeMillis()));
            }
        } else if (status == ConnectionStatus.RECONNECTING && !intentionalDisconnect) {
            reconnectTimer -= delta;
            if (reconnectTimer <= 0f) {
                reconnectTimer = reconnectDelay;
                reconnectDelay = Math.min(MAX_RECONNECT_DELAY_SECONDS, reconnectDelay * 1.5f);
                connectTransport();
            }
        }
    }

    @Override
    public void onConnected() {
        enqueue(() -> {
            heartbeatTimer = 0f;
            if (reconnectToken != null && displayName != null) {
                transport.sendReliable(new DataMap()
                        .putByte(ProtocolKeys.OP, OpCode.RECONNECT_REQ)
                        .putString(ProtocolKeys.NAME, displayName)
                        .putString(ProtocolKeys.TOKEN, reconnectToken));
            } else if (displayName != null) {
                transport.sendReliable(new DataMap()
                        .putByte(ProtocolKeys.OP, OpCode.LOGIN_REQ)
                        .putString(ProtocolKeys.NAME, displayName));
            }
        });
    }

    @Override
    public void onMessage(DataMap message, boolean fromUdp) {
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

    private void handleInboundOnRenderThread(DataMap message, boolean fromUdp) {
        byte op = message.getByte(ProtocolKeys.OP);
        if (op == OpCode.ROOM_JOIN_RES && message.getBoolean(ProtocolKeys.OK)) {
            roomId = message.getLong(ProtocolKeys.ROOM_ID);
        }
        if (op == OpCode.LOGIN_RES) {
            boolean ok = message.getBoolean(ProtocolKeys.OK);
            if (ok) {
                this.displayName = message.getString(ProtocolKeys.NAME);
                this.reconnectToken = message.getString(ProtocolKeys.TOKEN);
                this.reconnectDelay = INITIAL_RECONNECT_DELAY_SECONDS;
                setStatus(ConnectionStatus.CONNECTED, "Connected as " + displayName);

                int udpPort = message.getInteger(ProtocolKeys.UDP_PORT);
                String udpToken = message.getString(ProtocolKeys.UDP_TOKEN);
                if (udpPort > 0 && udpToken != null && !udpToken.isEmpty()) {
                    transport.enableUdp(host, udpPort, displayName, udpToken);
                }
            } else if (reconnectToken != null
                    && ErrorCode.INVALID_TOKEN.equals(message.getString(ProtocolKeys.ERR))) {
                // The retained player may have expired or the server may have restarted.
                this.reconnectToken = null;
                this.roomId = 0L;
                this.clientOpCounter = 0L;
                this.connectionGeneration++;
                transport.disconnect();
                setStatus(ConnectionStatus.CONNECTING, "Previous session expired; logging in again...");
                connectTransport();
                return;
            } else {
                // Explicit login rejection: stop auto-reconnect so user can re-enter name.
                this.intentionalDisconnect = true;
                this.reconnectToken = null;
                transport.disconnect();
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

    private void connectTransport() {
        long generation = ++connectionGeneration;
        transport.connect(host, port, new TransportListener() {
            @Override
            public void onConnected() {
                if (generation == connectionGeneration) {
                    NetworkClient.this.onConnected();
                }
            }

            @Override
            public void onMessage(DataMap message, boolean fromUdp) {
                if (generation == connectionGeneration) {
                    NetworkClient.this.onMessage(message, fromUdp);
                }
            }

            @Override
            public void onDisconnected(String reason) {
                if (generation == connectionGeneration) {
                    NetworkClient.this.onDisconnected(reason);
                }
            }

            @Override
            public void onError(String message) {
                if (generation == connectionGeneration) {
                    NetworkClient.this.onError(message);
                }
            }
        });
    }

    private void enqueue(Runnable task) {
        synchronized (queueLock) {
            if (pendingEvents.size() >= MAX_PENDING_EVENTS) {
                pendingEvents.clear();
                transport.disconnect();
                pendingEvents.addLast(() -> onDisconnected("Client event queue overflow; recovering connection"));
                return;
            }
            long generation = connectionGeneration;
            pendingEvents.addLast(() -> {
                if (generation == connectionGeneration) {
                    task.run();
                }
            });
        }
    }

    /**
     * High-level listener invoked strictly on the LibGDX render thread via {@link #update(float)}.
     */
    public interface ClientEventListener {
        void onStatusChanged(ConnectionStatus status, String detail);

        void onMessageReceived(DataMap message, boolean fromUdp);
    }
}

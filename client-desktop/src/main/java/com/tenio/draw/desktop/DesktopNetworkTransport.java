package com.tenio.draw.desktop;

import com.tenio.client.ClientEvent;
import com.tenio.client.ClientOptions;
import com.tenio.client.TenioClient;
import com.tenio.client.data.DataMap;
import com.tenio.draw.client.net.NetworkTransport;
import com.tenio.draw.client.net.TransportListener;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;

/**
 * Official SDK transport; socket I/O runs on SDK workers and events run on the render thread.
 */
public final class DesktopNetworkTransport implements NetworkTransport {

    public static final int DEFAULT_TCP_PORT = 8032;
    private static final long UDP_KEEPALIVE_INTERVAL_MILLIS = 15_000L;
    private static final int EVENT_CAPACITY = 1024;
    private static final int OUTBOUND_MESSAGE_CAPACITY = 512;
    private static final int OUTBOUND_BYTE_CAPACITY = 2 * 1024 * 1024;

    private TenioClient client;
    private TransportListener listener;
    private boolean udpReady;

    @Override
    public void connect(String host, int port, TransportListener listener) {
        disconnect();
        this.listener = listener;
        TenioClient connection = new TenioClient(EVENT_CAPACITY);
        client = connection;
        for (ClientEvent.Type type : ClientEvent.Type.values()) {
            connection.addEventListener(type, event -> handleEvent(connection, event));
        }
        try {
            String address = new URI("tcp", null, host, port, null, null, null).toASCIIString();
            connection.connect(ClientOptions.Builder.newInstance(address)
                    .setOutboundLimits(OUTBOUND_MESSAGE_CAPACITY, OUTBOUND_BYTE_CAPACITY).build());
        } catch (IllegalArgumentException | URISyntaxException exception) {
            connection.close();
            listener.onDisconnected("Invalid server address: " + exception.getMessage());
        }
    }

    @Override
    public void update(int maximumEvents) {
        if (client != null) {
            client.pollEvents(maximumEvents);
        }
    }

    private void handleEvent(TenioClient connection, ClientEvent event) {
        if (client != connection || listener == null) {
            return;
        }
        switch (event.getType()) {
            case CONNECTED -> listener.onConnected();
            case MESSAGE -> {
                if (event.getMessage().getData() instanceof DataMap message) {
                    if (message.getByte(ProtocolKeys.OP) == OpCode.UDP_READY) {
                        connection.setUdpConvey(message.getInteger(ProtocolKeys.TENIO_UDP_CONVEY_ID));
                        udpReady = true;
                        connection.startUdpKeepAlive(UDP_KEEPALIVE_INTERVAL_MILLIS,
                                () -> new DataMap().putShort(ProtocolKeys.OP, OpCode.HEARTBEAT)
                                        .putLong(ProtocolKeys.TIMESTAMP, System.currentTimeMillis()));
                    }
                    listener.onMessage(message, event.getTransport() == ClientEvent.Transport.UDP);
                }
            }
            case DISCONNECTED -> {
                udpReady = false;
                listener.onDisconnected(event.getReason());
            }
            case UDP_CLOSED -> udpReady = false;
            case CONNECT_FAILED -> listener.onDisconnected(event.getError() == null
                    ? event.getReason() : event.getError().getMessage());
            case ERROR -> listener.onError(event.getError() == null
                    ? event.getReason() : event.getError().getMessage());
            default -> {
                // UDP_OPENED precedes authenticated registration and is not readiness.
            }
        }
    }

    @Override
    public boolean sendReliable(DataMap message) {
        TenioClient connection = client;
        if (connection == null || !connection.isConnected()) {
            return false;
        }
        try {
            byte opcode = message.getByte(ProtocolKeys.OP);
            if (opcode == OpCode.LOGIN_REQ || opcode == OpCode.RECONNECT_REQ) {
                return connection.send(message);
            }
            return connection.sendCommand(opcode, message);
        } catch (IOException | IllegalStateException exception) {
            listener.onError("Cannot send request: " + exception.getMessage());
            connection.disconnect();
            return false;
        }
    }

    @Override
    public void enableUdp(String host, int port, String playerName, String token) {
        if (client == null || !client.isConnected()) {
            return;
        }
        try {
            client.openUdp(host, port);
            if (!client.sendUdpRegistration(new DataMap().putString(ProtocolKeys.NAME, playerName)
                    .putString(ProtocolKeys.UDP_TOKEN, token))) {
                client.closeUdp();
            }
        } catch (IOException | IllegalStateException exception) {
            client.closeUdp();
            listener.onError("UDP unavailable; reliable canvas recovery remains active");
        }
    }

    @Override
    public int getDefaultPort() {
        return DEFAULT_TCP_PORT;
    }

    @Override
    public String getTransportLabel() {
        return udpReady ? "TCP+UDP" : "TCP";
    }

    @Override
    public void disconnect() {
        TenioClient connection = client;
        client = null;
        listener = null;
        udpReady = false;
        if (connection != null) {
            connection.close();
        }
    }
}

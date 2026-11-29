package com.tenio.draw.client.net;

import com.tenio.client.data.DataMap;

/**
 * Platform-specific transport abstraction.
 *
 * <p>Desktop implements TCP (reliable) + UDP (high-frequency drawing updates).
 * Web implements bidirectional binary WebSocket frames.
 */
public interface NetworkTransport {

    /**
     * Initiates an asynchronous connection to the drawing server.
     */
    void connect(String host, int port, TransportListener listener);

    /**
     * Queues a message over TCP or WebSocket without waiting for socket I/O.
     *
     * @param message application request to encode
     * @return whether the transport accepted the request locally
     */
    boolean sendReliable(DataMap message);

    /**
     * Dispatches SDK events on the calling render thread without blocking for network I/O.
     *
     * @param maximumEvents maximum transport events to process during this frame
     */
    default void update(int maximumEvents) {
        // Browser transport callbacks already run on the browser event thread.
    }

    /**
     * Registers the optional UDP channel after TCP login succeeds (no-op on Web).
     */
    void enableUdp(String host, int udpPort, String playerName, String udpToken);

    /**
     * Returns the default server port for this platform (8032 Desktop TCP, 8033 Web WS).
     */
    int getDefaultPort();

    /**
     * Returns a short transport badge label (e.g. {@code "TCP+UDP"} or {@code "WebSocket"}).
     */
    String getTransportLabel();

    /**
     * Cleanly closes all sockets/channels and background threads.
     */
    void disconnect();
}

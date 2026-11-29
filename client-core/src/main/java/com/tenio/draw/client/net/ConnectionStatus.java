package com.tenio.draw.client.net;

/**
 * High-level network connection states displayed in the client UI.
 */
public enum ConnectionStatus {
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting..."),
    CONNECTED("Connected"),
    RECONNECTING("Reconnecting...");

    private final String label;

    ConnectionStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}

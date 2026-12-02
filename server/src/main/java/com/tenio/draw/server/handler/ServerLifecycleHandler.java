package com.tenio.draw.server.handler;

import com.tenio.core.handler.AbstractHandler;
import com.tenio.core.handler.event.EventServerInitialization;
import com.tenio.core.handler.event.EventServerTeardown;
import com.tenio.draw.server.config.DrawServerConfiguration;
import com.tenio.draw.server.service.DrawServerContext;
import com.tenio.spring.boot.annotation.EventHandler;

/**
 * Initializes H2/MySQL persistence and restores persisted rooms on server startup,
 * and flushes all dirty snapshots cleanly on server teardown.
 */
@EventHandler
public final class ServerLifecycleHandler extends AbstractHandler
        implements EventServerInitialization, EventServerTeardown {

    private final DrawServerConfiguration configuration;
    private final DrawServerContext context;

    /**
     * Creates this component with its application dependencies.
     *
     * @param configuration the drawing server configuration
     * @param context the drawing server context
     */
    public ServerLifecycleHandler(DrawServerConfiguration configuration, DrawServerContext context) {
        this.configuration = configuration;
        this.context = context;
    }

    @Override
    public void onServerInitialization(String serverName) {
        context.initialize(configuration, api());
        if (isInfoEnabled()) {
            info("DRAW SERVER READY", buildgen(serverName, " initialized with ",
                    context.getAllRooms().size(), " room(s), UDP port=", api().getUdpPort()));
        }
    }

    @Override
    public void onServerTeardown(String serverName) {
        if (isInfoEnabled()) {
            info("DRAW SERVER TEARDOWN", "Flushing snapshots and closing database pool...");
        }
        context.shutdown();
    }
}

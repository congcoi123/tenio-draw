package com.tenio.draw.server.handler;

import com.tenio.core.bootstrap.annotation.Autowired;
import com.tenio.core.bootstrap.annotation.EventHandler;
import com.tenio.core.handler.AbstractHandler;
import com.tenio.core.handler.event.EventServerInitialization;
import com.tenio.core.handler.event.EventServerTeardown;
import com.tenio.draw.server.config.DrawServerConfiguration;
import com.tenio.draw.server.service.DrawServerContext;

/**
 * Initializes H2/MySQL persistence and restores persisted rooms on server startup,
 * and flushes all dirty snapshots cleanly on server teardown.
 */
@EventHandler
public final class ServerLifecycleHandler extends AbstractHandler
        implements EventServerInitialization, EventServerTeardown {

    @Autowired
    private DrawServerConfiguration configuration;

    @Autowired
    private DrawServerContext context;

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

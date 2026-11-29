package com.tenio.draw.server.job;

import com.tenio.core.bootstrap.annotation.Autowired;
import com.tenio.core.bootstrap.annotation.Component;
import com.tenio.core.bootstrap.annotation.Scheduled;
import com.tenio.draw.server.persistence.PersistenceWorker;
import com.tenio.draw.server.service.DrawServerContext;

/**
 * Core-managed persistence schedule; database I/O remains on the bounded writer.
 */
@Component
public final class PersistenceJob {

    private static final long SNAPSHOT_FLUSH_INTERVAL_SECONDS = 5L;

    @Autowired
    private DrawServerContext context;

    /**
     * Queues dirty canvases after initialization; Core owns schedule startup and shutdown.
     */
    @Scheduled(intervalSeconds = SNAPSHOT_FLUSH_INTERVAL_SECONDS,
            initialDelaySeconds = SNAPSHOT_FLUSH_INTERVAL_SECONDS, threadName = "SAVE_DIRTY_CANVASES")
    public void flushCanvases() {
        PersistenceWorker worker = context.getPersistenceWorker();
        if (worker != null) {
            worker.flushDirtyRooms(context.getAllRooms());
        }
    }
}

package com.tenio.draw.server.job;

import com.tenio.core.bootstrap.annotation.Scheduled;
import com.tenio.draw.server.persistence.PersistenceWorker;
import com.tenio.draw.server.service.DrawServerContext;
import com.tenio.spring.boot.annotation.Component;

/**
 * Core-managed persistence schedule; database I/O remains on the bounded writer.
 */
@Component
public final class PersistenceJob {

    private static final long SNAPSHOT_FLUSH_INTERVAL_SECONDS = 5L;

    private final DrawServerContext context;

    /**
     * Creates this component with its application dependencies.
     *
     * @param context the drawing server context
     */
    public PersistenceJob(DrawServerContext context) {
        this.context = context;
    }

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

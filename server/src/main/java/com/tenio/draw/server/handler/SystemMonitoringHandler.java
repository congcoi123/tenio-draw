package com.tenio.draw.server.handler;

import com.tenio.common.logger.AbstractLogger;
import com.tenio.core.bootstrap.annotation.EventHandler;
import com.tenio.core.handler.event.EventSystemMonitoring;

@EventHandler
public class SystemMonitoringHandler extends AbstractLogger implements EventSystemMonitoring {

    @Override
    public void onSystemMonitoring(double cpuUsage, long totalMemory, long usedMemory, long freeMemory, long platformThreads) {
        info("SYSTEM MONITORING", "Current CPU: " + cpuUsage);
    }
}

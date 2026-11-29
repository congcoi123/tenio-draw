package com.tenio.draw.server.domain;

import com.tenio.draw.shared.canvas.CanvasConfig;
import com.tenio.draw.shared.model.DrawingTool;
import com.tenio.draw.shared.model.UserPresence;

/**
 * Thread-safe per-player tool selection and online status inside a drawing room.
 */
public final class PlayerToolState {

    private final String name;
    private volatile DrawingTool tool;
    private volatile int colorIndex;
    private volatile int brushSize;
    private volatile boolean online;

    public PlayerToolState(String name) {
        this.name = name;
        this.tool = DrawingTool.PEN;
        this.colorIndex = CanvasConfig.DEFAULT_PEN_COLOR_INDEX;
        this.brushSize = CanvasConfig.DEFAULT_BRUSH_SIZE;
        this.online = true;
    }

    public void updateTool(DrawingTool tool, int colorIndex, int brushSize) {
        this.tool = tool;
        this.colorIndex = colorIndex;
        this.brushSize = brushSize;
    }

    public boolean isOnline() {
        return online;
    }

    public void setOnline(boolean online) {
        this.online = online;
    }

    /**
     * Returns an immutable {@link UserPresence} snapshot for network broadcast.
     */
    public UserPresence toPresence() {
        return new UserPresence(name, tool, colorIndex, brushSize, online);
    }
}

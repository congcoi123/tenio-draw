package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.CanvasCommandService;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.spring.boot.annotation.ClientCommand;

/**
 * Commits pen and eraser segments.
 */
@ClientCommand(value = OpCode.DRAW_OP_REQ, name = "Draw stroke",
        description = "Commits pen and eraser segments", execution = ExecutionMode.INLINE,
        requestsPerSecond = 120, burst = 180)
public final class StrokeCommand extends AbstractDrawCommand {

    private final CanvasCommandService service;

    /**
     * Creates this component with its application dependencies.
     *
     * @param service the command service
     */
    public StrokeCommand(CanvasCommandService service) {
        this.service = service;
    }

    @Override
    protected boolean requiresCurrentRoom() {
        return true;
    }

    @Override
    protected void handle(Player player, ZeroMap message) {
        service.handleDrawOp(player, message);
    }
}

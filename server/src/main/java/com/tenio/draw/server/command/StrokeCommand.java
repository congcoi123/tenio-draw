package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.Autowired;
import com.tenio.core.bootstrap.annotation.ClientCommand;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.CanvasCommandService;
import com.tenio.draw.shared.protocol.OpCode;

/**
 * Commits pen and eraser segments.
 */
@ClientCommand(value = OpCode.DRAW_OP_REQ, name = "Draw stroke",
        description = "Commits pen and eraser segments", execution = ExecutionMode.INLINE,
        requestsPerSecond = 120, burst = 180)
public final class StrokeCommand extends AbstractDrawCommand {

    @Autowired
    private CanvasCommandService service;

    @Override
    protected boolean requiresCurrentRoom() {
        return true;
    }

    @Override
    protected void handle(Player player, ZeroMap message) {
        service.handleDrawOp(player, message);
    }
}

package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.CanvasCommandService;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.spring.boot.annotation.ClientCommand;

/**
 * Clears the canvas for its owner.
 */
@ClientCommand(value = OpCode.CLEAR_CANVAS_REQ, name = "Clear canvas",
        description = "Clears the canvas for its owner", execution = ExecutionMode.ROOM,
        mailboxCapacity = 256, requestsPerSecond = 1, burst = 1)
public final class ClearCommand extends AbstractDrawCommand {

    private final CanvasCommandService service;

    /**
     * Creates this component with its application dependencies.
     *
     * @param service the command service
     */
    public ClearCommand(CanvasCommandService service) {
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

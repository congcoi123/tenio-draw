package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.CanvasCommandService;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.spring.boot.annotation.ClientCommand;

/**
 * Recovers missing canvas operations and predictions.
 */
@ClientCommand(value = OpCode.OP_SYNC_REQ, name = "Synchronize canvas",
        description = "Recovers missing canvas operations and predictions", execution = ExecutionMode.ROOM,
        mailboxCapacity = 256, requestsPerSecond = 3, burst = 3)
public final class SynchronizeCanvasCommand extends AbstractDrawCommand {

    private final CanvasCommandService service;

    /**
     * Creates this component with its application dependencies.
     *
     * @param service the command service
     */
    public SynchronizeCanvasCommand(CanvasCommandService service) {
        this.service = service;
    }

    @Override
    protected boolean requiresCurrentRoom() {
        return true;
    }

    @Override
    protected void handle(Player player, ZeroMap message) {
        service.handleOpSync(player, message);
    }
}

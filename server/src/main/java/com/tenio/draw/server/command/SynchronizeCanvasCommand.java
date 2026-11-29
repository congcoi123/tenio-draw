package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.Autowired;
import com.tenio.core.bootstrap.annotation.ClientCommand;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.CanvasCommandService;
import com.tenio.draw.shared.protocol.OpCode;

/**
 * Recovers missing canvas operations and predictions.
 */
@ClientCommand(value = OpCode.OP_SYNC_REQ, name = "Synchronize canvas",
        description = "Recovers missing canvas operations and predictions", execution = ExecutionMode.ROOM,
        mailboxCapacity = 256, requestsPerSecond = 3, burst = 3)
public final class SynchronizeCanvasCommand extends AbstractDrawCommand {

    @Autowired
    private CanvasCommandService service;

    @Override
    protected boolean requiresCurrentRoom() {
        return true;
    }

    @Override
    protected void handle(Player player, ZeroMap message) {
        service.handleOpSync(player, message);
    }
}

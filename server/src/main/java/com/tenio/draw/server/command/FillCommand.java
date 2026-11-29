package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.Autowired;
import com.tenio.core.bootstrap.annotation.ClientCommand;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.CanvasCommandService;
import com.tenio.draw.shared.protocol.OpCode;

/**
 * Fills one contiguous canvas region.
 */
@ClientCommand(value = OpCode.FLOOD_FILL_REQ, name = "Fill color",
        description = "Fills one contiguous canvas region", execution = ExecutionMode.ROOM,
        mailboxCapacity = 256, requestsPerSecond = 1, burst = 1)
public final class FillCommand extends AbstractDrawCommand {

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

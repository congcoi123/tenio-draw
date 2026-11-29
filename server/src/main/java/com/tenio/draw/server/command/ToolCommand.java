package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.Autowired;
import com.tenio.core.bootstrap.annotation.ClientCommand;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.CanvasCommandService;
import com.tenio.draw.shared.protocol.OpCode;

/**
 * Updates the room participant tool.
 */
@ClientCommand(value = OpCode.TOOL_UPDATE, name = "Select tool",
        description = "Updates the room participant tool", execution = ExecutionMode.ROOM,
        mailboxCapacity = 256, requestsPerSecond = 10, burst = 20)
public final class ToolCommand extends AbstractDrawCommand {

    @Autowired
    private CanvasCommandService service;

    @Override
    protected boolean requiresCurrentRoom() {
        return true;
    }

    @Override
    protected void handle(Player player, ZeroMap message) {
        service.handleToolUpdate(player, message);
    }
}

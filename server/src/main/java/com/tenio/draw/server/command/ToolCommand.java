package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.CanvasCommandService;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.spring.boot.annotation.ClientCommand;

/**
 * Updates the room participant tool.
 */
@ClientCommand(value = OpCode.TOOL_UPDATE, name = "Select tool",
        description = "Updates the room participant tool", execution = ExecutionMode.ROOM,
        mailboxCapacity = 256, requestsPerSecond = 10, burst = 20)
public final class ToolCommand extends AbstractDrawCommand {

    private final CanvasCommandService service;

    /**
     * Creates this component with its application dependencies.
     *
     * @param service the command service
     */
    public ToolCommand(CanvasCommandService service) {
        this.service = service;
    }

    @Override
    protected boolean requiresCurrentRoom() {
        return true;
    }

    @Override
    protected void handle(Player player, ZeroMap message) {
        service.handleToolUpdate(player, message);
    }
}

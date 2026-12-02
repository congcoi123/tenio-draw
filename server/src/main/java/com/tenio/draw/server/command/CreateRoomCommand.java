package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.RoomCommandService;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.spring.boot.annotation.ClientCommand;

/**
 * Creates and joins a drawing room.
 */
@ClientCommand(value = OpCode.ROOM_CREATE_REQ, name = "Create room",
        description = "Creates and joins a drawing room", execution = ExecutionMode.SESSION,
        mailboxCapacity = 256, requestsPerSecond = 1, burst = 2)
public final class CreateRoomCommand extends AbstractDrawCommand {

    private final RoomCommandService service;

    /**
     * Creates this component with its application dependencies.
     *
     * @param service the command service
     */
    public CreateRoomCommand(RoomCommandService service) {
        this.service = service;
    }

    @Override
    protected void handle(Player player, ZeroMap message) {
        service.handleRoomCreate(player, message);
    }
}

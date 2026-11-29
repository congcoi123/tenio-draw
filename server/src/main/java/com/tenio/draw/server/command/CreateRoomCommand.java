package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.Autowired;
import com.tenio.core.bootstrap.annotation.ClientCommand;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.RoomCommandService;
import com.tenio.draw.shared.protocol.OpCode;

/**
 * Creates and joins a drawing room.
 */
@ClientCommand(value = OpCode.ROOM_CREATE_REQ, name = "Create room",
        description = "Creates and joins a drawing room", execution = ExecutionMode.SESSION,
        mailboxCapacity = 256, requestsPerSecond = 1, burst = 2)
public final class CreateRoomCommand extends AbstractDrawCommand {

    @Autowired
    private RoomCommandService service;

    @Override
    protected void handle(Player player, ZeroMap message) {
        service.handleRoomCreate(player, message);
    }
}

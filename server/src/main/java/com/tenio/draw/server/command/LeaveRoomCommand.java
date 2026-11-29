package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.Autowired;
import com.tenio.core.bootstrap.annotation.ClientCommand;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.RoomCommandService;
import com.tenio.draw.shared.protocol.OpCode;

/**
 * Leaves the current drawing room.
 */
@ClientCommand(value = OpCode.ROOM_LEAVE_REQ, name = "Leave room",
        description = "Leaves the current drawing room", execution = ExecutionMode.SESSION,
        mailboxCapacity = 256, requestsPerSecond = 2, burst = 2)
public final class LeaveRoomCommand extends AbstractDrawCommand {

    @Autowired
    private RoomCommandService service;

    @Override
    protected void handle(Player player, ZeroMap message) {
        service.handleRoomLeave(player);
    }
}

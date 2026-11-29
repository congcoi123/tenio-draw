package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.Autowired;
import com.tenio.core.bootstrap.annotation.ClientCommand;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.RoomCommandService;
import com.tenio.draw.shared.protocol.OpCode;

/**
 * Lists drawing rooms.
 */
@ClientCommand(value = OpCode.ROOM_LIST_REQ, name = "List rooms",
        description = "Lists drawing rooms", execution = ExecutionMode.SESSION,
        mailboxCapacity = 256, requestsPerSecond = 2, burst = 4)
public final class RoomListCommand extends AbstractDrawCommand {

    @Autowired
    private RoomCommandService service;

    @Override
    protected void handle(Player player, ZeroMap message) {
        service.handleRoomList(player);
    }
}

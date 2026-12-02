package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.RoomCommandService;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.spring.boot.annotation.ClientCommand;

/**
 * Lists drawing rooms.
 */
@ClientCommand(value = OpCode.ROOM_LIST_REQ, name = "List rooms",
        description = "Lists drawing rooms", execution = ExecutionMode.SESSION,
        mailboxCapacity = 256, requestsPerSecond = 2, burst = 4)
public final class RoomListCommand extends AbstractDrawCommand {

    private final RoomCommandService service;

    /**
     * Creates this component with its application dependencies.
     *
     * @param service the command service
     */
    public RoomListCommand(RoomCommandService service) {
        this.service = service;
    }

    @Override
    protected void handle(Player player, ZeroMap message) {
        service.handleRoomList(player);
    }
}

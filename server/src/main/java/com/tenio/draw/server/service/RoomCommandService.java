package com.tenio.draw.server.service;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.entity.Player;
import com.tenio.core.entity.define.mode.PlayerLeaveRoomMode;
import com.tenio.core.handler.AbstractHandler;
import com.tenio.draw.server.domain.DrawingRoom;
import com.tenio.draw.server.security.InputValidator;
import com.tenio.draw.shared.protocol.ErrorCode;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import com.tenio.spring.boot.annotation.Component;

import java.util.Optional;

/**
 * Room discovery and membership operations invoked by session commands.
 */
@Component
public final class RoomCommandService extends AbstractHandler {

    private final DrawServerContext context;

    /**
     * Creates this component with its application dependencies.
     *
     * @param context the drawing server context
     */
    public RoomCommandService(DrawServerContext context) {
        this.context = context;
    }

    /**
     * Sends a snapshot of available rooms.
     *
     * @param player authenticated command sender
     */
    public void handleRoomList(Player player) {
        ZeroMap res = ProtocolMapper.toRoomListResponse(context.getRoomSummaries());
        response().setContent(res).setRecipientPlayer(player).write();
    }

    /**
     * Validates a room name and password, creates the room, and joins its owner.
     *
     * @param player  authenticated command sender
     * @param message decoded application command payload
     */
    public void handleRoomCreate(Player player, ZeroMap message) {
        String roomName = InputValidator.sanitizeRoomName(message.getString(ProtocolKeys.ROOM_NAME));
        if (roomName == null) {
            sendJoinFailure(player, ErrorCode.INVALID_ROOM_NAME, "Room name must be 2-40 characters");
            return;
        }
        String password = message.getString(ProtocolKeys.PASSWORD);
        if (!InputValidator.isValidOptionalPassword(password)) {
            sendJoinFailure(player, ErrorCode.INVALID_PASSWORD, "Password exceeds maximum length");
            return;
        }
        int maxPlayers = InputValidator.clampRoomCapacity(
                message.containsKey(ProtocolKeys.MAX_PLAYERS) ? message.getInteger(ProtocolKeys.MAX_PLAYERS) : 12);

        if (player.isInRoom()) {
            api().leaveRoom(player, PlayerLeaveRoomMode.CHANGE_ROOM);
        }

        Optional<DrawingRoom> created = context.createRoom(api(), roomName, password, maxPlayers, player);
        if (created.isEmpty()) {
            sendJoinFailure(player, ErrorCode.DUPLICATE_ROOM_NAME, "Room name already exists");
            return;
        }

        api().joinRoom(player, created.get(), password);
    }

    /**
     * Validates the target room and joins the authenticated participant.
     *
     * @param player  authenticated command sender
     * @param message decoded application command payload
     */
    public void handleRoomJoin(Player player, ZeroMap message) {
        if (!message.containsKey(ProtocolKeys.ROOM_ID)) {
            sendJoinFailure(player, ErrorCode.ROOM_NOT_FOUND, "Missing roomId");
            return;
        }
        long roomId = message.getLong(ProtocolKeys.ROOM_ID);
        String password = message.getString(ProtocolKeys.PASSWORD);

        Optional<DrawingRoom> roomOpt = context.getRoomById(roomId);
        if (roomOpt.isEmpty()) {
            sendJoinFailure(player, ErrorCode.ROOM_NOT_FOUND, "Room does not exist");
            return;
        }

        if (player.isInRoom()) {
            api().leaveRoom(player, PlayerLeaveRoomMode.CHANGE_ROOM);
        }
        api().joinRoom(player, roomOpt.get(), password);
    }

    /**
     * Removes the participant from their current room.
     *
     * @param player authenticated command sender
     */
    public void handleRoomLeave(Player player) {
        if (player.isInRoom()) {
            api().leaveRoom(player, PlayerLeaveRoomMode.LOG_OUT);
        }
    }

    private void sendJoinFailure(Player player, String errCode, String msg) {
        if (isInfoEnabled()) {
            info("ROOM REQUEST REJECTED", buildgen("player=", player.getIdentity(), " reason=", errCode));
        }
        ZeroMap fail = map()
                .putByte(ProtocolKeys.OP, OpCode.ROOM_JOIN_RES)
                .putBoolean(ProtocolKeys.OK, false)
                .putString(ProtocolKeys.ERR, errCode)
                .putString(ProtocolKeys.MSG, msg);
        response().setContent(fail).setRecipientPlayer(player).write();
    }
}

package com.tenio.draw.server.handler;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.entity.Player;
import com.tenio.core.entity.Room;
import com.tenio.core.entity.define.mode.PlayerLeaveRoomMode;
import com.tenio.core.entity.define.result.PlayerJoinedRoomResult;
import com.tenio.core.entity.define.result.PlayerLeftRoomResult;
import com.tenio.core.handler.AbstractHandler;
import com.tenio.core.handler.event.EventPlayerAfterLeftRoom;
import com.tenio.core.handler.event.EventPlayerJoinedRoomResult;
import com.tenio.draw.server.domain.DrawingRoom;
import com.tenio.draw.server.service.DrawServerContext;
import com.tenio.draw.server.service.ProtocolMapper;
import com.tenio.draw.server.service.SnapshotSender;
import com.tenio.draw.shared.protocol.ErrorCode;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import com.tenio.spring.boot.annotation.EventHandler;

import java.util.List;

/**
 * Handles room join/leave outcomes, user presence synchronization, initial canvas snapshot
 * delivery, and empty-room snapshot persistence.
 */
@EventHandler
public final class RoomEventHandler extends AbstractHandler
        implements EventPlayerJoinedRoomResult<Player, Room>,
        EventPlayerAfterLeftRoom<Player, Room> {

    private final DrawServerContext context;
    private final SnapshotSender snapshotSender;

    /**
     * Creates this component with its application dependencies.
     *
     * @param context the drawing server context
     * @param snapshotSender the canvas snapshot sender
     */
    public RoomEventHandler(DrawServerContext context, SnapshotSender snapshotSender) {
        this.context = context;
        this.snapshotSender = snapshotSender;
    }

    @Override
    public void onPlayerJoinedRoomResult(Player player, Room room, PlayerJoinedRoomResult result) {
        if (result != PlayerJoinedRoomResult.SUCCESS) {
            if (isInfoEnabled()) {
                info("ROOM JOIN REJECTED", buildgen("player=", player.getIdentity(),
                        " room=", room == null ? null : room.getId(), " reason=", result));
            }
            String errCode = switch (result) {
                case INVALID_CREDENTIALS -> ErrorCode.INVALID_PASSWORD;
                case ROOM_IS_FULL -> ErrorCode.ROOM_FULL;
                default -> ErrorCode.ROOM_NOT_FOUND;
            };
            ZeroMap fail = map()
                    .putByte(ProtocolKeys.OP, OpCode.ROOM_JOIN_RES)
                    .putBoolean(ProtocolKeys.OK, false)
                    .putString(ProtocolKeys.ERR, errCode)
                    .putString(ProtocolKeys.MSG, result.name());
            response().setContent(fail).setRecipientPlayer(player).write();
            return;
        }

        if (!(room instanceof DrawingRoom drawingRoom)) {
            return;
        }

        if (isInfoEnabled()) {
            info("ROOM JOIN", buildgen("player=", player.getIdentity(), " room=", drawingRoom.getId(),
                    " players=", drawingRoom.getSnapshotPlayerCount()));
        }
        ZeroMap joinRes = map()
                .putByte(ProtocolKeys.OP, OpCode.ROOM_JOIN_RES)
                .putBoolean(ProtocolKeys.OK, true)
                .putLong(ProtocolKeys.ROOM_ID, drawingRoom.getId())
                .putString(ProtocolKeys.ROOM_NAME, drawingRoom.getName())
                .putLong(ProtocolKeys.SEQ, drawingRoom.getCanvasState().getCurrentSeq())
                .putZeroArray(ProtocolKeys.USERS, ProtocolMapper.toUsersArray(drawingRoom.getUserPresences()));
        if (drawingRoom.getOwnerIdentity() != null) {
            joinRes.putString(ProtocolKeys.OWNER, drawingRoom.getOwnerIdentity());
        }
        response().setContent(joinRes).setRecipientPlayer(player).write();

        // Broadcast updated user list to everyone in the room.
        ZeroMap usersSync = ProtocolMapper.toUsersSync(drawingRoom.getId(), drawingRoom.getOwnerIdentity(),
                drawingRoom.getUserPresences());
        response().setContent(usersSync).setRecipientPlayers(drawingRoom.getSnapshotPlayersList()).write();

        // Stream authoritative canvas snapshot to the newly joined user.
        snapshotSender.sendSnapshot(player, drawingRoom);
    }

    @Override
    public void onPlayerAfterLeftRoom(Player player, Room room, PlayerLeaveRoomMode mode, PlayerLeftRoomResult result) {
        if (result != PlayerLeftRoomResult.SUCCESS || !(room instanceof DrawingRoom drawingRoom)) {
            return;
        }

        List<Player> remaining = drawingRoom.getSnapshotPlayersList();
        if (isInfoEnabled()) {
            info("ROOM LEAVE", buildgen("player=", player.getIdentity(), " room=", drawingRoom.getId(),
                    " mode=", mode, " remaining=", remaining.size()));
        }
        if (!remaining.isEmpty()) {
            ZeroMap usersSync = ProtocolMapper.toUsersSync(
                    drawingRoom.getId(), drawingRoom.getOwnerIdentity(), drawingRoom.getUserPresences());
            response().setContent(usersSync).setRecipientPlayers(remaining).write();
        } else if (context.getPersistenceWorker() != null) {
            // Room is now empty: asynchronously flush its final canvas state and owner metadata to H2.
            context.getPersistenceWorker().flushRoomAsync(drawingRoom);
            context.getPersistenceWorker().saveRoomAsync(drawingRoom);
        }
    }
}

package com.tenio.draw.server.service;

import com.tenio.common.data.DataUtility;
import com.tenio.common.data.zero.ZeroArray;
import com.tenio.common.data.zero.ZeroMap;
import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.RoomSummary;
import com.tenio.draw.shared.model.UserPresence;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;

import java.util.List;

/**
 * Converts shared domain models into TenIO {@link ZeroMap} / {@link ZeroArray} wire payloads.
 */
public final class ProtocolMapper {

    private ProtocolMapper() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static ZeroMap toRoomListResponse(List<RoomSummary> rooms) {
        ZeroArray array = DataUtility.newZeroArray();
        for (RoomSummary summary : rooms) {
            array.addZeroMap(DataUtility.newZeroMap()
                    .putLong(ProtocolKeys.ROOM_ID, summary.id())
                    .putString(ProtocolKeys.ROOM_NAME, summary.name())
                    .putInteger(ProtocolKeys.PLAYER_COUNT, summary.playerCount())
                    .putInteger(ProtocolKeys.MAX_PLAYERS, summary.maxPlayers())
                    .putBoolean(ProtocolKeys.PASSWORD, summary.passwordProtected()));
        }
        return DataUtility.newZeroMap()
                .putByte(ProtocolKeys.OP, OpCode.ROOM_LIST_RES)
                .putZeroArray(ProtocolKeys.ROOMS, array);
    }

    public static ZeroArray toUsersArray(List<UserPresence> users) {
        ZeroArray array = DataUtility.newZeroArray();
        for (UserPresence user : users) {
            array.addZeroMap(DataUtility.newZeroMap()
                    .putString(ProtocolKeys.NAME, user.name())
                    .putByte(ProtocolKeys.TOOL, user.tool().code())
                    .putInteger(ProtocolKeys.COLOR, user.colorIndex())
                    .putInteger(ProtocolKeys.BRUSH_SIZE, user.brushSize())
                    .putBoolean(ProtocolKeys.ONLINE, user.online()));
        }
        return array;
    }

    public static ZeroMap toUsersSync(long roomId, String ownerName, List<UserPresence> users) {
        ZeroMap map = DataUtility.newZeroMap()
                .putByte(ProtocolKeys.OP, OpCode.ROOM_USERS_SYNC)
                .putLong(ProtocolKeys.ROOM_ID, roomId)
                .putZeroArray(ProtocolKeys.USERS, toUsersArray(users));
        if (ownerName != null) {
            map.putString(ProtocolKeys.OWNER, ownerName);
        }
        return map;
    }

    public static ZeroMap toDrawingOpMap(byte opCode, long roomId, DrawingOp op) {
        return DataUtility.newZeroMap()
                .putByte(ProtocolKeys.OP, opCode)
                .putLong(ProtocolKeys.ROOM_ID, roomId)
                .putLong(ProtocolKeys.SEQ, op.seq())
                .putLong(ProtocolKeys.CLIENT_OP_ID, op.clientOpId())
                .putString(ProtocolKeys.NAME, op.author())
                .putByte(ProtocolKeys.OP_TYPE, op.opType().code())
                .putInteger(ProtocolKeys.X0, op.x0())
                .putInteger(ProtocolKeys.Y0, op.y0())
                .putInteger(ProtocolKeys.X1, op.x1())
                .putInteger(ProtocolKeys.Y1, op.y1())
                .putInteger(ProtocolKeys.COLOR, op.colorIndex())
                .putInteger(ProtocolKeys.BRUSH_SIZE, op.brushSize());
    }

    public static ZeroMap toError(String errorCode, String message) {
        return DataUtility.newZeroMap()
                .putByte(ProtocolKeys.OP, OpCode.ERROR)
                .putString(ProtocolKeys.ERR, errorCode)
                .putString(ProtocolKeys.MSG, message == null ? "" : message);
    }
}

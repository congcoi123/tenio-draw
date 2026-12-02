package com.tenio.draw.server.service;

import com.tenio.common.data.zero.ZeroArray;
import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.entity.Player;
import com.tenio.core.entity.Room;
import com.tenio.core.handler.AbstractHandler;
import com.tenio.draw.server.domain.DrawingRoom;
import com.tenio.draw.server.domain.RoomCanvasState;
import com.tenio.draw.server.security.InputValidator;
import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.DrawingTool;
import com.tenio.draw.shared.model.OpType;
import com.tenio.draw.shared.protocol.ErrorCode;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import com.tenio.spring.boot.annotation.Component;

import java.util.List;
import java.util.Optional;

/**
 * Validates canvas commands and publishes their authoritative room-ordered results.
 */
@Component
public final class CanvasCommandService extends AbstractHandler {

    private static final int MAX_SYNC_OPERATIONS = 64;

    private final DrawServerContext context;
    private final SnapshotSender snapshotSender;

    /**
     * Creates this component with its application dependencies.
     *
     * @param context the drawing server context
     * @param snapshotSender the canvas snapshot sender
     */
    public CanvasCommandService(DrawServerContext context, SnapshotSender snapshotSender) {
        this.context = context;
        this.snapshotSender = snapshotSender;
    }

    /**
     * Validates and broadcasts the participant tool selection on its room lane.
     *
     * @param player  authenticated command sender
     * @param message decoded application command payload
     */
    public void handleToolUpdate(Player player, ZeroMap message) {
        DrawingRoom room = requirePlayerRoom(player);
        if (room == null) {
            return;
        }
        DrawingTool tool = DrawingTool.fromCode(message.getByte(ProtocolKeys.TOOL));
        int color = message.getInteger(ProtocolKeys.COLOR);
        int brushSize = message.getInteger(ProtocolKeys.BRUSH_SIZE);
        if (tool == null || !InputValidator.isValidColorIndex(color)
                || !InputValidator.isValidBrushSize(brushSize)) {
            sendError(player, ErrorCode.INVALID_PAYLOAD, "Invalid tool selection");
            return;
        }

        room.updatePlayerTool(player.getIdentity(), tool, color, brushSize);

        ZeroMap broadcast = map()
                .putByte(ProtocolKeys.OP, OpCode.TOOL_UPDATE)
                .putLong(ProtocolKeys.ROOM_ID, room.getId())
                .putString(ProtocolKeys.NAME, player.getIdentity())
                .putByte(ProtocolKeys.TOOL, tool.code())
                .putInteger(ProtocolKeys.COLOR, color)
                .putInteger(ProtocolKeys.BRUSH_SIZE, brushSize);
        response().setContent(broadcast).setRecipientPlayers(room.getSnapshotPlayersList()).write();
    }

    /**
     * Validates command intent, commits one room operation, and publishes its sequence.
     *
     * @param player  authenticated command sender
     * @param message decoded application command payload
     */
    public void handleDrawOp(Player player, ZeroMap message) {
        DrawingRoom room = requirePlayerRoom(player);
        if (room == null) {
            return;
        }

        OpType opType = OpType.fromCode(message.getByte(ProtocolKeys.OP_TYPE));
        byte command = ((Number) message.getZeroElement(ProtocolKeys.OP).getData()).byteValue();
        boolean permitted = (command == OpCode.DRAW_OP_REQ
                && (opType == OpType.STROKE_SEGMENT || opType == OpType.ERASE_SEGMENT))
                || (command == OpCode.FLOOD_FILL_REQ && opType == OpType.FLOOD_FILL)
                || (command == OpCode.CLEAR_CANVAS_REQ && opType == OpType.CLEAR_CANVAS);
        if (!permitted) {
            sendError(player, ErrorCode.INVALID_PAYLOAD, "Unknown drawing operation type");
            return;
        }

        long clientOpId = message.containsKey(ProtocolKeys.CLIENT_OP_ID)
                ? message.getLong(ProtocolKeys.CLIENT_OP_ID) : 0L;

        if (opType == OpType.CLEAR_CANVAS) {
            handleClearCanvas(player, room, clientOpId);
            return;
        }

        int x0 = message.getInteger(ProtocolKeys.X0);
        int y0 = message.getInteger(ProtocolKeys.Y0);
        int x1 = message.containsKey(ProtocolKeys.X1) ? message.getInteger(ProtocolKeys.X1) : x0;
        int y1 = message.containsKey(ProtocolKeys.Y1) ? message.getInteger(ProtocolKeys.Y1) : y0;
        int color = message.getInteger(ProtocolKeys.COLOR);
        int brushSize = message.containsKey(ProtocolKeys.BRUSH_SIZE) ? message.getInteger(ProtocolKeys.BRUSH_SIZE) : 1;

        if (!InputValidator.isValidCoordinate(x0, y0)
                || !InputValidator.isValidCoordinate(x1, y1)
                || !InputValidator.isValidColorIndex(color)
                || !InputValidator.isValidBrushSize(brushSize)) {
            sendError(player, ErrorCode.INVALID_PAYLOAD, "Drawing parameters out of bounds");
            return;
        }

        if (opType == OpType.FLOOD_FILL && !room.getCanvasState().allowBulkOperation()) {
            sendError(player, ErrorCode.RATE_LIMITED, "Please wait before another fill or clear");
            return;
        }

        DrawingOp incoming = new DrawingOp(0L, clientOpId, player.getIdentity(), opType, x0, y0, x1, y1, color,
                brushSize);
        Optional<DrawingOp> committedOpt = room.getCanvasState().applyOperation(incoming);
        if (committedOpt.isEmpty()) {
            return; // Duplicate clientOpId ignored safely
        }

        ZeroMap broadcast = ProtocolMapper.toDrawingOpMap(OpCode.DRAW_OP_BROADCAST, room.getId(), committedOpt.get());
        List<Player> recipients = room.getSnapshotPlayersList();

        // Desktop receives high-frequency drawing updates over UDP; Web receives via WebSocket.
        if (opType == OpType.FLOOD_FILL) {
            if (isInfoEnabled()) {
                info("CANVAS FILL", buildgen("player=", player.getIdentity(), " room=", room.getId(),
                        " seq=", committedOpt.get().seq(), " color=", color, " x=", x0, " y=", y0));
            }
            response().setContent(broadcast).setRecipientPlayers(recipients).write();
        } else {
            response().setContent(broadcast).setRecipientPlayers(recipients).prioritizedUdp().write();
        }
    }

    private void handleClearCanvas(Player player, DrawingRoom room, long clientOpId) {
        if (!player.getIdentity().equals(room.getOwnerIdentity())) {
            sendError(player, ErrorCode.UNAUTHORIZED, "Only the room owner can clear the canvas");
            return;
        }
        if (!room.getCanvasState().allowBulkOperation()) {
            sendError(player, ErrorCode.RATE_LIMITED, "Please wait before clearing again");
            return;
        }

        DrawingOp clearOp = new DrawingOp(0L, clientOpId, player.getIdentity(), OpType.CLEAR_CANVAS, 0, 0, 0, 0, 0, 1);
        Optional<DrawingOp> committedOpt = room.getCanvasState().applyOperation(clearOp);
        if (committedOpt.isEmpty()) {
            return;
        }

        if (isInfoEnabled()) {
            info("CANVAS CLEAR", buildgen("player=", player.getIdentity(), " room=", room.getId(),
                    " seq=", committedOpt.get().seq()));
        }

        // Clear canvas is a critical state transition: always send reliably over TCP / WebSocket.
        ZeroMap broadcast = ProtocolMapper.toDrawingOpMap(OpCode.CLEAR_CANVAS_BROADCAST, room.getId(),
                committedOpt.get());
        response().setContent(broadcast).setRecipientPlayers(room.getSnapshotPlayersList()).write();

        if (context.getPersistenceWorker() != null) {
            context.getPersistenceWorker().flushRoomAsync(room);
        }
    }

    /**
     * Sends bounded deltas or a checked snapshot and acknowledges prior client intent.
     *
     * @param player  authenticated command sender
     * @param message decoded application command payload
     */
    public void handleOpSync(Player player, ZeroMap message) {
        DrawingRoom room = requirePlayerRoom(player);
        if (room == null) {
            return;
        }
        long fromSeq = message.getLong(ProtocolKeys.FROM_SEQ);
        long acknowledged = message.containsKey(ProtocolKeys.CLIENT_OP_ID)
                ? message.getLong(ProtocolKeys.CLIENT_OP_ID) : 0L;
        RoomCanvasState.DeltaResult delta = room.getCanvasState().getOperationsSince(fromSeq);
        if (delta.requiresSnapshot() || delta.ops().size() > MAX_SYNC_OPERATIONS) {
            snapshotSender.sendSnapshot(player, room, acknowledged);
            return;
        }

        ZeroArray opsArray = array();
        for (DrawingOp op : delta.ops()) {
            opsArray.addZeroMap(ProtocolMapper.toDrawingOpMap(OpCode.DRAW_OP_BROADCAST, room.getId(), op));
        }
        ZeroMap batch = map()
                .putByte(ProtocolKeys.OP, OpCode.OP_SYNC_BATCH)
                .putLong(ProtocolKeys.ROOM_ID, room.getId())
                .putLong(ProtocolKeys.SEQ, delta.currentSeq())
                .putLong(ProtocolKeys.ACK_CLIENT_OP_ID, acknowledged)
                .putZeroArray(ProtocolKeys.OPS, opsArray);
        response().setContent(batch).setRecipientPlayer(player).write();
    }

    private DrawingRoom requirePlayerRoom(Player player) {
        Optional<Room> roomOpt = player.getCurrentRoom();
        if (roomOpt.isEmpty() || !(roomOpt.get() instanceof DrawingRoom drawingRoom)) {
            sendError(player, ErrorCode.NOT_IN_ROOM, "You must join a room first");
            return null;
        }
        return drawingRoom;
    }

    private void sendError(Player player, String errCode, String msg) {
        response().setContent(ProtocolMapper.toError(errCode, msg)).setRecipientPlayer(player).write();
    }
}

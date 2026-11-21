package com.tenio.draw.server.handler;

import com.tenio.common.data.zero.ZeroArray;
import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.Autowired;
import com.tenio.core.bootstrap.annotation.EventHandler;
import com.tenio.core.entity.Player;
import com.tenio.core.entity.Room;
import com.tenio.core.entity.define.mode.PlayerLeaveRoomMode;
import com.tenio.core.handler.AbstractHandler;
import com.tenio.core.handler.event.EventReceivedMessageFromPlayer;
import com.tenio.draw.server.domain.DrawingRoom;
import com.tenio.draw.server.domain.RoomCanvasState;
import com.tenio.draw.server.security.InputValidator;
import com.tenio.draw.server.service.DrawServerContext;
import com.tenio.draw.server.service.ProtocolMapper;
import com.tenio.draw.server.service.SnapshotSender;
import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.DrawingTool;
import com.tenio.draw.shared.model.OpType;
import com.tenio.draw.shared.protocol.ErrorCode;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import java.util.List;
import java.util.Optional;

/**
 * Central authenticated player message dispatcher.
 *
 * <p>Executes on each player's TenIO virtual session thread. Enforces room membership,
 * payload validation, and rate limiting before touching any per-room state.
 */
@EventHandler
public final class PlayerMessageHandler extends AbstractHandler
    implements EventReceivedMessageFromPlayer<Player, ZeroMap> {

  @Autowired
  private DrawServerContext context;

  @Autowired
  private SnapshotSender snapshotSender;

  @Override
  public void onReceivedMessageFromPlayer(Player player, ZeroMap message) {
    if (message == null || !message.containsKey(ProtocolKeys.OP)) {
      return;
    }

    byte op = message.getByte(ProtocolKeys.OP);
    try {
      switch (op) {
        case OpCode.HEARTBEAT -> handleHeartbeat(player, message);
        case OpCode.ROOM_LIST_REQ -> handleRoomList(player);
        case OpCode.ROOM_CREATE_REQ -> handleRoomCreate(player, message);
        case OpCode.ROOM_JOIN_REQ -> handleRoomJoin(player, message);
        case OpCode.ROOM_LEAVE_REQ -> handleRoomLeave(player);
        case OpCode.TOOL_UPDATE -> handleToolUpdate(player, message);
        case OpCode.DRAW_OP_REQ -> handleDrawOp(player, message);
        case OpCode.OP_SYNC_REQ -> handleOpSync(player, message);
        default -> sendError(player, ErrorCode.INVALID_PAYLOAD, "Unknown opcode: " + op);
      }
    } catch (RuntimeException exception) {
      error(exception, "Malformed message from player ", player.getIdentity(), " op=", op);
      sendError(player, ErrorCode.INVALID_PAYLOAD, "Invalid message payload");
    }
  }

  private void handleHeartbeat(Player player, ZeroMap message) {
    long ts = message.containsKey(ProtocolKeys.TIMESTAMP)
        ? message.getLong(ProtocolKeys.TIMESTAMP) : System.currentTimeMillis();
    ZeroMap pong = map()
        .putByte(ProtocolKeys.OP, OpCode.HEARTBEAT)
        .putLong(ProtocolKeys.TIMESTAMP, ts);
    response().setContent(pong).setRecipientPlayer(player).write();
  }

  private void handleRoomList(Player player) {
    ZeroMap res = ProtocolMapper.toRoomListResponse(context.getRoomSummaries());
    response().setContent(res).setRecipientPlayer(player).write();
  }

  private void handleRoomCreate(Player player, ZeroMap message) {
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

  private void handleRoomJoin(Player player, ZeroMap message) {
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

  private void handleRoomLeave(Player player) {
    if (player.isInRoom()) {
      api().leaveRoom(player, PlayerLeaveRoomMode.LOG_OUT);
    }
  }

  private void handleToolUpdate(Player player, ZeroMap message) {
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

  private void handleDrawOp(Player player, ZeroMap message) {
    DrawingRoom room = requirePlayerRoom(player);
    if (room == null) {
      return;
    }

    OpType opType = OpType.fromCode(message.getByte(ProtocolKeys.OP_TYPE));
    if (opType == null) {
      sendError(player, ErrorCode.INVALID_PAYLOAD, "Unknown drawing operation type");
      return;
    }

    long clientOpId = message.containsKey(ProtocolKeys.CLIENT_OP_ID)
        ? message.getLong(ProtocolKeys.CLIENT_OP_ID) : 0L;

    if (opType == OpType.CLEAR_CANVAS) {
      handleClearCanvas(player, room, clientOpId);
      return;
    }

    if (opType == OpType.FLOOD_FILL) {
      if (!context.getRateLimiter().allowFill(player.getIdentity())) {
        sendError(player, ErrorCode.RATE_LIMITED, "Flood fill rate limit exceeded");
        return;
      }
    } else if (!context.getRateLimiter().allowDraw(player.getIdentity())) {
      return; // Silently drop excessive high-frequency stroke bursts
    }

    int x0 = message.getInteger(ProtocolKeys.X0);
    int y0 = message.getInteger(ProtocolKeys.Y0);
    int x1 = message.containsKey(ProtocolKeys.X1) ? message.getInteger(ProtocolKeys.X1) : x0;
    int y1 = message.containsKey(ProtocolKeys.Y1) ? message.getInteger(ProtocolKeys.Y1) : y0;
    int color = message.getInteger(ProtocolKeys.COLOR);
    int brushSize = message.containsKey(ProtocolKeys.BRUSH_SIZE)
        ? message.getInteger(ProtocolKeys.BRUSH_SIZE) : 1;

    if (!InputValidator.isValidCoordinate(x0, y0)
        || !InputValidator.isValidCoordinate(x1, y1)
        || !InputValidator.isValidColorIndex(color)
        || !InputValidator.isValidBrushSize(brushSize)) {
      sendError(player, ErrorCode.INVALID_PAYLOAD, "Drawing parameters out of bounds");
      return;
    }

    DrawingOp incoming = new DrawingOp(
        0L, clientOpId, player.getIdentity(), opType, x0, y0, x1, y1, color, brushSize);
    Optional<DrawingOp> committedOpt = room.getCanvasState().applyOperation(incoming);
    if (committedOpt.isEmpty()) {
      return; // Duplicate clientOpId ignored safely
    }

    ZeroMap broadcast = ProtocolMapper.toDrawingOpMap(
        OpCode.DRAW_OP_BROADCAST, room.getId(), committedOpt.get());
    List<Player> recipients = room.getSnapshotPlayersList();

    // Desktop receives high-frequency drawing updates over UDP; Web receives via WebSocket.
    response().setContent(broadcast).setRecipientPlayers(recipients).prioritizedUdp().write();
  }

  private void handleClearCanvas(Player player, DrawingRoom room, long clientOpId) {
    if (!player.getIdentity().equals(room.getOwnerIdentity())) {
      sendError(player, ErrorCode.UNAUTHORIZED, "Only the room owner can clear the canvas");
      return;
    }
    if (!context.getRateLimiter().allowClear(player.getIdentity())) {
      sendError(player, ErrorCode.RATE_LIMITED, "Please wait before clearing again");
      return;
    }

    DrawingOp clearOp = new DrawingOp(
        0L, clientOpId, player.getIdentity(), OpType.CLEAR_CANVAS, 0, 0, 0, 0, 0, 1);
    Optional<DrawingOp> committedOpt = room.getCanvasState().applyOperation(clearOp);
    if (committedOpt.isEmpty()) {
      return;
    }

    // Clear canvas is a critical state transition: always send reliably over TCP / WebSocket.
    ZeroMap broadcast = ProtocolMapper.toDrawingOpMap(
        OpCode.CLEAR_CANVAS_BROADCAST, room.getId(), committedOpt.get());
    response().setContent(broadcast).setRecipientPlayers(room.getSnapshotPlayersList()).write();

    if (context.getPersistenceWorker() != null) {
      context.getPersistenceWorker().flushRoomAsync(room);
    }
  }

  private void handleOpSync(Player player, ZeroMap message) {
    DrawingRoom room = requirePlayerRoom(player);
    if (room == null) {
      return;
    }
    long fromSeq = message.getLong(ProtocolKeys.FROM_SEQ);
    RoomCanvasState.DeltaResult delta = room.getCanvasState().getOperationsSince(fromSeq);
    if (delta.requiresSnapshot()) {
      snapshotSender.sendSnapshot(player, room);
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

  private void sendJoinFailure(Player player, String errCode, String msg) {
    ZeroMap fail = map()
        .putByte(ProtocolKeys.OP, OpCode.ROOM_JOIN_RES)
        .putBoolean(ProtocolKeys.OK, false)
        .putString(ProtocolKeys.ERR, errCode)
        .putString(ProtocolKeys.MSG, msg);
    response().setContent(fail).setRecipientPlayer(player).write();
  }

  private void sendError(Player player, String errCode, String msg) {
    response().setContent(ProtocolMapper.toError(errCode, msg)).setRecipientPlayer(player).write();
  }
}

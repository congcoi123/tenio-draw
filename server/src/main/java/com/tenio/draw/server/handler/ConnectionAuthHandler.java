package com.tenio.draw.server.handler;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.entity.Player;
import com.tenio.core.entity.define.mode.PlayerDisconnectMode;
import com.tenio.core.entity.define.result.ConnectionEstablishedResult;
import com.tenio.core.exception.AddedDuplicatedPlayerException;
import com.tenio.core.handler.AbstractHandler;
import com.tenio.core.handler.event.EventConnectionEstablishedResult;
import com.tenio.core.handler.event.EventConnectionWillBeClosed;
import com.tenio.core.handler.event.EventDisconnectPlayer;
import com.tenio.core.handler.event.EventPlayerConnectionResumed;
import com.tenio.core.handler.event.EventPlayerConnectionRetry;
import com.tenio.core.handler.event.EventPlayerLogin;
import com.tenio.core.network.entity.session.Session;
import com.tenio.draw.server.domain.DrawingRoom;
import com.tenio.draw.server.security.InputValidator;
import com.tenio.draw.server.service.DrawServerContext;
import com.tenio.draw.server.service.ProtocolMapper;
import com.tenio.draw.server.service.SnapshotSender;
import com.tenio.draw.shared.protocol.ErrorCode;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import com.tenio.spring.boot.annotation.EventHandler;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;

/**
 * Handles display-name authentication, duplicate-name enforcement, token-verified automatic
 * reconnection, and disconnection cleanup.
 */
@EventHandler
public final class ConnectionAuthHandler extends AbstractHandler
        implements EventPlayerConnectionRetry<Player, ZeroMap>,
        EventConnectionEstablishedResult<ZeroMap>,
        EventPlayerLogin<Player>,
        EventPlayerConnectionResumed<Player>,
        EventConnectionWillBeClosed,
        EventDisconnectPlayer<Player> {

    private final DrawServerContext context;
    private final SnapshotSender snapshotSender;

    /**
     * Creates this component with its application dependencies.
     *
     * @param context the drawing server context
     * @param snapshotSender the canvas snapshot sender
     */
    public ConnectionAuthHandler(DrawServerContext context, SnapshotSender snapshotSender) {
        this.context = context;
        this.snapshotSender = snapshotSender;
    }

    @Override
    public Optional<Player> onPlayerConnectionRetry(Session session, ZeroMap message) {
        if (message == null || !message.containsKey(ProtocolKeys.OP)) {
            return Optional.empty();
        }
        if (message.getByte(ProtocolKeys.OP) != OpCode.RECONNECT_REQ) {
            return Optional.empty();
        }
        String displayName = InputValidator.sanitizeDisplayName(message.getString(ProtocolKeys.NAME));
        String providedToken = message.getString(ProtocolKeys.TOKEN);
        if (displayName == null || providedToken == null || providedToken.isEmpty()) {
            return Optional.empty();
        }

        Optional<Player> existingOpt = api().getPlayerByIdentity(displayName);
        if (existingOpt.isEmpty()) {
            return Optional.empty();
        }
        Player existing = existingOpt.get();
        Object expectedObj = existing.getProperty(DrawServerContext.PLAYER_PROP_RECONNECT_TOKEN);
        if (!(expectedObj instanceof String expectedToken)) {
            return Optional.empty();
        }
        if (!MessageDigest.isEqual(
                expectedToken.getBytes(StandardCharsets.UTF_8),
                providedToken.getBytes(StandardCharsets.UTF_8))
        ) {
            return Optional.empty();
        }
        if (isInfoEnabled()) {
            info("RECONNECT RETRY", buildgen("Matched player ", displayName, " on session ", session.getId()));
        }
        return Optional.of(existing);
    }

    @Override
    public void onConnectionEstablishedResult(Session session, ZeroMap message, ConnectionEstablishedResult result) {
        if (result != ConnectionEstablishedResult.SUCCESS) {
            sendLoginFailure(session, ErrorCode.SERVER_FULL, "Server has reached maximum capacity");
            return;
        }
        if (message == null || !message.containsKey(ProtocolKeys.OP)) {
            sendLoginFailure(session, ErrorCode.INVALID_PAYLOAD, "Missing login payload");
            return;
        }

        byte op = message.getByte(ProtocolKeys.OP);
        if (op == OpCode.RECONNECT_REQ) {
            // Reconnection token did not match an active retained player; reject cleanly so client
            // falls back to fresh login.
            sendLoginFailure(session, ErrorCode.INVALID_TOKEN, "Session expired; please log in again");
            return;
        }
        if (op != OpCode.LOGIN_REQ) {
            sendLoginFailure(session, ErrorCode.INVALID_PAYLOAD, "Expected LOGIN_REQ");
            return;
        }

        String displayName = InputValidator.sanitizeDisplayName(message.getString(ProtocolKeys.NAME));
        if (displayName == null) {
            sendLoginFailure(
                    session,
                    ErrorCode.INVALID_NAME,
                    "Display name must be 2-24 characters (letters, digits, spaces, _ or -)"
            );
            return;
        }

        try {
            api().login(displayName, session);
        } catch (AddedDuplicatedPlayerException exception) {
            sendLoginFailure(session, ErrorCode.DUPLICATE_NAME, "Display name is already in use");
        } catch (RuntimeException exception) {
            error(exception, "Failed to log in player ", displayName);
            sendLoginFailure(session, ErrorCode.INVALID_PAYLOAD, "Login failed");
        }
    }

    @Override
    public void onPlayerLogin(Player player) {
        String reconnectToken = context.getPasswordHasher().generateToken();
        String udpToken = context.getPasswordHasher().generateToken();
        player.setProperty(DrawServerContext.PLAYER_PROP_RECONNECT_TOKEN, reconnectToken);
        player.setProperty(DrawServerContext.PLAYER_PROP_UDP_TOKEN, udpToken);

        sendLoginSuccess(player, reconnectToken, udpToken);
        if (isInfoEnabled()) {
            info("PLAYER LOGIN", buildgen("player=", player.getIdentity(), " session=",
                    player.getSession().map(Session::getId).orElse(null)));
        }
    }

    @Override
    public void onPlayerConnectionResumed(Player player, Session session) {
        if (isInfoEnabled()) {
            info("RECONNECT RESUMED", buildgen("Resumed player ", player.getIdentity(), " on session ",
                    session.getId()));
        }
        // Rotate UDP auth token on reconnect; preserve reconnectToken for subsequent recoveries.
        String reconnectToken = (String) player.getProperty(DrawServerContext.PLAYER_PROP_RECONNECT_TOKEN);
        if (reconnectToken == null) {
            reconnectToken = context.getPasswordHasher().generateToken();
            player.setProperty(DrawServerContext.PLAYER_PROP_RECONNECT_TOKEN, reconnectToken);
        }
        String udpToken = context.getPasswordHasher().generateToken();
        player.setProperty(DrawServerContext.PLAYER_PROP_UDP_TOKEN, udpToken);

        sendLoginSuccess(player, reconnectToken, udpToken);

        // If the player was still in a room, restore room metadata, user presence, and authoritative canvas.
        player.getCurrentRoom().ifPresent(room -> {
            if (room instanceof DrawingRoom drawingRoom) {
                drawingRoom.setPlayerOnline(player.getIdentity(), true);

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

                ZeroMap sync = ProtocolMapper.toUsersSync(drawingRoom.getId(), drawingRoom.getOwnerIdentity(),
                        drawingRoom.getUserPresences());
                response().setContent(sync).setRecipientPlayers(drawingRoom.getSnapshotPlayersList()).write();

                snapshotSender.sendSnapshot(player, drawingRoom);
            }
        });
    }

    @Override
    public void onConnectionWillBeClosed(Session session, PlayerDisconnectMode mode) {
        String playerName = session.getName();
        if (playerName == null) {
            return;
        }
        if (isInfoEnabled()) {
            info("CONNECTION CLOSED", buildgen("player=", playerName, " session=", session.getId(), " mode=", mode));
        }
        api().getPlayerByIdentity(playerName).ifPresent(player ->
                player.getCurrentRoom().ifPresent(room -> {
                    if (room instanceof DrawingRoom drawingRoom) {
                        drawingRoom.setPlayerOnline(playerName, false);
                        ZeroMap sync = ProtocolMapper.toUsersSync(drawingRoom.getId(),
                                drawingRoom.getOwnerIdentity(), drawingRoom.getUserPresences());
                        response().setContent(sync).setRecipientPlayers(drawingRoom.getSnapshotPlayersList()).write();
                    }
                }));
    }

    @Override
    public void onDisconnectPlayer(Player player, PlayerDisconnectMode mode) {
        if (isInfoEnabled()) {
            info("PLAYER DISCONNECT", buildgen("player=", player.getIdentity(), " mode=", mode));
        }
        // Command rate-limit state is released by Core with the session.
    }

    private void sendLoginSuccess(Player player, String reconnectToken, String udpToken) {
        ZeroMap parcel = map()
                .putByte(ProtocolKeys.OP, OpCode.LOGIN_RES)
                .putBoolean(ProtocolKeys.OK, true)
                .putString(ProtocolKeys.NAME, player.getIdentity())
                .putString(ProtocolKeys.TOKEN, reconnectToken)
                .putString(ProtocolKeys.UDP_TOKEN, udpToken)
                .putInteger(ProtocolKeys.UDP_PORT, api().getUdpPort());
        response().setContent(parcel).setRecipientPlayer(player).write();
    }

    private void sendLoginFailure(Session session, String errorCode, String message) {
        if (isInfoEnabled()) {
            info("LOGIN REJECTED", buildgen("session=", session.getId(), " reason=", errorCode));
        }
        ZeroMap parcel = map()
                .putByte(ProtocolKeys.OP, OpCode.LOGIN_RES)
                .putBoolean(ProtocolKeys.OK, false)
                .putString(ProtocolKeys.ERR, errorCode)
                .putString(ProtocolKeys.MSG, message);
        response().setContent(parcel).setRecipientSession(session).writeThenClose();
    }
}

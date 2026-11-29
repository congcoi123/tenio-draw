package com.tenio.draw.server.handler;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.EventHandler;
import com.tenio.core.entity.Player;
import com.tenio.core.entity.define.result.AccessDatagramChannelResult;
import com.tenio.core.handler.AbstractHandler;
import com.tenio.core.handler.event.EventAccessDatagramChannelRequestValidation;
import com.tenio.core.handler.event.EventAccessDatagramChannelRequestValidationResult;
import com.tenio.draw.server.service.DrawServerContext;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;

/**
 * Authenticates Desktop UDP channel registration using the per-session {@code udpToken}
 * issued over TCP during login/reconnection.
 */
@EventHandler
public final class DatagramAccessHandler extends AbstractHandler
        implements EventAccessDatagramChannelRequestValidation<ZeroMap>,
        EventAccessDatagramChannelRequestValidationResult<Player> {

    @Override
    public Optional<Player> onAccessDatagramChannelRequestValidation(ZeroMap message) {
        if (message == null) {
            return Optional.empty();
        }
        String playerName = message.getString(ProtocolKeys.NAME);
        String providedToken = message.getString(ProtocolKeys.UDP_TOKEN);
        if (playerName == null || providedToken == null || providedToken.isEmpty()) {
            return Optional.empty();
        }

        Optional<Player> playerOpt = api().getPlayerByIdentity(playerName);
        if (playerOpt.isEmpty()) {
            return Optional.empty();
        }

        Player player = playerOpt.get();
        Object expectedObj = player.getProperty(DrawServerContext.PLAYER_PROP_UDP_TOKEN);
        if (!(expectedObj instanceof String expectedToken)) {
            return Optional.empty();
        }
        if (!MessageDigest.isEqual(
                expectedToken.getBytes(StandardCharsets.UTF_8),
                providedToken.getBytes(StandardCharsets.UTF_8))) {
            return Optional.empty();
        }
        return Optional.of(player);
    }

    @Override
    public void onAccessDatagramChannelRequestValidationResult(Player player, int udpConv,
            AccessDatagramChannelResult result) {
        if (result == AccessDatagramChannelResult.SUCCESS && player != null) {
            ZeroMap parcel = map()
                    .putByte(ProtocolKeys.OP, OpCode.UDP_READY)
                    .putInteger(ProtocolKeys.TENIO_UDP_CONVEY_ID, udpConv);
            response().setContent(parcel).setRecipientPlayer(player).write();
        }
    }
}

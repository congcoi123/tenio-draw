package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.ClientCommand;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;

/**
 * Echoes application heartbeats without running canvas work on a session thread.
 */
@ClientCommand(value = OpCode.HEARTBEAT, name = "Heartbeat", description = "Keeps the main connection alive",
        execution = ExecutionMode.INLINE, requestsPerSecond = 2, burst = 2)
public final class HeartbeatCommand extends AbstractDrawCommand {

    @Override
    protected void handle(Player player, ZeroMap message) {
        response().setContent(map().putByte(ProtocolKeys.OP, OpCode.HEARTBEAT)
                        .putLong(ProtocolKeys.TIMESTAMP, message.getLong(ProtocolKeys.TIMESTAMP)))
                .setRecipientPlayer(player).write();
    }
}

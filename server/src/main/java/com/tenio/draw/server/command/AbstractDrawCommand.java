package com.tenio.draw.server.command;

import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.ClientCommand;
import com.tenio.core.command.client.AbstractClientCommandHandler;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.draw.server.service.ProtocolMapper;
import com.tenio.draw.shared.protocol.ErrorCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;

/**
 * Shared payload and stale-room guards for authenticated Draw client commands.
 */
public abstract class AbstractDrawCommand extends AbstractClientCommandHandler<Player, ZeroMap> {

    private final boolean roomCommand = getClass().getAnnotation(ClientCommand.class).execution() == ExecutionMode.ROOM;

    @Override
    public final void execute(Player player, ZeroMap message) {
        try {
            if ((roomCommand || requiresCurrentRoom()) && message.containsKey(ProtocolKeys.ROOM_ID)
                    && player.getCurrentRoom().map(room -> room.getId() != message.getLong(ProtocolKeys.ROOM_ID))
                    .orElse(true)) {
                return;
            }
            handle(player, message);
        } catch (IllegalArgumentException | ClassCastException | NullPointerException exception) {
            response().setContent(ProtocolMapper.toError(ErrorCode.INVALID_PAYLOAD, "Invalid command payload"))
                    .setRecipientPlayer(player).write();
        }
    }

    /**
     * @return whether this command requires the payload to match the current drawing room
     */
    protected boolean requiresCurrentRoom() {
        return false;
    }

    /**
     * Executes validated command intent on the lane selected by the concrete annotation.
     *
     * @param player  authenticated sender
     * @param message decoded application payload
     */
    protected abstract void handle(Player player, ZeroMap message);
}

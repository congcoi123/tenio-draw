package com.tenio.draw.server.policy;

import com.tenio.common.data.DataCollection;
import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.Component;
import com.tenio.core.command.client.ClientCommandPolicy;
import com.tenio.draw.shared.protocol.ProtocolKeys;

/**
 * Resolves Draw's byte or SDK short opcode without changing the application payload.
 */
@Component
public final class DrawClientCommandPolicy implements ClientCommandPolicy {

    @Override
    public CommandRequest applyPolicy(DataCollection message) {
        if (!(message instanceof ZeroMap map) || !map.containsKey(ProtocolKeys.OP)) {
            return null;
        }
        Object code = map.getZeroElement(ProtocolKeys.OP).getData();
        if (!(code instanceof Byte) && !(code instanceof Short)) {
            return null;
        }
        return new CommandRequest(((Number) code).shortValue(), map);
    }
}

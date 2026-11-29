package com.tenio.draw.server.policy;

import com.tenio.common.data.DataCollection;
import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.Component;
import com.tenio.core.network.zero.engine.reader.policy.DatagramPacketPolicy;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import org.apache.commons.lang3.tuple.Pair;

/**
 * Extracts the SDK-compatible UDP registration or associated packet envelope.
 */
@Component
public final class DrawDatagramPacketPolicy implements DatagramPacketPolicy {

    @Override
    public Pair<Integer, DataCollection> applyPolicy(DataCollection message) {
        if (!(message instanceof ZeroMap envelope) || !envelope.containsKey(ProtocolKeys.TENIO_UDP_MESSAGE_DATA)) {
            throw new IllegalArgumentException("Missing UDP envelope");
        }
        int convey = envelope.containsKey(ProtocolKeys.TENIO_UDP_CONVEY_ID)
                ? envelope.getInteger(ProtocolKeys.TENIO_UDP_CONVEY_ID) : -1;
        return Pair.of(convey, envelope.getZeroMap(ProtocolKeys.TENIO_UDP_MESSAGE_DATA));
    }
}

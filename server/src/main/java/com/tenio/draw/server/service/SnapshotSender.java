package com.tenio.draw.server.service;

import com.tenio.common.data.DataUtility;
import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.bootstrap.annotation.Component;
import com.tenio.core.entity.Player;
import com.tenio.core.network.entity.outbound.implement.ResponseImpl;
import com.tenio.draw.server.domain.DrawingRoom;
import com.tenio.draw.server.domain.RoomCanvasState;
import com.tenio.draw.shared.canvas.CanvasConfig;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;

import java.util.Arrays;

/**
 * Streams RLE-compressed canvas snapshots to a player in bounded chunks ({@code <= 24 KiB})
 * over reliable TCP / WebSocket so Netty's 64 KiB WebSocket frame cap is never exceeded.
 */
@Component
public final class SnapshotSender {

    /**
     * Captures and streams the current authoritative canvas snapshot to {@code player}.
     */
    public void sendSnapshot(Player player, DrawingRoom room) {
        sendSnapshot(player, room, 0L);
    }

    /**
     * Streams a recovery snapshot acknowledging all operations sent before the sync request.
     *
     * @param player       recipient of the reliable snapshot
     * @param room         authoritative drawing room
     * @param acknowledged highest examined client operation ID
     */
    public void sendSnapshot(Player player, DrawingRoom room, long acknowledged) {
        RoomCanvasState.SnapshotData snap = room.getCanvasState().captureSnapshot();
        byte[] rle = snap.rleBytes();
        int chunkSize = CanvasConfig.SNAPSHOT_CHUNK_BYTES;
        int totalChunks = Math.max(1, (rle.length + chunkSize - 1) / chunkSize);

        ZeroMap begin = DataUtility.newZeroMap()
                .putByte(ProtocolKeys.OP, OpCode.SNAPSHOT_BEGIN)
                .putLong(ProtocolKeys.ROOM_ID, room.getId())
                .putLong(ProtocolKeys.SEQ, snap.seq())
                .putInteger(ProtocolKeys.WIDTH, snap.width())
                .putInteger(ProtocolKeys.HEIGHT, snap.height())
                .putInteger(ProtocolKeys.TOTAL_CHUNKS, totalChunks)
                .putInteger(ProtocolKeys.TOTAL_LENGTH, rle.length);
        ResponseImpl.newInstance().setContent(begin).setRecipientPlayer(player).write();

        for (int idx = 0; idx < totalChunks; idx++) {
            int from = idx * chunkSize;
            int to = Math.min(rle.length, from + chunkSize);
            byte[] slice = (from < to) ? Arrays.copyOfRange(rle, from, to) : new byte[0];

            ZeroMap chunk = DataUtility.newZeroMap()
                    .putByte(ProtocolKeys.OP, OpCode.SNAPSHOT_CHUNK)
                    .putLong(ProtocolKeys.ROOM_ID, room.getId())
                    .putLong(ProtocolKeys.SEQ, snap.seq())
                    .putInteger(ProtocolKeys.CHUNK_INDEX, idx)
                    .putByteArray(ProtocolKeys.DATA, slice);
            ResponseImpl.newInstance().setContent(chunk).setRecipientPlayer(player).write();
        }

        ZeroMap end = DataUtility.newZeroMap()
                .putByte(ProtocolKeys.OP, OpCode.SNAPSHOT_END)
                .putLong(ProtocolKeys.ROOM_ID, room.getId())
                .putLong(ProtocolKeys.SEQ, snap.seq())
                .putLong(ProtocolKeys.CRC32, snap.crc32())
                .putLong(ProtocolKeys.ACK_CLIENT_OP_ID, acknowledged);
        ResponseImpl.newInstance().setContent(end).setRecipientPlayer(player).write();
    }
}

package com.tenio.draw.shared.protocol;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tenio.common.data.DataType;
import com.tenio.common.data.zero.ZeroArray;
import com.tenio.common.data.zero.ZeroMap;
import com.tenio.common.data.zero.utility.ZeroUtility;
import com.tenio.core.network.codec.decoder.BinaryPacketDecoderImpl;
import com.tenio.core.network.codec.encoder.BinaryPacketEncoderImpl;
import com.tenio.core.network.entity.outbound.packet.Packet;
import com.tenio.core.network.entity.outbound.packet.implement.PacketImpl;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import org.junit.jupiter.api.Test;

/**
 * Verifies bit-for-bit interoperability between our pure-Java {@link WireCodec} and TenIO's
 * {@link ZeroUtility}, {@link BinaryPacketEncoderImpl}, and {@link BinaryPacketDecoderImpl}.
 */
class WireCodecInteropTest {

  @Test
  void wireCodecEncodedPacketDecodesInTenioCore() {
    WireMap wire = new WireMap()
        .putByte(ProtocolKeys.OP, OpCode.DRAW_OP_REQ)
        .putLong(ProtocolKeys.CLIENT_OP_ID, 42L)
        .putString(ProtocolKeys.NAME, "alice")
        .putInt(ProtocolKeys.X0, 100)
        .putInt(ProtocolKeys.Y0, 200)
        .putBoolean(ProtocolKeys.OK, true)
        .putBytes(ProtocolKeys.DATA, new byte[] {1, 2, 3, 4});

    WireArray rooms = new WireArray()
        .addMap(new WireMap().putLong(ProtocolKeys.ROOM_ID, 7L).putString(ProtocolKeys.ROOM_NAME, "Art"));
    wire.putArray(ProtocolKeys.ROOMS, rooms);

    byte[] unprefixed = WireCodec.encodePacket(wire, false);
    BinaryPacketDecoderImpl tenioDecoder = new BinaryPacketDecoderImpl();
    ZeroMap decoded = (ZeroMap) tenioDecoder.decode(unprefixed);

    assertEquals(OpCode.DRAW_OP_REQ, decoded.getByte(ProtocolKeys.OP));
    assertEquals(42L, decoded.getLong(ProtocolKeys.CLIENT_OP_ID));
    assertEquals("alice", decoded.getString(ProtocolKeys.NAME));
    assertEquals(100, decoded.getInteger(ProtocolKeys.X0));
    assertTrue(decoded.getBoolean(ProtocolKeys.OK));
    assertArrayEquals(new byte[] {1, 2, 3, 4}, decoded.getByteArray(ProtocolKeys.DATA));
    ZeroArray decodedRooms = decoded.getZeroArray(ProtocolKeys.ROOMS);
    assertEquals(1, decodedRooms.size());
    assertEquals("Art", decodedRooms.getZeroMap(0).getString(ProtocolKeys.ROOM_NAME));
  }

  @Test
  void tenioCoreEncodedTcpAndUdpPacketsDecodeInWireCodec() throws Exception {
    ZeroMap tenioMap = ZeroUtility.newZeroMap()
        .putByte(ProtocolKeys.OP, OpCode.SNAPSHOT_CHUNK)
        .putLong(ProtocolKeys.SEQ, 999L)
        .putInteger(ProtocolKeys.CHUNK_INDEX, 2)
        .putByteArray(ProtocolKeys.DATA, new byte[] {10, 20, 30, 40, 50});

    BinaryPacketEncoderImpl tenioEncoder = new BinaryPacketEncoderImpl();
    tenioEncoder.setCompressionThresholdBytes(0);

    // 1. Unprefixed (UDP / WebSocket)
    Packet udpPacket = PacketImpl.newInstance();
    udpPacket.setDataType(DataType.ZERO);
    udpPacket.setData(tenioMap.toBinaries());
    udpPacket.hasLengthPrefixed(false);
    byte[] udpBytes = tenioEncoder.encode(udpPacket).getData();

    WireMap fromUdp = WireCodec.decodeUnprefixedPacket(udpBytes);
    assertEquals(OpCode.SNAPSHOT_CHUNK, fromUdp.getByte(ProtocolKeys.OP));
    assertEquals(999L, fromUdp.getLong(ProtocolKeys.SEQ));
    assertArrayEquals(new byte[] {10, 20, 30, 40, 50}, fromUdp.getBytes(ProtocolKeys.DATA));

    // 2. Length-prefixed (TCP)
    Packet tcpPacket = PacketImpl.newInstance();
    tcpPacket.setDataType(DataType.ZERO);
    tcpPacket.setData(tenioMap.toBinaries());
    tcpPacket.hasLengthPrefixed(true);
    byte[] tcpBytes = tenioEncoder.encode(tcpPacket).getData();

    WireMap fromTcp = WireCodec.readTcpPacket(new DataInputStream(new ByteArrayInputStream(tcpBytes)));
    assertEquals(OpCode.SNAPSHOT_CHUNK, fromTcp.getByte(ProtocolKeys.OP));
    assertEquals(2, fromTcp.getInt(ProtocolKeys.CHUNK_INDEX));
    assertArrayEquals(new byte[] {10, 20, 30, 40, 50}, fromTcp.getBytes(ProtocolKeys.DATA));
  }
}

# Wire Protocol Specification

All Desktop (TCP/UDP) and Web (WebSocket) clients share a single binary application protocol encoded as TenIO `ZeroMap` (`DataType.ZERO = 0`). Desktop and browser clients both use SDK data classes and Zero serialization. The browser adapter encodes and decodes unprefixed WebSocket packets using the SDK `ZeroCodec` and a single Zero packet-header byte; it does not use the SDK socket transport. The SDK writes the command `op` as a short; browser requests and server replies use a byte. `DrawClientCommandPolicy` accepts either request representation.

## 1. Transport Framing

Every packet begins with TenIO's 1-byte header (`CodecUtility` / `PacketHeaderType`):

| Transport | Framing Layout | Header Flags |
|---|---|---|
| **Desktop TCP** | `[1B header][2B unsigned short OR 4B int length][ZeroMap bytes]` | `LENGTH_PREFIXED=1`, `BIG_SIZE=(len > 32767)`, `DATA_TYPE=0` |
| **Desktop UDP** | `[1B header][ZeroMap bytes]` | `LENGTH_PREFIXED=0`, `DATA_TYPE=0` |
| **Web WebSocket** | `BinaryWebSocketFrame` containing `[1B header][ZeroMap bytes]` | `LENGTH_PREFIXED=0`, `DATA_TYPE=0` |

> Transport-level compression (`packet-compression-threshold-bytes`) is set to `0`. Canvas snapshots use portable application-level RLE compression (`[unsignedByte runLength (1..255), byte colorIndex]`) chunked to `<= 24 KiB` so Netty's `64 KiB` WebSocket frame limit is never exceeded.

## 2. Operation Codes (`OpCode`)

| Code | Name | Direction | Desktop | Web | Payload Keys |
|---:|---|---|---|---|---|
| `1` | `LOGIN_REQ` | C → S | TCP | WS | `n` (displayName) |
| `2` | `RECONNECT_REQ` | C → S | TCP | WS | `n` (displayName), `tk` (reconnectToken) |
| `3` | `LOGIN_RES` | S → C | TCP | WS | `ok`, `err`, `msg`, `n`, `tk`, `utk` (udpToken), `up` (udpPort) |
| `4` | `HEARTBEAT` | C ↔ S | TCP | WS | `ts` (epochMillis) |
| `10` | `ROOM_LIST_REQ` | C → S | TCP | WS | — |
| `11` | `ROOM_LIST_RES` | S → C | TCP | WS | `r` (array of `{rid, nm, cnt, max, pw}`) |
| `12` | `ROOM_CREATE_REQ` | C → S | TCP | WS | `nm` (roomName), `pw` (optional), `max` (capacity) |
| `13` | `ROOM_JOIN_REQ` | C → S | TCP | WS | `rid` (roomId), `pw` (optional) |
| `14` | `ROOM_LEAVE_REQ` | C → S | TCP | WS | — |
| `15` | `ROOM_JOIN_RES` | S → C | TCP | WS | `ok`, `err`, `msg`, `rid`, `nm`, `own`, `seq`, `us` |
| `16` | `ROOM_USERS_SYNC` | S → C | TCP | WS | `rid`, `own`, `us` (array of `{n, tl, col, sz, on}`) |
| `20` | `TOOL_UPDATE` | C ↔ S | TCP | WS | `rid`, `n` (S→C), `tl` (0=Pen,1=Eraser,2=Bucket), `col`, `sz` |
| `30` | `DRAW_OP_REQ` | C → S | TCP | WS | `rid`, `cid` (clientOpId), `ot` (1=Stroke,2=Erase), `x0,y0,x1,y1`, `col`, `sz` |
| `31` | `DRAW_OP_BROADCAST` | S → C | UDP for strokes; TCP for fill | WS | `rid`, `seq`, `cid`, `n`, `ot`, `x0,y0,x1,y1`, `col`, `sz` |
| `32` | `CLEAR_CANVAS_BROADCAST` | S → C | **TCP** | WS | `rid`, `seq`, `cid`, `n`, `ot=4` |
| `33` | `OP_SYNC_REQ` | C → S | TCP | WS | `rid`, `fs` (fromSeq), `cid` (last sent client operation) |
| `34` | `OP_SYNC_BATCH` | S → C | TCP | WS | `rid`, `seq`, `ack` (client barrier), `ops` (array of `DRAW_OP_BROADCAST` maps) |
| `35` | `FLOOD_FILL_REQ` | C → S | TCP | WS | `rid`, `cid`, `ot=3`, `x0,y0`, `col`, `sz` |
| `36` | `CLEAR_CANVAS_REQ` | C → S | TCP | WS | `rid`, `cid`, `ot=4` |
| `40` | `SNAPSHOT_BEGIN` | S → C | TCP | WS | `rid`, `seq`, `w`, `h`, `tot` (totalChunks), `len` (rleBytes) |
| `41` | `SNAPSHOT_CHUNK` | S → C | TCP | WS | `rid`, `seq`, `idx` (chunkIndex), `dat` (`byte[]`) |
| `42` | `SNAPSHOT_END` | S → C | TCP | WS | `rid`, `seq`, `crc` (unsigned IEEE CRC32 of decoded pixels), `ack` |
| `50` | `UDP_READY` | S → C | TCP | — | `u` (TenIO UDP convey ID) |
| `99` | `ERROR` | S → C | TCP | WS | `err` (ErrorCode), `msg` |

## 3. Authenticated Desktop UDP Handshake

1. Client logs in over TCP (`LOGIN_REQ` / `RECONNECT_REQ`) and receives `LOGIN_RES` containing `up` (UDP port) and `utk` (per-session random `udpToken`).
2. Client binds a connected `DatagramSocket` to `(host, up)` and sends an unprefixed `ZeroMap` `{ "d": { "n": "<displayName>", "utk": "<udpToken>" } }`.
3. Server validates `(n, utk)` in constant time via `DatagramAccessHandler`, binds the session's `DatagramChannel`, and replies over TCP with `UDP_READY`.
4. The desktop adapter gives the returned `u` convey ID to the SDK. Pen/eraser broadcasts prefer UDP. Fill and clear remain reliable.
5. The SDK sends a UDP keepalive every 15 seconds using `{u: conveyId, d: heartbeat}`. TCP application heartbeats run separately; UDP activity never substitutes for reliable main-connection keepalive.

## Recovery and bulk commands

All canvas requests carry `rid` so stale input cannot mutate a different room after a transition. The default client sends a reliable sync every two seconds, retries a missing response after one second, and requests gaps after 80 ms. `fs=0` requests a complete snapshot. At most 64 operations are included in a delta response; larger recoveries use a snapshot.

A recovery response's `ack` covers client operations sent before that request. Retire those predictions only after applying every authoritative operation through the response's `seq`. An empty delta still carries this barrier, allowing a final rejected prediction to be removed without requiring another drawing operation.

Commands 30, 35 and 36 accept only their corresponding operation types. Stroke/erase run INLINE; fill and clear use ROOM execution. Their shared canvas lock establishes the authoritative order. Fill and clear are limited individually to one request/second per player, burst one, and share an additional one-second room cooldown. Only the room owner may clear.

## 4. Standardized Error Codes (`ErrorCode`)

`INVALID_NAME`, `DUPLICATE_NAME`, `INVALID_TOKEN`, `SERVER_FULL`, `INVALID_ROOM_NAME`, `DUPLICATE_ROOM_NAME`, `ROOM_NOT_FOUND`, `ROOM_FULL`, `INVALID_PASSWORD`, `NOT_IN_ROOM`, `UNAUTHORIZED`, `RATE_LIMITED`, `INVALID_PAYLOAD`.

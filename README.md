# TenIO Collaborative Draw

A collaborative drawing app powered by **TenIO Core 1.1.0**, the **TenIO Java Client SDK 1.0.0** and **LibGDX 1.14.2**. Draw together from the desktop client or a browser, with shared rooms, pen/eraser tools, bucket fill, owner-controlled clearing and H2 persistence.

## Build and run

Use **Java 21** and **Maven 3.9+**. Maven downloads **TenIO Core 1.1.0** and **TenIO Java Client SDK 1.0.0** from Maven Central; no SDK checkout or local SDK build is required.

```sh
# In tenio-draw, using JDK 21:
mvn clean install
```

Start the server from the Draw directory:

```sh
java -jar server/target/tenio-draw-server.jar
```

Without arguments, the server loads the bundled `configuration.draw.xml` belonging to TenIO Draw, independently of its working directory. To use an edited external file instead:

```sh
java -jar server/target/tenio-draw-server.jar server/src/main/resources/configuration.draw.xml
```

Start one desktop process per participant:

```sh
java -jar client-desktop/target/tenio-draw-desktop.jar
```

On macOS, add `-XstartOnFirstThread` before `-jar`. Connect to `localhost:8032`; the optional UDP channel uses port `20004` and is registered by the SDK after login.

For the browser client, build and serve the bundle after installing the modules:

```sh
mvn -pl client-web compile exec:java -Dexec.mainClass=com.tenio.draw.web.WebBuildTool
python3 -m http.server 8080 -d client-web/target/webapp/webapp
```

Open `http://localhost:8080` and connect to `localhost:8033`. HTTPS pages use WSS and need a matching TLS-enabled server or proxy. Browser networking uses TeaVM's native WebSocket API; the Java socket SDK is used by the desktop adapter.

## Commands and room ordering

Every authenticated request uses `@ClientCommand`, resolved by `DrawClientCommandPolicy`. Login, token reconnection and UDP registration remain connection lifecycle events because they establish the authenticated player and transport first. There is no `EventReceivedMessageFromPlayer` gameplay dispatcher.

| Command | Code | Execution | Per-player requests/second | Burst |
| --- | ---: | --- | ---: | ---: |
| Heartbeat | 4 | INLINE | 2 | 2 |
| List rooms | 10 | SESSION | 2 | 4 |
| Create room | 12 | SESSION | 1 | 2 |
| Join room | 13 | SESSION | 2 | 4 |
| Leave room | 14 | SESSION | 2 | 2 |
| Select tool | 20 | ROOM | 10 | 20 |
| Pen / eraser segment | 30 | INLINE | 120 | 180 |
| Synchronize canvas | 33 | ROOM | 3 | 3 |
| Bucket fill | 35 | ROOM | 1 | 1 |
| Clear canvas | 36 | ROOM | 1 | 1 |

Pen/eraser segments and heartbeats use INLINE execution. Fill, clear, tool updates and recovery use Core's room lane with mailbox capacity 256. Room membership operations use SESSION execution. The canvas lock assigns one authoritative order across inline and queued operations. Each room additionally accepts **one fill or clear per second in total**, shared across players and both bulk command types. Only the owner can clear. Fill/clear requests sent as stroke commands are rejected, so the high-frequency command cannot bypass these limits.

Room-ID validation is declared explicitly by room-dependent commands through `requiresCurrentRoom()`. It does not inspect `@ClientCommand.execution`, so INLINE drawing receives the same stale-room protection as ROOM commands.

## Important server logs

INFO logs record player login/disconnection/reconnection, room creation/join/leave, rejected room joins, and successful canvas fill/clear operations. Canvas action logs include the player, room and committed sequence. Passwords, authentication tokens, drawing payloads, individual pen segments, heartbeats and routine synchronization polls are not logged at INFO.

Client code uses the SDK's `DataMap` and `DataArray` directly. Desktop networking uses `TenioClient`; the browser WebSocket adapter uses the SDK `ZeroCodec` with Zero payloads. There are no application-owned wire containers, serializers, or SDK conversion wrappers. Shared canvas/model code remains independent of the SDK.

## Prediction and synchronization

- A pen or eraser segment is predicted only after the transport accepts it locally. SDK and browser sends report backpressure; queued requests are never discarded to make space for newer requests.
- The server assigns one increasing room sequence. Clients deduplicate and reorder broadcasts before updating their authoritative buffers, then reconcile remaining local predictions over those pixels.
- Remote strokes retain short visual interpolation. Completing interpolation restores the exact integer-rasterized canvas so presentation cannot change the final drawing.
- Bucket fill and clear are applied after server confirmation and broadcast reliably over TCP/WebSocket. Pen/eraser broadcasts prefer UDP on registered desktop sessions, with Core's reliable fallback.
- Missing UDP sequences trigger recovery after a short gap. A periodic reliable sync also finds a lost final update when no later broadcast arrives. Lost recovery responses are retried.
- Sync responses acknowledge the client-operation barrier. Once all operations through that server sequence have arrived, predictions rejected by validation, admission or rate limiting are retired as well.
- Old deltas fall back to bounded, chunked RLE snapshots. Decoding and CRC validation complete before replacing the verified canvas. Live updates newer than the snapshot are replayed afterward.
- Event processing, outstanding predictions, reordering and snapshot buffers are bounded. Reconnection replaces stale transport callbacks and restores the room with a fresh snapshot.

The canvas renders underneath the Scene2D UI. Clear confirmation stays visible and modal above the canvas; Cancel or Escape closes it without sending a request. Only confirming Clear sends the rate-limited ROOM command.

## Project layout

| Module | Responsibility |
| --- | --- |
| `shared` | Protocol constants, indexed canvas, deterministic rasterizer and RLE codec |
| `server` | Core command handlers, authentication, room/canvas services and persistence |
| `client-core` | LibGDX screens, bounded event pump, prediction and reconciliation |
| `client-desktop` | LWJGL3 launcher and official SDK adapter |
| `client-web` | TeaVM launcher and browser WebSocket adapter |

The default configuration runs without monitoring or metrics profiles. Add `monitor` or `metrics` explicitly if needed. Application heartbeats run every 15 seconds; the supplied server configuration expires a main connection after 60 seconds without reliable inbound activity. UDP keepalive cannot keep a dead TCP connection alive.

## Persistence

The default H2 database is stored under `data/teniodraw`. A Core-managed `@Scheduled` persistence job saves dirty snapshots every five seconds and on clear/empty-room transitions. Snapshot compression and database writes run on the database worker rather than the room command lane. Repositories and SQL migrations are under `server`.

For MySQL, add `com.mysql:mysql-connector-j` to the server dependencies and set `db-jdbc-url`, `db-username` and `db-password` under `<Extension><Properties>` in the XML. Room passwords are stored as salted PBKDF2 hashes.

See the [architecture](docs/ARCHITECTURE.md) and [wire protocol](docs/PROTOCOL.md) for implementation details.

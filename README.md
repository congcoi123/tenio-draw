# TenIO Collaborative Draw

A collaborative drawing app powered by **TenIO Core 1.2.1**, the **TenIO Java Client SDK 1.0.0** and **LibGDX 1.14.2**. Draw together from the desktop client or a browser, with shared rooms, pen/eraser tools, bucket fill, owner-controlled clearing and H2 persistence.

## Demo

![TenIO Draw demo: collaborative drawing across desktop and browser clients](docs/tenio_draw_demo_20261129.gif)

[Watch the demo on YouTube](https://youtu.be/_4BLv9Fzpa4)

The demo brings desktop and browser clients into shared drawing rooms, with real-time canvas synchronization, local stroke prediction, reconciliation and token-based reconnection. Desktop networking uses the official Java SDK over TCP/UDP; the TeaVM browser client uses native WebSocket networking with the SDK's Zero codec.

## TenIO projects

TenIO Draw is a practical application of the TenIO framework and its Java client SDK. Explore the source, framework modules and runnable examples:

| Project | Description |
| --- | --- |
| [TenIO Draw](https://github.com/tengames/tenio-draw) | This collaborative drawing demo: authoritative Java server, LibGDX desktop client and TeaVM browser client. |
| [TenIO](https://github.com/congcoi123/tenio) | Main framework repository and entry point for the TenIO ecosystem. |
| [TenIO Core](https://github.com/congcoi123/tenio-core) | Multiplayer server runtime: networking, players, rooms, events, client commands, scheduling and profiles. Draw uses **1.2.1** via the Spring Boot starter. |
| [TenIO Common](https://github.com/congcoi123/tenio-common) | Shared framework utilities and data serialization, including Zero and MessagePack containers. |
| [TenIO Engine](https://github.com/congcoi123/tenio-engine) | Game development utilities, including entity/component systems, state machines and steering behaviors. |
| [TenIO Java Client SDK](https://github.com/congcoi123/tenio-java-client-sdk) | Standalone Java client SDK with manually registered event listeners, data containers and networking. Draw uses version **1.0.0**. The repository also includes client tools. |
| [TenIO Examples](https://github.com/congcoi123/tenio-examples) | Runnable examples covering transports, server events, client commands, profiles and framework integration. |

## Build and run

Use **JDK 21** and **Maven 3.9+**. The server uses `tenio-spring-boot-starter:1.2.1`. If you are building TenIO from source, install the matching Core and starter release from the TenIO Core checkout first.

```sh
mvn -Dgpg.skip=true install
mvn -f integrations/spring-boot/pom.xml -Dgpg.skip=true install
```

The clients use **TenIO Java Client SDK 1.0.0** from Maven Central. For details on server lifecycle and the composed annotations, see the [TenIO Spring Boot integration manual](https://github.com/congcoi123/tenio-core/tree/master/integrations/spring-boot).

Build from the **TenIO Draw repository root**:

```sh
mvn clean install
```

### Run in IntelliJ IDEA

Open the root `pom.xml` as a Maven project and reload Maven dependencies. Set **Project SDK**, **Maven Runner JRE**, and each application run configuration to **JDK 21**.

Open **Run → Edit Configurations → + → Application** and create these configurations:

| Configuration | Main class | Use classpath of module |
| --- | --- | --- |
| Draw Server | `com.tenio.draw.server.DrawServerApplication` | Module from `server/pom.xml` (`tenio-draw-server`) |
| Draw Desktop | `com.tenio.draw.desktop.DesktopLauncher` | Module from `client-desktop/pom.xml` (`tenio-draw-client-desktop`) |
| Build Web | `com.tenio.draw.web.WebBuildTool` | Module from `client-web/pom.xml` (`tenio-draw-client-web`) |

For each configuration, set **Working directory** to the TenIO Draw repository root, for example `C:\Users\x\Documents\GitHub\tenio-draw`. Use `$PROJECT_DIR$` when this repository is the IntelliJ project root. Keep **Build** enabled under **Before launch**.

**Draw Server:** leave **Program arguments** empty to load the bundled `configuration.draw.xml`. To use an external configuration, enter `--tenio.config=server/src/main/resources/configuration.draw.xml` in **Program arguments**. Quote the full argument if the path contains spaces. Run one server and wait for the `DRAW SERVER READY` log before connecting clients.

**Draw Desktop:** leave **Program arguments** empty. On macOS, add `-XstartOnFirstThread` under **VM options**. Start the client and connect to `localhost:8032`; the SDK registers UDP on port `20004` after login.

### Run multiple desktop clients in IntelliJ

1. Edit the **Draw Desktop** configuration.
2. Open **Modify options** and enable **Allow multiple instances**.
3. Apply the settings and run **Draw Desktop** again for each additional window. Each instance runs in its own JVM.
4. Log in with a different display name in each window, such as `Alice` and `Bob`.
5. Create a room in the first window and join that room from the others.

See IntelliJ's [Application configuration reference](https://www.jetbrains.com/help/idea/run-debug-configuration-java-application.html) for the run options.

Keep multiple instances disabled for **Draw Server** with the default configuration: another server would compete for the same ports and H2 database file. To distinguish client run tabs, duplicate the desktop configuration and name the copies `Draw Desktop — Alice` and `Draw Desktop — Bob`.

### Build and open the web client

In IntelliJ, run the **Build Web** configuration listed above. It compiles the browser entry point `com.tenio.draw.web.WebLauncher` into JavaScript. **Run `WebBuildTool` on the JVM; `WebLauncher` runs in the browser.** Running `WebLauncher` as a Java application causes `UnsatisfiedLinkError: Window.current()`.

Alternatively, after `mvn clean install`, build the browser bundle from the repository root:

```sh
mvn -pl client-web compile exec:java -Dexec.mainClass=com.tenio.draw.web.WebBuildTool
```

With no build-tool arguments, the generated site is written to `client-web/target/webapp/webapp/`, containing `index.html`, `app.js`, and assets. Rebuild the bundle after changing client code. The builder includes LibGDX's bundled default font (`lsans-15.fnt` and `lsans-15.png`) as classpath assets; no manual font download is needed. After updating the builder, rebuild the bundle and hard-refresh the browser (`Ctrl+F5`) to replace cached JavaScript.

Start the Draw server separately. In a terminal at the repository root, serve the generated site:

```sh
python -m http.server 8080 --directory client-web/target/webapp/webapp
```

On Windows, `py` can replace `python` if the Python launcher is installed. Leave this command running, open **http://localhost:8080**, and connect to **localhost:8033**. Port `8080` serves the web files; port `8033` is the Draw server's WebSocket connection. Build Web generates files; it does not start the Draw server or an HTTP server.

Use separate tabs/windows and unique display names for additional browser clients. Desktop and web clients can join the same room. HTTPS pages use WSS and need a matching TLS-enabled server or proxy. The browser adapter uses native WebSocket networking and the SDK Zero codec.

### Run packaged server and desktop clients

After `mvn clean install`:

```sh
java -jar server/target/tenio-draw-server.jar
java -jar client-desktop/target/tenio-draw-desktop.jar
```

Run these in separate terminals. Add `-XstartOnFirstThread` before `-jar` for the desktop client on macOS. The server defaults to its bundled Draw XML independently of the working directory. To supply an external XML:

```sh
java -jar server/target/tenio-draw-server.jar --tenio.config=server/src/main/resources/configuration.draw.xml
```

The first positional XML path also works for existing launch scripts. Closing the Spring application context stops TenIO and runs Draw’s persistence teardown. Relative H2 database paths still resolve from the working directory.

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

The lobby shows rejected sends and transport errors instead of retrying refresh recursively. Refresh retrieves the current room directory; creating a room joins its creator automatically. If a request was not sent because the connection is busy, wait for the connection to recover before retrying.

**Disconnect** stops automatic reconnection but retains the recovery token in memory. Connecting again with the same host, port and display name resumes the retained player and room without resetting drawing operation IDs. A different endpoint or name starts a fresh login. If the retained player has expired or the server restarted, the client retries fresh login once. Another client without that token still cannot take an existing display name; closing or reloading the application loses the in-memory token.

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

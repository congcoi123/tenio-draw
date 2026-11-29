---
name: tenio-libgdx-multiplayer
description: >-
  Build, debug, and extend TenIO Core 1.1.0 multiplayer applications using the
  TenIO Java Client SDK 1.0.0, LibGDX 1.14.2 desktop clients, TeaVM browser clients,
  and H2/MySQL persistence. Use for tenio-draw networking, client commands,
  prediction/reconciliation, canvas synchronization, Scene2D dialogs, IntelliJ
  launch configurations, web builds, and cross-platform codec interoperability.
---

# TenIO + SDK + LibGDX multiplayer workflow

## Start from the current project

- Read the latest supplied source and relevant POMs before changing APIs or dependencies.
- Preserve the user's naming, indentation, explicit braces, and JavaDoc style. Avoid unrelated formatting and comment rewrites; make only minimal wraps needed for configured checks.
- Keep shared canvas/models independent of networking libraries. Put SDK dependencies in client modules that use SDK APIs directly; keep the server on Core/Common types.
- Consume `io.github.congcoi123:tenio-core:1.1.0` and `io.github.congcoi123:tenio-client:1.0.0` through Maven. Build Draw with JDK 21. If changing SDK source itself, preserve Java 7 API/bytecode compatibility and build it with JDK 17 or an explicit JDK 17 compiler/Javadoc toolchain.
- Do not add `package-info.java`. Keep tests in an external validation checkout when the user excludes tests from delivery. Do not restore test dependencies or fixtures into the application to run those checks.

## Route authenticated commands through Core

- Register a `ClientCommandPolicy` bean resolving the application's `op` field, accepting Draw's byte values and SDK `sendCommand` short values. Return the original decoded payload with the resolved code.
- Use named `@ClientCommand` handlers for authenticated requests. Keep connection authentication, token reconnection, UDP registration, and lifecycle notifications on Core event interfaces.
- Do not mix an `EventReceivedMessageFromPlayer` gameplay dispatcher with command mode.
- Choose execution mode by the operation, not by whether its payload contains a room ID:

| Draw operation | Execution | Rate / burst per player |
| --- | --- | --- |
| Stroke or erase | INLINE | 120 / 180 |
| Heartbeat | INLINE | 2 / 2 |
| Room list | SESSION | 2 / 4 |
| Create room | SESSION | 1 / 2 |
| Join room | SESSION | 2 / 4 |
| Leave room | SESSION | 2 / 2 |
| Select tool | ROOM | 10 / 20 |
| Recovery / sync | ROOM | 3 / 3 |
| Fill | ROOM | 1 / 1 |
| Clear | ROOM | 1 / 1 |

- Keep ROOM mailbox capacity at 256 in Draw unless the task changes its admission policy.
- Declare room validation explicitly with `requiresCurrentRoom()` on stroke, fill, clear, tool, and recovery handlers. Do not infer room scope by reflecting on the execution annotation. Reject stale payload room IDs before mutation.
- Keep distinct stroke, fill, and clear commands. Validate the opcode/operation-type pairing so a fill or clear cannot bypass bulk limits through the stroke command.
- Enforce owner authorization for clear on the server. Share a one-second room cooldown across fill and clear, in addition to per-player limits.
- Serialize authoritative mutation, sequence assignment, deduplication, and history append with the room canvas lock. Keep network writes and JDBC outside that lock.
- Account for INLINE strokes overtaking queued ROOM bulk work. Keep separate monotonic per-author stroke and bulk ID watermarks, since a newer stroke ID must not discard an earlier queued fill/clear. Use committed server sequence order for reconciliation.

## Use the SDK data and transport APIs

- Use SDK `DataMap` and `DataArray` directly in client code. Do not recreate `WireMap`, `WireArray`, `WireCodec`, or a desktop SDK-container mapper.
- Keep server payloads as Common `ZeroMap` / `ZeroArray`; verify interoperability rather than sharing JVM-only server dependencies with the browser.
- Use `TenioClient` on desktop for framing, asynchronous bounded writes, peer-filtered UDP, and event dispatch. Register listeners explicitly and poll a bounded number of events from the render thread.
- Treat `send` / `sendCommand` returning false as backpressure. Predict a local stroke only after local admission succeeds. Never silently discard queued drawing requests to admit newer ones.
- Keep the browser transport as a thin TeaVM native WebSocket adapter. Use SDK `ZeroCodec` for Draw's uncompressed Zero payloads and add/check its one-byte Zero packet header in that adapter.
- Avoid general SDK `PacketCodec` in the current TeaVM build: its MessagePack path reaches `sun.misc.Unsafe`, even when the application intends to send only Zero. Do not reintroduce a custom serializer to work around this.
- Bound frame length before copying payload bytes; reject unsupported headers/transforms and non-map application roots. Configure Draw's transport compression threshold to zero.
- Verify browser codec changes by both compiling the full TeaVM app and executing generated JavaScript with Unicode, nested containers, long IDs, binary chunks, malformed input, and WebSocket framing/loopback cases.

## Preserve reliable state and recovery

- Prefer UDP for pen/eraser broadcasts with `.prioritizedUdp()`. Let Core fall back to TCP for unregistered desktop sessions and use WebSocket for browser sessions.
- Send fill, clear, room/presence updates, recovery batches, and snapshots reliably over TCP/WebSocket.
- Issue random UDP registration and reconnect tokens over the authenticated main connection. Validate tokens in constant time; never authenticate UDP by display name alone.
- Use Draw's SDK-compatible UDP envelope keys `u` (convey ID) and `d` (payload), with an explicit `DatagramPacketPolicy` bean. Set the returned convey ID on the desktop SDK before starting UDP keepalive.
- Maintain separate main-connection and UDP keepalives. Draw uses a 15-second main heartbeat and UDP keepalive; its XML enables a 15-second main scan and a 60-second reliable-read timeout. UDP traffic must not keep a dead TCP connection alive.
- Deduplicate/reorder authoritative operations before applying them. Keep prediction, reorder buffers, event queues, and snapshot allocations bounded.
- Recover gaps promptly and poll reliably while idle too: a lost final UDP update produces no later packet to expose the gap. Retry missing recovery responses.
- Include the highest prior client operation ID in recovery requests. Retire rejected predictions only after applying the response's server sequence barrier. Earlier INLINE strokes finish before that session dispatches recovery; earlier bulk commands share recovery's ROOM lane.
- Validate snapshot bounds, RLE and CRC against temporary pixels before replacing the verified canvas. Preserve newer predictions and replay buffered operations newer than the snapshot. Retry incomplete/corrupt transfers.
- Keep snapshot chunks at 24 KiB and recovery batches bounded to fit configured WebSocket frame limits.
- Treat interpolation as presentation only; restore exact authoritative pixels plus remaining predictions when it completes. Reconcile before starting a local prediction over unfinished interpolation.
- Invalidate stale transport callbacks when reconnecting and restore room state from a fresh snapshot.

## Keep Scene2D UI above the canvas

- Advance the stage, validate root layout, and compute the canvas viewport before drawing.
- Draw the canvas first and call `stage.draw()` last. A canvas drawn after the stage can hide the clear-confirmation dialog while its modal input blocker remains active, making the app appear frozen.
- Cancel or Escape must dismiss confirmation without sending a clear request. Confirmation sends one request; wait for authoritative clear rather than predicting it.
- Stop an active drawing stroke when opening the modal dialog.
- Verify modal visibility/draw order, cancel, Escape, confirmation, and continued input with a UI regression fixture. A working server clear handler alone does not prove the dialog works.
- Detach the network listener before disconnecting during game disposal. Clear the active screen and dispose graphics once; disconnect callbacks must not trigger a second screen disposal.
- After processing network events, return from a screen's render method if a callback switched screens.
- Write dirty canvas colors through the Pixmap backing buffer with the correct RGBA byte order and upload once per dirty frame; avoid one JNI pixel call per canvas pixel.
- Register programmatic skin drawables under `Drawable.class`, not only their concrete implementation class.

## Manage persistence and server observability

- Use a Core-managed `@Scheduled` method in `PersistenceJob`; keep its interval as a private constant. Do not create a second application-owned scheduler or restore XML schedules.
- Queue coalesced snapshot capture/compression and JDBC writes on a bounded database writer. Never use `CallerRunsPolicy` to run database work on a room or network caller.
- Leave dirty state available for retry on rejected scheduling or failed persistence. Flush final dirty snapshots during teardown after queued metadata writes finish.
- Apply custom room password hashes after `api.addRoom(...)`, since applying initial room settings can overwrite them. Keep salted password hashing and token values out of logs.
- Add INFO logs for login, connection close/reconnect, room lifecycle, and committed fill/clear actions. Include player, room ID and committed sequence where relevant. Do not log strokes, heartbeats, empty sync polls, tokens or full payloads at INFO.
- Keep monitoring/metrics/history profile gated. Do not add performance collectors or benchmarks unless requested.
- Preserve a unique `configuration.draw.xml` resource for default startup. Core's current loader treats an existing path as external XML, otherwise falls back to its generic default resource; prepare the bundled Draw resource as a temporary file before passing it to Core. Preserve explicit launcher arguments.

## Launch and verify the correct targets

- Open Draw's root Maven POM in IntelliJ, use JDK 21, and set working directories to the Draw repository root.
- Run server main `com.tenio.draw.server.DrawServerApplication` with the server module classpath. Leave arguments empty for bundled Draw XML; wait for `DRAW SERVER READY`.
- Run desktop main `com.tenio.draw.desktop.DesktopLauncher` with the desktop module classpath. Enable **Allow multiple instances** only for desktop clients using the same configuration. Use a unique display name per client and join the same room.
- Keep the default server single-instance to avoid port/database conflicts. Use separate JVMs, ports, and databases if explicitly testing multiple servers.
- On macOS, add `-XstartOnFirstThread` to the desktop JVM options.
- Register LibGDX's `com/badlogic/gdx/utils/lsans-15.fnt` and `lsans-15.png` with `TeaBuilder.addAssets(new AssetFileHandle(path, FileType.Classpath))`. `new BitmapFont()` needs both at browser runtime; successful TeaVM compilation does not verify asset loading. Verify the complete app reaches its login screen without page errors after a clean web build.
- Run `com.tenio.draw.web.WebBuildTool` with the web module classpath to build browser JavaScript. Never run `WebLauncher` directly on the JVM: browser bindings such as `Window.current()` produce `UnsatisfiedLinkError` there.
- Use `mvn clean install`, then `mvn -pl client-web compile exec:java -Dexec.mainClass=com.tenio.draw.web.WebBuildTool` from the repository root. Serve `client-web/target/webapp/webapp` with an HTTP server, such as `python -m http.server 8080 --directory client-web/target/webapp/webapp`.
- Open `http://localhost:8080` and connect to Draw WebSocket port 8033; use TCP port 8032 for desktop. Keep the HTTP site server and Draw game server distinct. Rebuild JavaScript after client changes.
- For HTTPS pages, use a matching WSS endpoint; do not suggest WS from a secure page as a working deployment.

## Verify and deliver

- Run compilation, configured style checks, external unit/integration tests, and relevant browser/UI checks. Distinguish a JVM build, TeaVM compilation, JavaScript runtime verification, and real graphics testing in reports.
- Exercise prediction/reconciliation, duplicate/out-of-order delivery, missing final UDP recovery, rejected prediction rollback, fill/clear limits, room isolation, and token reconnection when changing network or canvas behavior.
- Keep external test fixtures and their dependencies out of delivered source when requested. Never claim `mvn test` verified removed tests in the application checkout.
- Deliver only changed production files and requested documentation/skills, preserving repository paths. List deleted classes explicitly and require a clean rebuild so stale compiled wrappers/handlers are removed. Exclude generated bundles, binaries, test code, and `package-info.java`.

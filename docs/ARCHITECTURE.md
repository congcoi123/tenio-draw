# Architecture

## Framework integration

The TenIO Spring Boot starter starts and stops the server with the Spring application context. Spring constructs Draw handlers and injects their services. Composed annotations register those same handlers with TenIO Core 1.2.0-SNAPSHOT, which owns networking, authenticated command routing, token-bucket command limits and keyed command execution. The desktop adapter uses `io.github.congcoi123:tenio-client:1.0.0` for TCP/UDP framing, bounded asynchronous writes and event dispatch. The browser adapter uses TeaVM's WebSocket API and the SDK `ZeroCodec` for Draw's uncompressed Zero payloads. Both adapters pass SDK `DataMap` and `DataArray` directly to shared client code. The server continues to use Common's wire-compatible `ZeroMap` and `ZeroArray`. No extra data-container mapping or application serializer is maintained.

`DrawClientCommandPolicy` resolves the `op` field as a byte (browser) or short (SDK `sendCommand`). Each operation has a named `@ClientCommand` class. `AbstractDrawCommand` rejects stale room intent and handles malformed application payloads. `RoomCommandService` owns discovery and membership; `CanvasCommandService` owns validation, commit and publication of drawing operations.

Authentication, reconnect-token validation, UDP registration and room lifecycle notifications use Core event interfaces. Authenticated gameplay uses commands exclusively.

## Concurrency

Room-list, create, join and leave use SESSION execution. Strokes and heartbeats run INLINE on the receiving session. Fill, clear, tool updates and recovery use ROOM execution with a 256-request mailbox. The canvas lock serializes inline strokes with queued bulk mutations and assigns their authoritative order. Separate per-author stroke and bulk ID watermarks allow a queued fill/clear to execute after a newer inline stroke without being treated as a duplicate. Core invalidates queued room work if the sender changes room or session before execution.

`RoomCanvasState` also retains its lock for snapshot capture and persistence reads. Deduplication, sequence assignment, rasterization and history append are atomic. Network writes and database I/O happen outside that lock. Server snapshots carry their capture sequence, allowing clients to buffer concurrent broadcasts safely.

Fill and clear each allow one request per second per player, burst one. A shared room cooldown admits one bulk operation per second across both operations and all players. The stroke command accepts only stroke/erase operation types. Room services never run flood fill on the socket reader or processor thread.

## Client synchronization

The render thread owns `NetworkClient`, screens and `PredictedCanvasController`. SDK callbacks are polled there. A frame dispatches at most 128 transport events and 128 application events, then performs at most one reconciliation rebuild. Overflow closes the connection for recovery rather than silently losing arbitrary application messages.

The authoritative buffer applies each sequence exactly once. The display buffer combines authoritative pixels and still-pending local predictions. Acknowledging a local stroke always allows a canonical rebuild; interleaved operations cannot leave an outdated prediction painted over newer authoritative pixels. Starting a local prediction also resolves outstanding presentation interpolation first.

Remote interpolation is temporary presentation. Its final buffer is restored from exact authoritative pixels plus pending local strokes, avoiding discrepancies from splitting integer line segments into visual subsegments.

Reliable synchronization requests are sent for gaps and periodically while in a room, including when no later UDP packet exposes a missing tail. Each request carries the highest local operation sent before it. Earlier inline strokes finish on the session before the recovery request is dispatched; earlier bulk commands and recovery share the room lane. Its response forms a barrier over both streams. Rejected predictions are removed only when the client has applied the covered server sequence.

Snapshots temporarily stop new prediction. Chunk counts and byte totals are bounded, and RLE/CRC checks use temporary pixels. An invalid or incomplete transfer preserves the old verified canvas and retries. Valid snapshots retain newer predictions and replay buffered newer broadcasts.

## Rendering and persistence

Canvas updates write RGBA values directly through the Pixmap backing buffer, with one texture upload per dirty frame. Screen render methods stop after a network event switches screens, preventing use of disposed graphics resources.

A `@Scheduled` method in `PersistenceJob` queues dirty canvases every five seconds, with its interval declared as a private constant. Core owns that schedule's lifecycle. The database worker captures and compresses dirty snapshots before JDBC writes. Its queue is bounded and does not run rejected work on a room-command caller. Default configuration enables neither the monitor window nor periodic metrics reporting.

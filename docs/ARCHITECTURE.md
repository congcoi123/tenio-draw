# System Architecture

## 1. High-Level Topology

```mermaid
flowchart LR
    subgraph Desktop["Desktop Client (LibGDX LWJGL3)"]
        DC["client-core (Screens + PredictedCanvasController)"]
        DT["DesktopNetworkTransport (TCP + UDP)"]
        DC <--> DT
    end

    subgraph Web["Web Client (LibGDX TeaVM)"]
        WC["client-core (Screens + PredictedCanvasController)"]
        WT["WebNetworkTransport (Binary WebSocket)"]
        WC <--> WT
    end

    subgraph Server["TenIO 1.0.0 Authoritative Server"]
        NET["TenIO Network (TCP:8032 / UDP:20004 / WS:8033)"]
        H["@EventHandler Layer (Auth, UDP, Rooms, Messages)"]
        R["DrawingRoom + RoomCanvasState (Per-Room Lock)"]
        PW["PersistenceWorker (Bounded Queue + 5s Debounce)"]
        DB[("H2 / MySQL (HikariCP + SQL Migrations)")]

        NET <--> H
        H <--> R
        R --> PW
        PW <--> DB
    end

    DT <-->|"TCP (Control & Draw Send) + UDP (Draw Broadcast)"| NET
    WT <-->|"WebSocket Binary Frames (Bidirectional)"| NET
```

## 2. TenIO Framework Integration

The server reuses TenIO 1.0.0 primitives directly without reimplementing framework infrastructure:

- **Bootstrap & DI**: `@Bootstrap` (`DrawServerApplication`), `@Setting` (`DrawServerConfiguration`), `@Component` (`DrawServerContext`, `SnapshotSender`), and `@EventHandler` (`ServerLifecycleHandler`, `ConnectionAuthHandler`, `DatagramAccessHandler`, `RoomEventHandler`, `PlayerMessageHandler`).
- **Mixed-Transport Routing**: High-frequency drawing broadcasts use `Response#prioritizedUdp()`, which TenIO routes to **UDP** for Desktop sessions with a bound datagram channel, falls back to **TCP** if UDP is unavailable, and routes to **WebSocket** for Web sessions. Critical state transitions (`CLEAR_CANVAS_BROADCAST`, `OP_SYNC_BATCH`, `SNAPSHOT_*`, room/user events) use standard reliable `Response#write()`.
- **Session Reconnection**: `keep-player-on-disconnection=true` with `max-player-idle-time=120` retains disconnected `Player` instances in their room; `EventPlayerConnectionRetry` validates a cryptographically random `reconnectToken` in constant time before TenIO invokes `EventPlayerConnectionResumed` to restore room presence and stream a fresh canvas snapshot.
- **Custom Room Security**: `DrawingRoom` extends `DefaultRoom` to store a salted **PBKDF2-HMAC-SHA256** hash (`120,000` iterations) and verify passwords via `MessageDigest.isEqual(...)` rather than `DefaultRoom`'s default plaintext string comparison.

## 3. Concurrency & Thread-Safety Model

- **TenIO Inbound Execution**: Each `Session` drains its bounded `inboundQueue` sequentially on a dedicated Java 21 virtual thread (`session-<id>`). Messages from one player are strictly FIFO; messages from different players run concurrently.
- **Per-Room State Ownership**: Every `DrawingRoom` owns a `RoomCanvasState` protected by a single `ReentrantLock`.
  - *Inside lock*: duplicate `(author, clientOpId)` check, monotonic `seq` increment, deterministic rasterization into `CanvasBuffer`, append to the 512-op ring buffer, and dirty flag update.
  - *Outside lock*: all TenIO `response().write()` calls and asynchronous persistence scheduling.
  - *Deadlock Freedom*: No operation ever acquires more than one room lock, and no blocking I/O occurs under a room lock.
- **Rate Limiting**: `TokenBucketRateLimiter` enforces per-player limits (draw segments: 120/s burst 180; flood fills: 3/s burst 5; canvas clears: 0.5/s burst 2) prior to room lock acquisition.

## 4. Deterministic Canvas & Synchronization

- **Logical Canvas**: Fixed `1280x720` indexed-color `byte[]` buffer (`24` predefined RGBA8888 colors; index `0` = white background).
- **Shared Rasterizer**: `CanvasRasterizer` in `shared` executes identical integer Bresenham stepping, filled circular brush stamps, and allocation-free iterative scanline flood fill on Server, Desktop, and Web, guaranteeing bit-for-bit pixel convergence.
- **Client Prediction, Interpolation & Reconciliation** (`PredictedCanvasController`):
  1. Local Pen/Eraser strokes apply immediately to `displayBuffer` (`0 ms` latency) and are queued in `pendingLocalOps`.
  2. Remote strokes are queued in `RemoteStrokeInterpolator` (~35 ms smooth playback).
  3. Incoming server operations are deduplicated and ordered via a `TreeMap<Long, DrawingOp>` reorder buffer.
  4. If a UDP sequence gap persists (`> 80 ms` or `> 12` buffered ops), the client requests missed ops via reliable TCP `OP_SYNC_REQ(fromSeq)`. If more than 512 ops behind, the server streams a chunked RLE snapshot (`<= 24 KiB` per chunk, respecting Netty's `64 KiB` WebSocket frame cap) verified by IEEE CRC32.
  5. When interleaved remote ops arrive before a predicted local op, `displayBuffer` is deterministically rebuilt from `authoritativeBuffer` + remaining `pendingLocalOps`.

## 5. Rendering & Viewport Strategy (LibGDX 1.14.2)

- **UI Scaling**: `ExtendViewport(1920, 1080)` keeps Scene2D panels anchored cleanly across aspect ratios and window resizes without stretching.
- **Canvas Scaling**: The `1280x720` canvas `Texture` is projected into the center workspace rectangle preserving its exact `16:9` aspect ratio; screen pointer coordinates map cleanly into integer logical canvas coordinates `[0..1279, 0..719]` independently of window size or HiDPI density.
- **Zero Render-Loop Allocations & Clean Disposal**: `CanvasScreen` reuses `Rectangle`/`Vector2` instances, uploads `Pixmap` → `Texture` only when `consumeDirtyFlag()` is true, and disposes every `Screen`, `Texture`, `Pixmap`, `Stage`, and `SpriteBatch` on screen transition and application exit.

## 6. Persistence Architecture (H2 → MySQL)

- **Schema Migrations**: `DatabaseManager` runs versioned SQL scripts (`db/migration/V1__init_schema.sql`) tracked in `schema_version`, using standard ANSI/MySQL-compatible DDL (`rooms`, `canvas_snapshots`).
- **Repository Abstraction**: `RoomRepository` and `CanvasSnapshotRepository` decouple business logic from JDBC (`JdbcRoomRepository`, `JdbcCanvasSnapshotRepository`).
- **Non-Blocking Writes**: `PersistenceWorker` runs on a bounded daemon executor (`ArrayBlockingQueue(512)`), coalescing dirty canvas snapshots every 5 seconds and flushing immediately on canvas clear, empty room, and graceful server shutdown (`EventServerTeardown`).

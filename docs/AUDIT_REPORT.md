# Phase 4 Audit & Verification Report

## 1. Automated Test & Build Matrix

All 5 application modules (`shared`, `server`, `client-core`, `client-desktop`, `client-web`) were compiled with Java 21 target, validated against `checkstyle.xml`, and verified with automated tests and packaging:

| Module | Verification | Result |
|---|---|---|
| `tenio-draw-shared` | Checkstyle + 8 JUnit 5 tests (`CanvasRasterizerTest`, `RleCodecTest`, SDK codec interoperability tests byte-for-byte against `tenio-common` `ZeroUtility` & `tenio-core` `BinaryPacketEncoderImpl`/`DecoderImpl`) | **PASS (8/8)** |
| `tenio-draw-server` | Checkstyle + 5 JUnit 5 tests (`PasswordHasherTest`, `RoomCanvasStateConcurrencyTest` [16 concurrent writers], `PersistenceRepositoryTest` [H2 migrations + snapshot restore], `DrawServerIntegrationTest` [live TCP + UDP + WebSocket + Packet Loss + Room Isolation + Owner Auth + Reconnect]) + Shaded JAR (`36 MB`) | **PASS (5/5)** |
| `tenio-draw-client-core` | Checkstyle + `PredictedCanvasControllerTest` (client prediction, out-of-order UDP reorder buffer, duplicate drop, TCP `OP_SYNC_REQ` recovery, reconciliation) | **PASS (1/1)** |
| `tenio-draw-client-desktop` | Checkstyle + LWJGL3 compilation + Shaded Desktop JAR (`13 MB`) | **PASS** |
| `tenio-draw-client-web` | Checkstyle + `gdx-teavm` (`backend-web:1.6.2`) compilation to static browser JS bundle (`997` classes, `app.js` + `index.html`) | **PASS** |

## 2. Issues Found & Fixed During Audit

1. **`api.addRoom(...)` Clearing Custom Room Password Hash**:
   - *Finding*: Live integration testing caught that TenIO's `ServerApi#addRoom(room, setting, owner)` invokes `room.setPassword(setting.getPassword())`, overwriting `DrawingRoom.passwordHash` when `InitialRoomSetting` carried a `null` password.
   - *Fix*: Applied `room.setPassword(...)` / `room.setPasswordHash(...)` immediately after `api.addRoom(...)` in `DrawServerContext` and verified `INVALID_PASSWORD` rejection in `DrawServerIntegrationTest`.
2. **Desktop UDP Listener Registration**:
   - *Finding*: Code review of `DesktopNetworkTransport` caught that `enableUdp(...)` initially bound the socket without starting the UDP receive loop bound to the active `TransportListener`.
   - *Fix*: Stored `activeListener` on `connect(...)` and wired `enableUdp(...)` directly into `enableUdpWithListener(...)` so Desktop clients receive all server UDP drawing broadcasts cleanly.
3. **Web Bundle Output Directory**:
   - *Finding*: Running `WebBuildTool` from a different working directory wrote to a relative `target/webapp` path.
   - *Fix*: Updated default output path in `WebBuildTool` to `client-web/target/webapp` so running from the repository root places the static bundle inside `client-web/target/webapp/webapp/`.

## 3. Concurrency, Memory & Resource Audit

- **Server Concurrency**: Per-room `ReentrantLock` in `RoomCanvasState`; zero network or JDBC I/O while holding a lock; no nested room locks; verified under 16-thread stress (`640` concurrent mixed ops -> exact contiguous sequence `1..640` and bit-for-bit replay convergence).
- **Client Memory & LibGDX Resource Disposal**: Zero render-loop allocations (`Rectangle` / `Vector2` reused); dirty-flagged `Pixmap` → `Texture` upload; preallocated scanline flood-fill stack (`int[]`); every `Screen`, `Texture`, `Pixmap`, `Stage`, `SpriteBatch`, and programmatic `ManagedSkin` disposed cleanly on transitions and exit.
- **Security**: Salted PBKDF2-HMAC-SHA256 room passwords (`120,000` iterations, constant-time `MessageDigest.isEqual`), random per-session `reconnectToken` and `udpToken`, `TokenBucketRateLimiter`, and `InputValidator`.

## 4. Known Limitations & Future Enhancements

- **Fullscreen Hotkey**: Windowed resizing and aspect-ratio-preserving scaling are implemented; adding an in-app `F11` / fullscreen toggle is an optional enhancement.
- **TLS / WSS Termination**: `configuration.xml` defaults to `websocket-using-ssl=false` for local development; production deployments should enable TLS in TenIO or terminate `wss://` behind a reverse proxy.
- **Interactive GUI Inspection**: Automated tests verify networking, wire interop, rasterization, prediction/reconciliation, and TeaVM JS compilation; manual interactive launch on Desktop and browser is recommended to inspect visual ergonomics on your display.

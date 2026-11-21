---
name: tenio-libgdx-multiplayer
description: >-
  Production patterns, architecture conventions, and battle-tested pitfalls for building
  real-time multiplayer applications with TenIO 1.0.0 (Java 21 TCP/UDP/WebSocket server),
  LibGDX 1.14.2 (Desktop LWJGL3 + Web TeaVM client), and H2/MySQL-portable persistence.
  Use when designing, debugging, or extending TenIO servers, cross-platform binary protocols,
  LibGDX programmatic UIs, or deterministic multiplayer state synchronization.
---

# TenIO 1.0.0 + LibGDX 1.14.2 Multiplayer Engineering Skill

Captured from building and auditing `tenio-draw` and optimizing `tenio-common` (`feature/TE-X_Audit`).

## 1. TenIO 1.0.0 Server Patterns & Verified Gotchas

### Transport & Framing
- **Mixed-Transport Broadcasts**: Use `response().setRecipientPlayers(players).setContent(parcel).prioritizedUdp().write()` for high-frequency updates. TenIO's `ResponseImpl` natively routes to **UDP** for Desktop sessions with a bound datagram channel, falls back to **TCP** if UDP is unbound, and routes to **WebSocket** for Web sessions.
- **Reliable Critical State**: Omit `.prioritizedUdp()` for login, rooms, presence, clear/reset commands, delta syncs, and snapshots so Desktop receives them over TCP and Web over WebSocket.
- **64 KiB WebSocket Frame Cap**: `NettyWsHandShake` uses Netty's default `maxFramePayloadLength = 65536`. Always stream large state payloads (e.g., canvas snapshots) in chunks `<= 24 KiB` (`BEGIN` / `CHUNK` / `END` with CRC32).
- **Compression Threshold Pitfall**: If `packet-compression-threshold-bytes > 0` without a registered `@Component BinaryPacketCompressor`, `BinaryPacketEncoderImpl` throws `IllegalStateException`. Set it to `0` in `configuration.xml` and use portable application-level compression (e.g., RLE) instead.
- **macOS/Windows UDP `cacheSize`**: Set `<Port name="udp" type="udp" cacheSize="1">` on macOS/Windows (`SO_REUSEPORT` is unreliable with `cacheSize > 1`).

### Rooms, Auth & Reconnection
- **`api.addRoom(...)` Password Overwrite Gotcha**: `ServerApi#addRoom(room, setting, owner)` invokes `room.setPassword(setting.getPassword())`. If you subclass `DefaultRoom` to store a salted PBKDF2 hash, always apply `room.setPassword(...)` / `room.setPasswordHash(...)` **after** `api.addRoom(...)` returns.
- **Never Store Plaintext Room Passwords**: `DefaultRoom.addPlayer(...)` compares `this.password.equals(password)` in plaintext. Subclass `DefaultRoom`, override `isPublic()`, `setPassword()`, `getPassword()`, and `addPlayer(...)`, store salted PBKDF2-HMAC-SHA256 (`120,000` iterations), and verify via `MessageDigest.isEqual(...)`.
- **Authenticated UDP Registration**: Never bind UDP using only a player's display name. Issue a random `udpToken` over TCP on login/reconnect and validate `(playerName, udpToken)` in constant time inside `EventAccessDatagramChannelRequestValidation`.
- **Token-Authenticated Reconnection**: Set `keep-player-on-disconnection=true` and `max-player-idle-time=120`. Issue a random `reconnectToken` on login and verify it in `EventPlayerConnectionRetry` so duplicate display-name logins cannot hijack retained sessions.
- **TenIO Enum & Config Notes**:
  - `PlayerLeaveRoomMode` uses `CHANGE_ROOM`, `LOG_OUT`, `SESSION_CLOSED`, `RECONNECTION` (not `CHANGE_STATE` or `CLIENT_REQUEST`).
  - `ConfigurationType` is a marker interface; do not annotate custom `getValue()` with `@Override`.

### Concurrency & Thread Safety
- **Per-Session Virtual Threads**: `SessionImpl` drains each session's `inboundQueue` sequentially on its own Java 21 virtual thread. Same-player messages are FIFO; different players in the same room execute concurrently.
- **Per-Room Lock Discipline**: Guard mutable room/canvas state with a single per-room `ReentrantLock`. Never acquire two room locks simultaneously, and never perform `response().write()` or JDBC I/O while holding a room lock.
- **Non-Blocking Persistence**: Offload H2/MySQL writes to a bounded daemon `ThreadPoolExecutor` with debounced snapshot coalescing (e.g., 5s) plus synchronous flush on `EventServerTeardown`. Use ANSI-portable `UPDATE` → fallback `INSERT` upserts and `H2 MODE=MySQL;DATABASE_TO_LOWER=TRUE` for zero-code MySQL migration.

## 2. Cross-Platform Wire Protocol (`shared` Module)

- **Why Not Depend on `tenio-common` on Client?** `tenio-common` pulls Jackson, Guava, Log4j2, and `msgpack-core`, which do not compile cleanly in Web/TeaVM builds.
- **Pattern**: Maintain a zero-dependency `shared` module containing:
  1. Pure-Java `WireCodec` speaking TenIO's exact `ZeroMap` (`DataType.ZERO = 0`) + 1-byte header format:
     - Desktop TCP: `LENGTH_PREFIXED=1` (`[1B header][2B/4B len][ZeroMap]`)
     - Desktop UDP & Web `BinaryWebSocketFrame`: `LENGTH_PREFIXED=0` (`[1B header][ZeroMap]`)
  2. Deterministic shared simulation/rasterizer logic (identical integer math on Server, Desktop, and Web).
  3. **Mandatory Verification**: Add `tenio-common` + `tenio-core` in `test` scope of `shared` and run a bit-for-bit interop test against `ZeroUtility` and `BinaryPacketEncoderImpl`/`BinaryPacketDecoderImpl`.

## 3. LibGDX 1.14.2 Desktop (LWJGL3) & Web (TeaVM) Gotchas

- **Correct TeaVM Maven Artifact**: Use `com.github.xpenatan.gdx-teavm:backend-web:1.6.2` (not `backend-teavm`, which stopped at `1.4.0`). Launch with `WebApplication` + `WebApplicationConfiguration` (`width = 0, height = 0, usePhysicalPixels = true`) and build static JS bundles via `TeaBuilder(new WebBackend()...)`.
- **Programmatic `Skin` Registration Gotcha**: Always register drawables explicitly under `Drawable.class`:
  ```java
  skin.add("panel", panelDrawable, Drawable.class);
  ```
  Omitting `Drawable.class` registers under `NinePatchDrawable.class` and crashes `Table.setBackground("panel")` at runtime.
- **Double-Dispose on Shutdown Gotcha**: In `Game#dispose()`, always call `networkClient.setListener(null)` **before** `networkClient.disconnect()`. Otherwise `disconnect()` fires `DISCONNECTED` synchronously into the active screen, triggering a screen switch that disposes the same `Stage`/`SpriteBatch` twice (`BufferUtils.disposeUnsafeByteBuffer` crash).
- **Desktop UDP Receive Loop**: Ensure `enableUdp(...)` binds the active `TransportListener` and starts the daemon UDP reader loop so server `prioritizedUdp()` broadcasts are actually delivered to the render thread.
- **macOS LWJGL3 Launch Flags**: Always pass `-XstartOnFirstThread` (and `--enable-native-access=ALL-UNNAMED` on JDK 24+).
- **Render-Loop Hygiene**: Separate UI scaling (`ExtendViewport(1920, 1080)`) from logical world/canvas coordinates, reuse `Vector2`/`Rectangle`/primitive buffers, upload `Pixmap` → `Texture` only when dirty, and dispose every previous `Screen` on transition.

## 4. `tenio-common` Serialization & Pool Best Practices

- **Buffer Growth**: Always grow `ByteBuffer` exponentially (doubling, capped at `MAX_MESSAGE_BYTES`) rather than linear fixed chunks (avoids O(N²) copying on large payloads), write primitives/keys directly into the shared `ByteBuffer`, and enforce `MAX_NESTING_DEPTH` on both encode and decode.
- **Pool Locking**: Keep `ElementPool` expansion (`get()`) and `cleanup()` synchronized on the same monitor (`expansionLock`).
- **JDK 27 Test Note**: `tenio-common` uses Mockito `5.14.1`; inline-mocking JDK classes (`java.util.UUID`, `org.w3c.dom.Node`) fails on JDK 27. Use JDK 21 for full Mockito verification.

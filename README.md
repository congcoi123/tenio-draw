# TenIO Collaborative Draw

Real-time multiplayer collaborative drawing application built with **TenIO 1.0.0** (Java 21 authoritative server) and **LibGDX 1.14.2** (shared Desktop LWJGL3 + Web TeaVM client), backed by **H2** with a MySQL-portable persistence layer.

## Documentation

- [Architecture Guide](docs/ARCHITECTURE.md) — system design, TenIO threading model, canvas synchronization, concurrency invariants, and persistence.
- [Wire Protocol Specification](docs/PROTOCOL.md) — TenIO binary framing (TCP / UDP / WebSocket), opcodes, payload keys, chunked snapshots, and error codes.
- [Audit & Verification Report](docs/AUDIT_REPORT.md) — automated test matrix, issues found & fixed, resource audit, and known limitations.

## Project Structure

```text
tenio-draw/
├── pom.xml              # Multi-module Maven parent (Java 21, Checkstyle, JUnit 5)
├── checkstyle.xml       # Strict Java style rules (explicit braces, no star imports, <=120 cols)
├── docs/                # Architecture, protocol specification, and audit report
├── shared/              # Zero-dependency protocol (WireCodec), deterministic CanvasRasterizer, RleCodec, models
├── server/              # TenIO 1.0.0 server (TCP:8032, WS:8033, UDP:20004), PBKDF2 auth, H2/MySQL persistence
├── client-core/         # Shared LibGDX 1.14.2 UI (zero external assets), PredictedCanvasController, screens
├── client-desktop/      # Desktop LWJGL3 launcher + TCP/UDP transport
└── client-web/          # Web TeaVM launcher + binary WebSocket transport + static webapp builder
```

## Core Features

- **Drawing Tools**: Pen (5 brush size presets), 24-color Palette, Eraser, Paint Bucket (iterative scanline flood fill), and owner-authorized Clear Canvas with confirmation dialog.
- **Multiplayer Synchronization**: Real-time collaborative drawing with client-side prediction, remote stroke interpolation, server reconciliation, duplicate detection, UDP packet-loss recovery (`OP_SYNC_REQ`), and chunked CRC32-verified snapshots.
- **Presence & Rooms**: Unique active display names (no account registration), public and PBKDF2-protected private rooms, room browser with live player counts, connected-user list showing each user's active tool and color, and automatic token-authenticated reconnection.
- **Zero External Assets**: All UI panels, buttons, borders, color swatches, and cursors are generated programmatically via LibGDX `Pixmap` / `Texture` and built-in `BitmapFont`.

## Networking Overview

| Traffic | Desktop Client | Web Client |
|---|---|---|
| Login, Reconnect, Heartbeat | TCP (`:8032`) | WebSocket Binary (`:8033`) |
| Room Create / Join / Leave / Presence | TCP (`:8032`) | WebSocket Binary (`:8033`) |
| Client → Server Draw Operations | TCP (`:8032`) | WebSocket Binary (`:8033`) |
| Server → Client Draw Broadcasts | **UDP** (`:20004`, via TenIO `prioritizedUdp()`) | WebSocket Binary (`:8033`) |
| Clear Canvas, Op Sync, Chunked Snapshots | TCP (`:8032`, reliable) | WebSocket Binary (`:8033`) |

## Prerequisites

- **Java 21+** and **Maven 3.9+**
- Local TenIO `1.0.0` artifacts (`tenio-common` PR #56 and `tenio-core` PR #94 on branch `feature/TE-X_Audit`) installed in `~/.m2`:

```sh
mvn -f /Users/a0/w/ten/tenio-common/pom.xml -Dgpg.skip=true -DskipTests -Dmaven.javadoc.skip=true install
mvn -f /Users/a0/w/ten/tenio-core/pom.xml -Dgpg.skip=true -DskipTests -Dmaven.javadoc.skip=true install
```

## Build, Test & Run

### 1. Build, Validate Checkstyle, Test & Install All Modules

```sh
cd /Users/a0/w/ten/tenio-draw
mvn test install
```

This runs Checkstyle across all 5 modules, executes all unit, concurrency, H2 persistence, and live TCP/UDP/WebSocket integration tests, and packages shaded JARs for `server` and `client-desktop`.

### 2. Start the Authoritative TenIO Server

```sh
java -jar server/target/tenio-draw-server.jar server/src/main/resources/configuration.xml
```

Default ports (configured in `server/src/main/resources/configuration.xml`):
- **TCP**: `8032`
- **WebSocket**: `8033`
- **UDP**: `20004`

### 3. Launch the Desktop Client (LWJGL3)

```sh
# macOS (requires -XstartOnFirstThread for LWJGL3)
java -XstartOnFirstThread -jar client-desktop/target/tenio-draw-desktop.jar

# Linux / Windows
java -jar client-desktop/target/tenio-draw-desktop.jar
```

Connect using host `localhost` and port `8032` (pre-filled by default).

### 4. Build & Serve the Web Client (TeaVM)

```sh
cd /Users/a0/w/ten/tenio-draw
mvn -pl client-web compile exec:java -Dexec.mainClass=com.tenio.draw.web.WebBuildTool
```

This compiles the shared LibGDX + WebSocket client into `client-web/target/webapp/webapp/` (`index.html` + `app.js`). Serve it with any static HTTP server:

```sh
python3 -m http.server 8080 -d client-web/target/webapp/webapp
```

Open `http://localhost:8080` in a browser and connect to `localhost` on port `8033` (pre-filled by default).

## Database & MySQL Migration Path

By default, the server uses embedded **H2** (`jdbc:h2:file:./data/teniodraw;MODE=MySQL;DATABASE_TO_LOWER=TRUE`) and applies versioned SQL migrations from `server/src/main/resources/db/migration/V1__init_schema.sql`.

To switch to **MySQL**:
1. Add `com.mysql:mysql-connector-j` to `server/pom.xml`.
2. Update `<Extension>` in `server/src/main/resources/configuration.xml`:
   ```xml
   <Property name="db-jdbc-url">jdbc:mysql://localhost:3306/teniodraw?useSSL=false&amp;serverTimezone=UTC</Property>
   <Property name="db-username">draw_user</Property>
   <Property name="db-password">your_password</Property>
   ```
3. No domain, service, or repository code changes are required.

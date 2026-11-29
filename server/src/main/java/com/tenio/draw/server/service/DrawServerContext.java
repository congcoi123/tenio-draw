package com.tenio.draw.server.service;

import com.tenio.common.logger.SystemLogger;
import com.tenio.core.api.ServerApi;
import com.tenio.core.bootstrap.annotation.Component;
import com.tenio.core.entity.Player;
import com.tenio.core.entity.Room;
import com.tenio.core.entity.define.mode.RoomRemoveMode;
import com.tenio.core.entity.setting.InitialRoomSetting;
import com.tenio.draw.server.config.DrawServerConfiguration;
import com.tenio.draw.server.domain.DrawingRoom;
import com.tenio.draw.server.persistence.CanvasSnapshotRepository;
import com.tenio.draw.server.persistence.DatabaseManager;
import com.tenio.draw.server.persistence.JdbcCanvasSnapshotRepository;
import com.tenio.draw.server.persistence.JdbcRoomRepository;
import com.tenio.draw.server.persistence.PersistedRoom;
import com.tenio.draw.server.persistence.PersistedSnapshot;
import com.tenio.draw.server.persistence.PersistenceWorker;
import com.tenio.draw.server.persistence.RoomRepository;
import com.tenio.draw.server.security.PasswordHasher;
import com.tenio.draw.shared.model.RoomSummary;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central application service container owned by the TenIO server lifecycle.
 *
 * <p>Coordinates room registration, unique room-name enforcement, password hashing,
 * rate limiting, and non-blocking database persistence.
 */
@Component
public final class DrawServerContext extends SystemLogger {

    public static final String PLAYER_PROP_RECONNECT_TOKEN = "reconnectToken";
    public static final String PLAYER_PROP_UDP_TOKEN = "udpToken";

    private final PasswordHasher passwordHasher = new PasswordHasher();
    private final ConcurrentHashMap<Long, DrawingRoom> roomsById = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> roomIdsByLowerName = new ConcurrentHashMap<>();

    private volatile DatabaseManager databaseManager;
    private volatile RoomRepository roomRepository;
    private volatile CanvasSnapshotRepository snapshotRepository;
    private volatile PersistenceWorker persistenceWorker;

    /**
     * Initializes H2/MySQL persistence and restores saved rooms into TenIO.
     */
    public synchronized void initialize(DrawServerConfiguration config, ServerApi api) {
        if (databaseManager != null) {
            return;
        }
        String jdbcUrl = config != null
                ? config.getJdbcUrl()
                : "jdbc:h2:file:./data/teniodraw;MODE=MySQL;DATABASE_TO_LOWER=TRUE";
        String username = config != null ? config.getDbUsername() : "sa";
        String password = config != null ? config.getDbPassword() : "";

        databaseManager = new DatabaseManager(jdbcUrl, username, password);
        roomRepository = new JdbcRoomRepository(databaseManager.getDataSource());
        snapshotRepository = new JdbcCanvasSnapshotRepository(databaseManager.getDataSource());
        persistenceWorker = new PersistenceWorker(roomRepository, snapshotRepository);

        restorePersistedRooms(api);
    }

    private void restorePersistedRooms(ServerApi api) {
        List<PersistedRoom> persisted = roomRepository.findAll();
        long maxId = 0L;
        for (PersistedRoom row : persisted) {
            maxId = Math.max(maxId, row.id());
            DrawingRoom room = new DrawingRoom(row.id(), passwordHasher);

            Optional<PersistedSnapshot> snapOpt = snapshotRepository.findByRoomId(row.id());
            if (snapOpt.isPresent()) {
                PersistedSnapshot snap = snapOpt.get();
                try {
                    room.getCanvasState().restoreSnapshot(snap.seq(), snap.rleData());
                } catch (IllegalArgumentException exception) {
                    error(exception, "Corrupted snapshot for room ", row.id(), "; starting blank canvas");
                }
            }

            InitialRoomSetting setting = InitialRoomSetting.Builder.newInstance()
                    .setName(row.name())
                    .setMaxParticipants(row.maxPlayers())
                    .setRoomRemoveMode(RoomRemoveMode.NEVER_REMOVE)
                    .setActivated(true)
                    .build();

            Room added = api.addRoom(room, setting, null);
            if (added != null) {
                // Apply password hash & owner AFTER api.addRoom so InitialRoomSetting(password=null) cannot clear it.
                room.setPasswordHash(row.passwordHash());
                room.setOwnerIdentity(row.ownerName());
                roomsById.put(room.getId(), room);
                roomIdsByLowerName.put(row.name().toLowerCase(), room.getId());
            }
        }

        // Ensure Room.ID_COUNTER stays strictly above any restored DB room ID.
        long targetNextId = maxId + 1L;
        Room.ID_COUNTER.updateAndGet(current -> Math.max(current, targetNextId));

        // Create a default public room if none exist yet.
        if (roomsById.isEmpty()) {
            createRoom(api, "Lobby Canvas", null, 16, null);
        }
    }

    /**
     * Creates a new public or password-protected {@link DrawingRoom}, registers it with TenIO,
     * and persists it asynchronously.
     *
     * @return created {@link DrawingRoom}, or {@link Optional#empty()} if the room name is taken
     */
    public Optional<DrawingRoom> createRoom(ServerApi api, String roomName, String plaintextPassword,
            int maxPlayers, Player owner) {
        String lowerName = roomName.toLowerCase();
        DrawingRoom room = new DrawingRoom(passwordHasher);
        if (roomIdsByLowerName.putIfAbsent(lowerName, room.getId()) != null) {
            return Optional.empty();
        }

        InitialRoomSetting setting = InitialRoomSetting.Builder.newInstance()
                .setName(roomName)
                .setMaxParticipants(maxPlayers)
                .setRoomRemoveMode(RoomRemoveMode.NEVER_REMOVE)
                .setActivated(true)
                .build();

        Room added = api.addRoom(room, setting, owner);
        if (added == null) {
            roomIdsByLowerName.remove(lowerName, room.getId());
            return Optional.empty();
        }

        // Apply PBKDF2 password hash AFTER api.addRoom so InitialRoomSetting(password=null) cannot overwrite it.
        if (plaintextPassword != null && !plaintextPassword.isEmpty()) {
            room.setPassword(plaintextPassword);
        }
        if (owner != null) {
            room.setOwnerIdentity(owner.getIdentity());
        }

        roomsById.put(room.getId(), room);
        if (isInfoEnabled()) {
            info("ROOM CREATE", buildgen("room=", room.getId(), " owner=",
                    owner == null ? "<server>" : owner.getIdentity(), " capacity=", maxPlayers,
                    " protected=", !room.isPublic()));
        }
        if (persistenceWorker != null) {
            persistenceWorker.saveRoomAsync(room);
        }
        return Optional.of(room);
    }

    public Optional<DrawingRoom> getRoomById(long roomId) {
        return Optional.ofNullable(roomsById.get(roomId));
    }

    public Collection<DrawingRoom> getAllRooms() {
        return roomsById.values();
    }

    public List<RoomSummary> getRoomSummaries() {
        List<RoomSummary> summaries = new ArrayList<>(roomsById.size());
        for (DrawingRoom room : roomsById.values()) {
            summaries.add(room.toSummary());
        }
        summaries.sort(Comparator.comparingLong(RoomSummary::id));
        return summaries;
    }

    public PasswordHasher getPasswordHasher() {
        return passwordHasher;
    }

    public PersistenceWorker getPersistenceWorker() {
        return persistenceWorker;
    }

    /**
     * Flushes all dirty canvas snapshots and closes the database pool.
     */
    public synchronized void shutdown() {
        if (persistenceWorker != null) {
            persistenceWorker.flushAndShutdown(roomsById.values());
            persistenceWorker = null;
        }
        if (databaseManager != null) {
            databaseManager.close();
            databaseManager = null;
        }
        roomsById.clear();
        roomIdsByLowerName.clear();
    }
}

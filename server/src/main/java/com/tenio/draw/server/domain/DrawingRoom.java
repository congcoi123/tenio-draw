package com.tenio.draw.server.domain;

import com.tenio.core.entity.Player;
import com.tenio.core.entity.define.result.PlayerJoinedRoomResult;
import com.tenio.core.entity.implement.DefaultRoom;
import com.tenio.core.exception.PlayerJoinedRoomException;
import com.tenio.draw.server.security.PasswordHasher;
import com.tenio.draw.shared.model.DrawingTool;
import com.tenio.draw.shared.model.RoomSummary;
import com.tenio.draw.shared.model.UserPresence;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Custom TenIO {@link DefaultRoom} subclass that owns:
 * <ul>
 *   <li>Salted PBKDF2-SHA256 room password hash (never stores plaintext passwords).</li>
 *   <li>Authoritative {@link RoomCanvasState}.</li>
 *   <li>Per-participant {@link PlayerToolState} presence map.</li>
 * </ul>
 */
public final class DrawingRoom extends DefaultRoom {

    private final PasswordHasher passwordHasher;
    private final RoomCanvasState canvasState;
    private final ConcurrentHashMap<String, PlayerToolState> toolStates = new ConcurrentHashMap<>();
    private volatile String passwordHash;
    private volatile String ownerIdentity;

    /**
     * Creates a new room with an auto-generated TenIO room ID.
     */
    public DrawingRoom(PasswordHasher passwordHasher) {
        super();
        this.passwordHasher = passwordHasher;
        this.canvasState = new RoomCanvasState();
    }

    /**
     * Creates a room with a persisted database ID (used on server startup restoration).
     */
    public DrawingRoom(long persistedId, PasswordHasher passwordHasher) {
        super(persistedId);
        this.passwordHasher = passwordHasher;
        this.canvasState = new RoomCanvasState();
    }

    /**
     * Returns the stored PBKDF2 password hash, or {@code null} for public rooms.
     */
    public String getPasswordHash() {
        return passwordHash;
    }

    /**
     * Sets a pre-computed PBKDF2 password hash (e.g., loaded from H2).
     */
    public void setPasswordHash(String hash) {
        this.passwordHash = (hash == null || hash.isEmpty()) ? null : hash;
    }

    /**
     * Returns the current room owner display name (may be {@code null} if empty).
     */
    public String getOwnerIdentity() {
        return ownerIdentity;
    }

    /**
     * Sets the persisted/active room owner display name.
     */
    public void setOwnerIdentity(String ownerIdentity) {
        this.ownerIdentity = ownerIdentity;
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public void setPassword(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            this.passwordHash = null;
        } else {
            this.passwordHash = passwordHasher.hash(plaintext);
        }
        // Never pass plaintext to DefaultRoom's field.
    }

    @Override
    public boolean isPublic() {
        return passwordHash == null;
    }

    /**
     * Verifies a candidate plaintext password in constant time.
     */
    public boolean verifyPassword(String candidate) {
        if (passwordHash == null) {
            return true;
        }
        return passwordHasher.verify(candidate, passwordHash);
    }

    @Override
    public synchronized void addPlayer(Player player, String password, boolean asSpectator, int targetSlot) {
        if (passwordHash != null && !passwordHasher.verify(password, passwordHash)) {
            throw new PlayerJoinedRoomException(
                    "Invalid room password for player: " + player.getIdentity(),
                    PlayerJoinedRoomResult.INVALID_CREDENTIALS);
        }
        // Delegate to DefaultRoom with null password since we already validated the PBKDF2 hash.
        super.addPlayer(player, null, asSpectator, targetSlot);
        toolStates.computeIfAbsent(player.getIdentity(), PlayerToolState::new).setOnline(true);
        if (ownerIdentity == null) {
            ownerIdentity = player.getIdentity();
            setOwner(player);
        }
    }

    @Override
    public synchronized void removePlayer(Player player) {
        super.removePlayer(player);
        toolStates.remove(player.getIdentity());
        canvasState.clearAuthorState(player.getIdentity());

        if (player.getIdentity().equals(ownerIdentity)) {
            List<Player> remaining = getSnapshotPlayersList();
            if (!remaining.isEmpty()) {
                Player nextOwner = remaining.get(0);
                ownerIdentity = nextOwner.getIdentity();
                setOwner(nextOwner);
            } else {
                ownerIdentity = null;
                setOwner(null);
            }
        }
    }

    /**
     * Returns the authoritative canvas state owned by this room.
     */
    public RoomCanvasState getCanvasState() {
        return canvasState;
    }

    /**
     * Updates a participant's tool selection.
     */
    public void updatePlayerTool(String playerName, DrawingTool tool, int colorIndex, int brushSize) {
        PlayerToolState state = toolStates.computeIfAbsent(playerName, PlayerToolState::new);
        state.updateTool(tool, colorIndex, brushSize);
    }

    /**
     * Marks a participant's online/reconnecting status without removing them from the room.
     */
    public void setPlayerOnline(String playerName, boolean online) {
        PlayerToolState state = toolStates.get(playerName);
        if (state != null) {
            state.setOnline(online);
        }
    }

    /**
     * Returns an immutable snapshot of all user presences in this room.
     */
    public List<UserPresence> getUserPresences() {
        List<Player> players = getSnapshotPlayersList();
        List<UserPresence> result = new ArrayList<>(players.size());
        for (Player player : players) {
            PlayerToolState state = toolStates.computeIfAbsent(player.getIdentity(), PlayerToolState::new);
            result.add(state.toPresence());
        }
        return result;
    }

    /**
     * Returns an immutable room summary for the room browser.
     */
    public RoomSummary toSummary() {
        return new RoomSummary(
                getId(),
                getName(),
                getSnapshotPlayerCount(),
                getMaxParticipants(),
                !isPublic());
    }
}

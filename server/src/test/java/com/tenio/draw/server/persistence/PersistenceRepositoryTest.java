package com.tenio.draw.server.persistence;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tenio.draw.server.domain.RoomCanvasState;
import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.OpType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PersistenceRepositoryTest {

  @Test
  void h2MigrationsAndRepositoriesPersistAndRestoreRoomsAndSnapshots() {
    String url = "jdbc:h2:mem:draw_test_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
    try (DatabaseManager db = new DatabaseManager(url, "sa", "")) {
      RoomRepository roomRepo = new JdbcRoomRepository(db.getDataSource());
      CanvasSnapshotRepository snapRepo = new JdbcCanvasSnapshotRepository(db.getDataSource());

      PersistedRoom room = new PersistedRoom(101L, "Studio", "hashed:pw", 12, "alice", 1000L, 1000L);
      roomRepo.save(room);

      List<PersistedRoom> all = roomRepo.findAll();
      assertEquals(1, all.size());
      assertEquals("Studio", all.get(0).name());
      assertEquals("hashed:pw", all.get(0).passwordHash());

      RoomCanvasState canvas = new RoomCanvasState();
      canvas.applyOperation(new DrawingOp(0, 1L, "alice", OpType.STROKE_SEGMENT, 10, 10, 500, 300, 4, 8));
      RoomCanvasState.SnapshotData snap = canvas.captureSnapshot();

      snapRepo.save(new PersistedSnapshot(
          101L, snap.seq(), snap.width(), snap.height(), snap.rleBytes(), snap.crc32(), 2000L));

      Optional<PersistedSnapshot> loaded = snapRepo.findByRoomId(101L);
      assertTrue(loaded.isPresent());
      assertEquals(snap.seq(), loaded.get().seq());
      assertEquals(snap.crc32(), loaded.get().crc32());
      assertArrayEquals(snap.rleBytes(), loaded.get().rleData());

      // Restore into fresh RoomCanvasState and verify identical CRC32
      RoomCanvasState restored = new RoomCanvasState();
      restored.restoreSnapshot(loaded.get().seq(), loaded.get().rleData());
      assertEquals(snap.crc32(), restored.getCurrentCrc32());
    }
  }
}

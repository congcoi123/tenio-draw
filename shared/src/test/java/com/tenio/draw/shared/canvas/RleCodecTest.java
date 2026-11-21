package com.tenio.draw.shared.canvas;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RleCodecTest {

  @Test
  void blankFullCanvasCompressesCompactlyAndRoundTrips() {
    CanvasBuffer buffer = new CanvasBuffer();
    byte[] encoded = RleCodec.encode(buffer.getPixels());
    assertTrue(encoded.length < 10_000, "Blank 1280x720 canvas should compress under 10 KiB");
    byte[] decoded = RleCodec.decode(encoded, CanvasConfig.PIXEL_COUNT);
    assertArrayEquals(buffer.getPixels(), decoded);
  }

  @Test
  void drawnCanvasRoundTripsExactly() {
    CanvasBuffer buffer = new CanvasBuffer();
    CanvasRasterizer rasterizer = new CanvasRasterizer();
    rasterizer.drawSegment(buffer, 0, 0, 1279, 719, (byte) 5, 12);
    rasterizer.floodFill(buffer, 100, 500, (byte) 14);

    byte[] encoded = RleCodec.encode(buffer.getPixels());
    byte[] decoded = RleCodec.decode(encoded, CanvasConfig.PIXEL_COUNT);
    assertArrayEquals(buffer.getPixels(), decoded);
  }

  @Test
  void malformedRleIsRejected() {
    assertThrows(IllegalArgumentException.class, () -> RleCodec.decode(new byte[] {1}, 1));
    assertThrows(IllegalArgumentException.class, () -> RleCodec.decode(new byte[] {0, 1}, 1));
    assertThrows(IllegalArgumentException.class, () -> RleCodec.decode(new byte[] {5, 1}, 3));
    assertThrows(IllegalArgumentException.class, () -> RleCodec.decode(new byte[] {2, 1}, 5));
  }
}

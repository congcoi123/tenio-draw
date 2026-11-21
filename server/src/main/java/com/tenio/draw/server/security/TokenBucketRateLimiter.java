package com.tenio.draw.server.security;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player token-bucket rate limiter protecting the server from message flooding.
 */
public final class TokenBucketRateLimiter {

  private final ConcurrentHashMap<String, Bucket> drawBuckets = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, Bucket> fillBuckets = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, Bucket> clearBuckets = new ConcurrentHashMap<>();

  /** Allows up to 120 draw segments/sec with burst of 180. */
  public boolean allowDraw(String playerId) {
    return allow(drawBuckets, playerId, 180.0, 120.0);
  }

  /** Allows up to 3 flood fills/sec with burst of 5. */
  public boolean allowFill(String playerId) {
    return allow(fillBuckets, playerId, 5.0, 3.0);
  }

  /** Allows up to 1 canvas clear every 2 seconds (burst 2). */
  public boolean allowClear(String playerId) {
    return allow(clearBuckets, playerId, 2.0, 0.5);
  }

  /** Cleans up buckets when a player disconnects permanently. */
  public void removePlayer(String playerId) {
    if (playerId != null) {
      drawBuckets.remove(playerId);
      fillBuckets.remove(playerId);
      clearBuckets.remove(playerId);
    }
  }

  private boolean allow(
      ConcurrentHashMap<String, Bucket> map, String key, double capacity, double refillPerSecond) {
    Bucket bucket = map.computeIfAbsent(key, ignored -> new Bucket(capacity, refillPerSecond));
    return bucket.tryConsume();
  }

  private static final class Bucket {
    private final double capacity;
    private final double refillPerNano;
    private double tokens;
    private long lastRefillNanos;

    private Bucket(double capacity, double refillPerSecond) {
      this.capacity = capacity;
      this.refillPerNano = refillPerSecond / 1_000_000_000.0;
      this.tokens = capacity;
      this.lastRefillNanos = System.nanoTime();
    }

    private synchronized boolean tryConsume() {
      long now = System.nanoTime();
      long elapsed = now - lastRefillNanos;
      if (elapsed > 0) {
        tokens = Math.min(capacity, tokens + elapsed * refillPerNano);
        lastRefillNanos = now;
      }
      if (tokens >= 1.0) {
        tokens -= 1.0;
        return true;
      }
      return false;
    }
  }
}

package com.tenio.draw.server.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PasswordHasherTest {

  @Test
  void hashesWithUniqueSaltAndVerifiesCorrectly() {
    PasswordHasher hasher = new PasswordHasher();
    String hash1 = hasher.hash("s3cr3t!");
    String hash2 = hasher.hash("s3cr3t!");

    assertNotEquals(hash1, hash2);
    assertFalse(hash1.contains("s3cr3t!"));
    assertTrue(hasher.verify("s3cr3t!", hash1));
    assertTrue(hasher.verify("s3cr3t!", hash2));
    assertFalse(hasher.verify("wrong", hash1));
    assertFalse(hasher.verify(null, hash1));
    assertFalse(hasher.verify("s3cr3t!", "malformed"));
  }
}

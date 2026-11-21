package com.tenio.draw.server;

import com.tenio.core.ApplicationLauncher;
import com.tenio.core.bootstrap.annotation.Bootstrap;

/**
 * Entry point for the TenIO Multiplayer Online Drawing Server.
 */
@Bootstrap
public final class DrawServerApplication {

  private DrawServerApplication() {
  }

  /**
   * Starts the TenIO server using the XML configuration path passed as {@code args[0]},
   * or falls back to {@code configuration.xml} on the classpath/working directory.
   */
  public static void main(String[] args) {
    String[] effectiveArgs = (args != null && args.length > 0)
        ? args
        : new String[] {"configuration.xml"};
    ApplicationLauncher.run(DrawServerApplication.class, effectiveArgs);
  }
}

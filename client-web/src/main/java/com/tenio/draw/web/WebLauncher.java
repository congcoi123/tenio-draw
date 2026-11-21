package com.tenio.draw.web;

import com.github.xpenatan.gdx.teavm.backends.web.WebApplication;
import com.github.xpenatan.gdx.teavm.backends.web.WebApplicationConfiguration;
import com.tenio.draw.client.DrawGame;

/**
 * TeaVM browser entry point for the TenIO Multiplayer Drawing Application.
 */
public final class WebLauncher {

  private WebLauncher() {
  }

  public static void main(String[] args) {
    WebApplicationConfiguration config = new WebApplicationConfiguration("canvas");
    // 0x0 tells gdx-teavm to fill the browser viewport and resize dynamically.
    config.width = 0;
    config.height = 0;
    config.usePhysicalPixels = true;
    config.showDownloadLogs = false;
    new WebApplication(new DrawGame(new WebNetworkTransport()), config);
  }
}

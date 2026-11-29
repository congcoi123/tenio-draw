package com.tenio.draw.desktop;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.tenio.draw.client.DrawGame;

/**
 * Desktop LWJGL3 entry point for the TenIO Multiplayer Drawing Application.
 */
public final class DesktopLauncher {

    private DesktopLauncher() {
    }

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("TenIO Collaborative Draw (Desktop)");
        config.setWindowedMode(1280, 720);
        config.setWindowSizeLimits(960, 540, -1, -1);
        config.useVsync(true);
        config.setForegroundFPS(60);

        new Lwjgl3Application(new DrawGame(new DesktopNetworkTransport()), config);
    }
}

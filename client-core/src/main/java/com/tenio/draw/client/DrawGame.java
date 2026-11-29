package com.tenio.draw.client;

import com.badlogic.gdx.Game;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.tenio.draw.client.net.NetworkClient;
import com.tenio.draw.client.net.NetworkTransport;
import com.tenio.draw.client.screen.CanvasScreen;
import com.tenio.draw.client.screen.LobbyScreen;
import com.tenio.draw.client.screen.LoginScreen;
import com.tenio.draw.client.ui.ProgrammaticSkinFactory;
import com.tenio.draw.shared.model.UserPresence;

import java.util.List;

/**
 * Shared LibGDX {@link Game} root used identically by both Desktop (LWJGL3) and Web (TeaVM) launchers.
 *
 * <p>Owns the programmatic {@link ProgrammaticSkinFactory.ManagedSkin}, the {@link NetworkClient},
 * and disposes every previous {@link Screen} immediately on transition to prevent GPU memory leaks.
 */
public final class DrawGame extends Game {

    private final NetworkClient networkClient;
    private ProgrammaticSkinFactory.ManagedSkin managedSkin;

    public DrawGame(NetworkTransport transport) {
        this.networkClient = new NetworkClient(transport);
    }

    @Override
    public void create() {
        this.managedSkin = ProgrammaticSkinFactory.create();
        openLogin();
    }

    public Skin getSkin() {
        return managedSkin.skin();
    }

    public ProgrammaticSkinFactory.ManagedSkin getManagedSkin() {
        return managedSkin;
    }

    public NetworkClient getNetworkClient() {
        return networkClient;
    }

    public void openLogin() {
        switchScreen(new LoginScreen(this));
    }

    public void openLobby() {
        switchScreen(new LobbyScreen(this));
    }

    public void openCanvas(long roomId, String roomName, String ownerName, List<UserPresence> users) {
        switchScreen(new CanvasScreen(this, roomId, roomName, ownerName, users));
    }

    private void switchScreen(Screen next) {
        Screen previous = getScreen();
        setScreen(next);
        if (previous != null) {
            previous.dispose();
        }
    }

    @Override
    public void dispose() {
        // Disconnect must not trigger a screen transition while graphics resources are being disposed.
        networkClient.setListener(null);
        networkClient.disconnect();
        Screen current = getScreen();
        setScreen(null);
        if (current != null) {
            current.dispose();
        }
        if (managedSkin != null) {
            managedSkin.dispose();
        }
    }
}

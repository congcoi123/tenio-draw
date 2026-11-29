package com.tenio.draw.client.screen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.viewport.ExtendViewport;
import com.tenio.draw.client.DrawGame;
import com.tenio.draw.client.net.ConnectionStatus;
import com.tenio.draw.client.net.NetworkClient;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import com.tenio.client.data.DataMap;

/**
 * Entry screen where users enter a unique display name and server endpoint to connect.
 */
public final class LoginScreen extends ScreenAdapter implements NetworkClient.ClientEventListener {

    private static final float VIRTUAL_WIDTH = 1920f;
    private static final float VIRTUAL_HEIGHT = 1080f;

    private final DrawGame game;
    private final Stage stage;
    private final TextField nameField;
    private final TextField hostField;
    private final TextField portField;
    private final TextButton connectButton;
    private final Label statusLabel;

    public LoginScreen(DrawGame game) {
        this.game = game;
        this.stage = new Stage(new ExtendViewport(VIRTUAL_WIDTH, VIRTUAL_HEIGHT));

        Table root = new Table();
        root.setFillParent(true);
        stage.addActor(root);

        Table card = new Table(game.getSkin());
        card.setBackground("panel");
        card.pad(36f);

        Label title = new Label("TenIO Collaborative Draw", game.getSkin(), "title");
        title.setFontScale(1.5f);
        Label subtitle = new Label("Real-time Multiplayer Canvas (Desktop & Web)", game.getSkin(), "muted");

        nameField = new TextField("", game.getSkin());
        nameField.setMessageText("Enter unique display name (2-24 chars)");
        nameField.setMaxLength(24);

        hostField = new TextField("localhost", game.getSkin());
        hostField.setMessageText("Server host");

        portField = new TextField(String.valueOf(game.getNetworkClient().getDefaultPort()), game.getSkin());
        portField.setMessageText("Port");

        connectButton = new TextButton("Connect", game.getSkin());
        connectButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                attemptConnect();
            }
        });

        statusLabel = new Label("Ready to connect", game.getSkin(), "muted");
        statusLabel.setWrap(true);

        card.add(title).colspan(2).padBottom(8f).row();
        card.add(subtitle).colspan(2).padBottom(28f).row();

        card.add(new Label("Display Name:", game.getSkin())).left().padRight(14f).padBottom(14f);
        card.add(nameField).width(380f).height(46f).padBottom(14f).row();

        card.add(new Label("Server Host:", game.getSkin())).left().padRight(14f).padBottom(14f);
        card.add(hostField).width(380f).height(46f).padBottom(14f).row();

        card.add(new Label("Server Port:", game.getSkin())).left().padRight(14f).padBottom(24f);
        card.add(portField).width(380f).height(46f).padBottom(24f).row();

        card.add(connectButton).colspan(2).width(240f).height(50f).padBottom(18f).row();
        card.add(statusLabel).colspan(2).width(500f).center();

        root.add(card);
    }

    private void attemptConnect() {
        String displayName = nameField.getText().trim();
        String host = hostField.getText().trim();
        if (displayName.length() < 2) {
            showError("Display name must be at least 2 characters.");
            return;
        }
        if (host.isEmpty()) {
            showError("Server host is required.");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port <= 0 || port > 65535) {
                showError("Port must be between 1 and 65535.");
                return;
            }
        } catch (NumberFormatException exception) {
            showError("Invalid port number.");
            return;
        }

        connectButton.setDisabled(true);
        statusLabel.setStyle(game.getSkin().get("muted", Label.LabelStyle.class));
        statusLabel.setText("Connecting to " + host + ":" + port + "...");
        game.getNetworkClient().connectAndLogin(host, port, displayName);
    }

    private void showError(String message) {
        statusLabel.setStyle(game.getSkin().get("error", Label.LabelStyle.class));
        statusLabel.setText(message == null ? "Connection error" : message);
        connectButton.setDisabled(false);
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(stage);
        game.getNetworkClient().setListener(this);
        connectButton.setDisabled(false);
    }

    @Override
    public void render(float delta) {
        game.getNetworkClient().update(delta);
        if (game.getScreen() != this) {
            return;
        }
        Gdx.gl.glClearColor(0.059f, 0.090f, 0.165f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        stage.act(delta);
        stage.draw();
    }

    @Override
    public void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
    }

    @Override
    public void onStatusChanged(ConnectionStatus status, String detail) {
        if (status == ConnectionStatus.DISCONNECTED) {
            showError(detail);
        } else {
            statusLabel.setStyle(game.getSkin().get("muted", Label.LabelStyle.class));
            statusLabel.setText(detail != null ? detail : status.label());
        }
    }

    @Override
    public void onMessageReceived(DataMap message, boolean fromUdp) {
        if (message.getByte(ProtocolKeys.OP) == OpCode.LOGIN_RES) {
            if (message.getBoolean(ProtocolKeys.OK)) {
                game.openLobby();
            } else {
                showError(message.getString(ProtocolKeys.MSG));
            }
        }
    }

    @Override
    public void dispose() {
        stage.dispose();
    }
}

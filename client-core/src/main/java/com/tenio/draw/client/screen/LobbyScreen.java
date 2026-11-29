package com.tenio.draw.client.screen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.viewport.ExtendViewport;
import com.tenio.draw.client.DrawGame;
import com.tenio.draw.client.net.ConnectionStatus;
import com.tenio.draw.client.net.NetworkClient;
import com.tenio.draw.shared.model.DrawingTool;
import com.tenio.draw.shared.model.RoomSummary;
import com.tenio.draw.shared.model.UserPresence;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import com.tenio.client.data.DataArray;
import com.tenio.client.data.DataMap;

import java.util.ArrayList;
import java.util.List;

/**
 * Room browser screen allowing users to view public/private rooms, create new rooms,
 * and join existing rooms (with a password dialog when protected).
 */
public final class LobbyScreen extends ScreenAdapter implements NetworkClient.ClientEventListener {

    private static final float VIRTUAL_WIDTH = 1920f;
    private static final float VIRTUAL_HEIGHT = 1080f;

    private final DrawGame game;
    private final Stage stage;
    private final Label userLabel;
    private final Label connectionLabel;
    private final Label feedbackLabel;
    private final Table roomListTable;
    private ConnectionStatus lastStatus;

    public LobbyScreen(DrawGame game) {
        this.game = game;
        this.stage = new Stage(new ExtendViewport(VIRTUAL_WIDTH, VIRTUAL_HEIGHT));

        Table root = new Table();
        root.setFillParent(true);
        root.pad(32f);
        stage.addActor(root);

        // Top bar
        Table header = new Table(game.getSkin());
        header.setBackground("panel");
        header.pad(16f, 24f, 16f, 24f);

        Label title = new Label("Drawing Rooms", game.getSkin(), "title");
        title.setFontScale(1.35f);
        userLabel = new Label("User: " + game.getNetworkClient().getDisplayName(), game.getSkin());
        connectionLabel = new Label(game.getNetworkClient().getTransportBadge(), game.getSkin(), "success");

        TextButton refreshBtn = new TextButton("Refresh", game.getSkin(), "secondary");
        refreshBtn.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                game.getNetworkClient().sendRoomListRequest();
            }
        });

        TextButton createBtn = new TextButton("+ Create Room", game.getSkin());
        createBtn.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                showCreateRoomDialog();
            }
        });

        TextButton logoutBtn = new TextButton("Disconnect", game.getSkin(), "danger");
        logoutBtn.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                game.getNetworkClient().disconnect();
                game.openLogin();
            }
        });

        header.add(title).left().expandX();
        header.add(userLabel).padRight(24f);
        header.add(connectionLabel).padRight(24f);
        header.add(refreshBtn).padRight(12f).height(44f);
        header.add(createBtn).padRight(12f).height(44f);
        header.add(logoutBtn).height(44f);

        roomListTable = new Table(game.getSkin());
        roomListTable.top().pad(16f);
        ScrollPane scrollPane = new ScrollPane(roomListTable, game.getSkin());
        scrollPane.setFadeScrollBars(false);

        feedbackLabel = new Label("", game.getSkin(), "error");

        root.add(header).growX().padBottom(20f).row();
        root.add(scrollPane).grow().padBottom(12f).row();
        root.add(feedbackLabel).left();
    }

    static List<UserPresence> parseUsers(DataArray arr) {
        List<UserPresence> users = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.size(); i++) {
                DataMap u = arr.getMap(i);
                DrawingTool tool = DrawingTool.fromCode(u.getByte(ProtocolKeys.TOOL));
                users.add(new UserPresence(
                        u.getString(ProtocolKeys.NAME),
                        tool != null ? tool : DrawingTool.PEN,
                        u.getInteger(ProtocolKeys.COLOR),
                        u.getInteger(ProtocolKeys.BRUSH_SIZE),
                        u.getBoolean(ProtocolKeys.ONLINE)));
            }
        }
        return users;
    }

    private void populateRooms(List<RoomSummary> rooms) {
        roomListTable.clearChildren();

        roomListTable.add(new Label("Room Name", game.getSkin(), "muted")).left().expandX().padBottom(12f);
        roomListTable.add(new Label("Players", game.getSkin(), "muted")).width(140f).center().padBottom(12f);
        roomListTable.add(new Label("Access", game.getSkin(), "muted")).width(160f).center().padBottom(12f);
        roomListTable.add(new Label("Action", game.getSkin(), "muted")).width(160f).center().padBottom(12f).row();

        if (rooms.isEmpty()) {
            roomListTable.add(new Label("No rooms available. Create one to start drawing!",
                    game.getSkin(), "muted")).colspan(4).padTop(24f);
            return;
        }

        for (RoomSummary room : rooms) {
            Table rowCard = new Table(game.getSkin());
            rowCard.setBackground("panel");
            rowCard.pad(14f, 20f, 14f, 20f);

            rowCard.add(new Label(room.name(), game.getSkin())).left().expandX();
            rowCard.add(new Label(room.playerCount() + " / " + room.maxPlayers(), game.getSkin()))
                    .width(140f).center();
            rowCard.add(new Label(room.passwordProtected() ? "Private" : "Public", game.getSkin(),
                    room.passwordProtected() ? "error" : "success"))
                    .width(160f).center();

            TextButton joinBtn = new TextButton("Join", game.getSkin());
            joinBtn.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    feedbackLabel.setText("");
                    if (room.passwordProtected()) {
                        showPasswordDialog(room);
                    } else {
                        game.getNetworkClient().sendJoinRoom(room.id(), null);
                    }
                }
            });
            rowCard.add(joinBtn).width(140f).height(40f);

            roomListTable.add(rowCard).colspan(4).growX().padBottom(10f).row();
        }
    }

    private void showCreateRoomDialog() {
        TextField roomNameField = new TextField("", game.getSkin());
        roomNameField.setMessageText("Room name (2-40 chars)");
        roomNameField.setMaxLength(40);

        TextField passwordField = new TextField("", game.getSkin());
        passwordField.setMessageText("Optional password (blank = public)");
        passwordField.setPasswordMode(true);
        passwordField.setPasswordCharacter('*');
        passwordField.setMaxLength(64);

        TextField maxPlayersField = new TextField("12", game.getSkin());

        Dialog dialog = new Dialog("Create Drawing Room", game.getSkin()) {
            @Override
            protected void result(Object object) {
                if (Boolean.TRUE.equals(object)) {
                    String name = roomNameField.getText().trim();
                    if (name.length() < 2) {
                        feedbackLabel.setText("Room name must be at least 2 characters.");
                        return;
                    }
                    int maxPlayers = 12;
                    try {
                        maxPlayers = Integer.parseInt(maxPlayersField.getText().trim());
                    } catch (NumberFormatException ignored) {
                        // Keep default 12
                    }
                    game.getNetworkClient().sendCreateRoom(name, passwordField.getText(), maxPlayers);
                }
            }
        };

        Table content = dialog.getContentTable();
        content.pad(20f);
        content.add(new Label("Room Name:", game.getSkin())).left().padRight(12f).padBottom(12f);
        content.add(roomNameField).width(340f).height(42f).padBottom(12f).row();
        content.add(new Label("Password:", game.getSkin())).left().padRight(12f).padBottom(12f);
        content.add(passwordField).width(340f).height(42f).padBottom(12f).row();
        content.add(new Label("Max Players:", game.getSkin())).left().padRight(12f);
        content.add(maxPlayersField).width(120f).height(42f).left();

        dialog.button("Cancel", false);
        dialog.button("Create", true);
        dialog.show(stage);
    }

    private void showPasswordDialog(RoomSummary room) {
        TextField passwordField = new TextField("", game.getSkin());
        passwordField.setMessageText("Enter room password");
        passwordField.setPasswordMode(true);
        passwordField.setPasswordCharacter('*');

        Dialog dialog = new Dialog("Private Room: " + room.name(), game.getSkin()) {
            @Override
            protected void result(Object object) {
                if (Boolean.TRUE.equals(object)) {
                    game.getNetworkClient().sendJoinRoom(room.id(), passwordField.getText());
                }
            }
        };

        Table content = dialog.getContentTable();
        content.pad(20f);
        content.add(new Label("Password:", game.getSkin())).padRight(12f);
        content.add(passwordField).width(320f).height(42f);

        dialog.button("Cancel", false);
        dialog.button("Join", true);
        dialog.show(stage);
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(stage);
        game.getNetworkClient().setListener(this);
        userLabel.setText("User: " + game.getNetworkClient().getDisplayName());
        connectionLabel.setText(game.getNetworkClient().getTransportBadge());
        lastStatus = game.getNetworkClient().getStatus();
        game.getNetworkClient().sendRoomListRequest();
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
        boolean connected = status == ConnectionStatus.CONNECTED && lastStatus != status;
        lastStatus = status;
        String badge = game.getNetworkClient().getTransportBadge();
        connectionLabel.setText(badge);
        if (status == ConnectionStatus.DISCONNECTED) {
            game.openLogin();
        } else if (connected) {
            feedbackLabel.setText("");
            game.getNetworkClient().sendRoomListRequest();
        } else if (detail != null && !detail.equals(badge)) {
            feedbackLabel.setText(detail);
        }
    }

    @Override
    public void onMessageReceived(DataMap message, boolean fromUdp) {
        byte op = message.getByte(ProtocolKeys.OP);
        if (op == OpCode.ROOM_LIST_RES) {
            List<RoomSummary> list = new ArrayList<>();
            DataArray arr = message.getArray(ProtocolKeys.ROOMS);
            if (arr != null) {
                for (int i = 0; i < arr.size(); i++) {
                    DataMap m = arr.getMap(i);
                    list.add(new RoomSummary(
                            m.getLong(ProtocolKeys.ROOM_ID),
                            m.getString(ProtocolKeys.ROOM_NAME),
                            m.getInteger(ProtocolKeys.PLAYER_COUNT),
                            m.getInteger(ProtocolKeys.MAX_PLAYERS),
                            m.getBoolean(ProtocolKeys.PASSWORD)));
                }
            }
            populateRooms(list);
        } else if (op == OpCode.ROOM_JOIN_RES) {
            if (message.getBoolean(ProtocolKeys.OK)) {
                long roomId = message.getLong(ProtocolKeys.ROOM_ID);
                String roomName = message.getString(ProtocolKeys.ROOM_NAME);
                String ownerName = message.contains(ProtocolKeys.OWNER) ? message.getString(ProtocolKeys.OWNER) : null;
                List<UserPresence> users = parseUsers(message.getArray(ProtocolKeys.USERS));
                game.openCanvas(roomId, roomName, ownerName, users);
            } else {
                feedbackLabel.setText("Failed to join room: " + message.getString(ProtocolKeys.MSG));
            }
        } else if (op == OpCode.ERROR) {
            feedbackLabel.setText(message.getString(ProtocolKeys.MSG));
        }
    }

    @Override
    public void dispose() {
        stage.dispose();
    }
}

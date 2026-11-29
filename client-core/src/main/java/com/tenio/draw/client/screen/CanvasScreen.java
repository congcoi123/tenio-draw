package com.tenio.draw.client.screen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.ButtonGroup;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.viewport.ExtendViewport;
import com.tenio.draw.client.DrawGame;
import com.tenio.draw.client.net.ConnectionStatus;
import com.tenio.draw.client.net.NetworkClient;
import com.tenio.draw.client.state.PredictedCanvasController;
import com.tenio.draw.shared.canvas.CanvasConfig;
import com.tenio.draw.shared.canvas.ColorPalette;
import com.tenio.draw.shared.model.DrawingOp;
import com.tenio.draw.shared.model.DrawingTool;
import com.tenio.draw.shared.model.OpType;
import com.tenio.draw.shared.model.UserPresence;
import com.tenio.draw.shared.protocol.OpCode;
import com.tenio.draw.shared.protocol.ProtocolKeys;
import com.tenio.client.data.DataArray;
import com.tenio.client.data.DataMap;

import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Collaborative drawing workspace screen.
 *
 * <p>Separates UI layout ({@link ExtendViewport} targeting 1920x1080) from logical canvas
 * coordinates ({@code 1280x720}) using exact aspect-ratio-preserving projection, dirty-flagged
 * {@link Pixmap} → {@link Texture} uploads, and zero render-loop heap allocations.
 */
public final class CanvasScreen extends ScreenAdapter implements NetworkClient.ClientEventListener {

    private static final float VIRTUAL_WIDTH = 1920f;
    private static final float VIRTUAL_HEIGHT = 1080f;

    private final DrawGame game;
    private final long roomId;
    private final String roomName;
    private final Stage stage;
    private final Table root;
    private final SpriteBatch canvasBatch;
    private final Pixmap canvasPixmap;
    private final Texture canvasTexture;
    private final IntBuffer canvasPixelBuffer;
    private final Array<Texture> ownedSwatchTextures = new Array<>();
    private final PredictedCanvasController canvasController = new PredictedCanvasController();
    private final List<UserPresence> users = new ArrayList<>();
    // Reusable screen/canvas projection helpers (zero render-loop allocations)
    private final Rectangle canvasViewportRect = new Rectangle();
    private final Vector2 tmpPointer = new Vector2();
    // UI widgets
    private final Label connectionLabel;
    private final Label statusToastLabel;
    private final TextButton clearButton;
    private final Table userListTable;
    private final Table canvasPlaceholder;
    private String ownerName;
    // Local drawing state
    private DrawingTool activeTool = DrawingTool.PEN;
    private int activeColorIndex = CanvasConfig.DEFAULT_PEN_COLOR_INDEX;
    private int activeBrushSize = CanvasConfig.DEFAULT_BRUSH_SIZE;
    private boolean drawingStroke;
    private float bulkCooldown;
    private long pendingBulkOpId;
    private int lastCanvasX;
    private int lastCanvasY;

    public CanvasScreen(DrawGame game, long roomId, String roomName, String ownerName,
            List<UserPresence> initialUsers) {
        this.game = game;
        this.roomId = roomId;
        this.roomName = roomName;
        this.ownerName = ownerName;
        this.users.addAll(initialUsers);

        this.stage = new Stage(new ExtendViewport(VIRTUAL_WIDTH, VIRTUAL_HEIGHT));
        this.canvasBatch = new SpriteBatch();
        this.canvasPixmap = new Pixmap(CanvasConfig.CANVAS_WIDTH, CanvasConfig.CANVAS_HEIGHT, Pixmap.Format.RGBA8888);
        this.canvasPixmap.setColor(Color.WHITE);
        this.canvasPixmap.fill();
        this.canvasPixelBuffer = canvasPixmap.getPixels().order(ByteOrder.BIG_ENDIAN).asIntBuffer();
        this.canvasTexture = new Texture(canvasPixmap);
        this.canvasTexture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);

        this.canvasController.reset(game.getNetworkClient().getDisplayName());

        root = new Table();
        root.setFillParent(true);
        root.pad(12f);
        stage.addActor(root);

        // 1. Top bar
        Table topBar = new Table(game.getSkin());
        topBar.setBackground("panel");
        topBar.pad(10f, 18f, 10f, 18f);

        Label roomLabel = new Label("Room: " + roomName, game.getSkin(), "title");
        connectionLabel = new Label(game.getNetworkClient().getTransportBadge(), game.getSkin(), "success");
        statusToastLabel = new Label("Syncing canvas...", game.getSkin(), "muted");

        TextButton leaveBtn = new TextButton("Leave Room", game.getSkin(), "secondary");
        leaveBtn.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                game.getNetworkClient().sendLeaveRoom();
                game.openLobby();
            }
        });

        topBar.add(roomLabel).left().padRight(24f);
        topBar.add(statusToastLabel).left().expandX();
        topBar.add(connectionLabel).padRight(20f);
        topBar.add(leaveBtn).height(38f);

        // 2. Left toolbar (Tools + Brush Sizes + Color Palette + Clear)
        Table leftPanel = new Table(game.getSkin());
        leftPanel.setBackground("panel");
        leftPanel.top().pad(14f);

        leftPanel.add(new Label("Tools", game.getSkin(), "muted")).left().padBottom(8f).row();
        ButtonGroup<TextButton> toolGroup = new ButtonGroup<>();
        toolGroup.setMinCheckCount(1);
        toolGroup.setMaxCheckCount(1);

        for (DrawingTool tool : DrawingTool.values()) {
            TextButton btn = new TextButton(tool.displayName(), game.getSkin(), "secondary");
            btn.setChecked(tool == activeTool);
            btn.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    if (btn.isChecked()) {
                        activeTool = tool;
                        broadcastToolState();
                    }
                }
            });
            toolGroup.add(btn);
            leftPanel.add(btn).growX().height(40f).padBottom(6f).row();
        }

        leftPanel.add(new Label("Brush Size", game.getSkin(), "muted")).left().padTop(12f).padBottom(8f).row();
        ButtonGroup<TextButton> sizeGroup = new ButtonGroup<>();
        sizeGroup.setMinCheckCount(1);
        sizeGroup.setMaxCheckCount(1);

        Table sizeRow = new Table();
        for (int preset : CanvasConfig.BRUSH_SIZE_PRESETS) {
            TextButton sizeBtn = new TextButton(String.valueOf(preset), game.getSkin(), "secondary");
            sizeBtn.setChecked(preset == activeBrushSize);
            sizeBtn.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    if (sizeBtn.isChecked()) {
                        activeBrushSize = preset;
                        broadcastToolState();
                    }
                }
            });
            sizeGroup.add(sizeBtn);
            sizeRow.add(sizeBtn).width(44f).height(38f).pad(2f);
        }
        leftPanel.add(sizeRow).padBottom(14f).row();

        leftPanel.add(new Label("Color Palette", game.getSkin(), "muted")).left().padBottom(8f).row();
        Table paletteGrid = buildPaletteGrid();
        leftPanel.add(paletteGrid).padBottom(18f).row();

        clearButton = new TextButton("Clear Canvas", game.getSkin(), "danger");
        clearButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                showClearConfirmDialog();
            }
        });
        updateClearButtonAuthorization();
        leftPanel.add(clearButton).growX().height(42f).padTop(8f).row();

        // 3. Center workspace placeholder (measured each frame for exact aspect-ratio-preserving canvas rect)
        canvasPlaceholder = new Table();

        // 4. Right panel (Connected users + selected tool & color)
        Table rightPanel = new Table(game.getSkin());
        rightPanel.setBackground("panel");
        rightPanel.top().pad(14f);
        rightPanel.add(new Label("Connected Users", game.getSkin(), "muted")).left().padBottom(10f).row();

        userListTable = new Table(game.getSkin());
        userListTable.top().left();
        ScrollPane userScroll = new ScrollPane(userListTable, game.getSkin());
        userScroll.setFadeScrollBars(false);
        rightPanel.add(userScroll).grow();

        // Assemble main layout
        root.add(topBar).colspan(3).growX().padBottom(10f).row();
        root.add(leftPanel).width(260f).growY().padRight(10f);
        root.add(canvasPlaceholder).grow();
        root.add(rightPanel).width(280f).growY().padLeft(10f);

        rebuildUserListUi();
    }

    private static DrawingOp parseDrawingOp(DataMap m) {
        OpType type = OpType.fromCode(m.getByte(ProtocolKeys.OP_TYPE));
        return new DrawingOp(
                m.getLong(ProtocolKeys.SEQ),
                m.getLong(ProtocolKeys.CLIENT_OP_ID),
                m.getString(ProtocolKeys.NAME),
                type != null ? type : OpType.STROKE_SEGMENT,
                m.getInteger(ProtocolKeys.X0),
                m.getInteger(ProtocolKeys.Y0),
                m.getInteger(ProtocolKeys.X1),
                m.getInteger(ProtocolKeys.Y1),
                m.getInteger(ProtocolKeys.COLOR),
                m.getInteger(ProtocolKeys.BRUSH_SIZE));
    }

    private Table buildPaletteGrid() {
        Table grid = new Table();
        int columns = 4;
        for (int i = 0; i < ColorPalette.size(); i++) {
            final int colorIdx = i;
            int rgba = ColorPalette.getRgba8888(i);
            Texture swatchTex = createSwatchTexture(rgba);
            ownedSwatchTextures.add(swatchTex);

            TextButton.TextButtonStyle swatchStyle = new TextButton.TextButtonStyle();
            swatchStyle.font = game.getManagedSkin().font();
            swatchStyle.up = new TextureRegionDrawable(swatchTex);
            swatchStyle.down = swatchStyle.up;

            TextButton swatch = new TextButton("", swatchStyle);
            swatch.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    activeColorIndex = colorIdx;
                    if (activeTool == DrawingTool.ERASER) {
                        activeTool = DrawingTool.PEN;
                    }
                    broadcastToolState();
                }
            });
            grid.add(swatch).size(50f, 38f).pad(3f);
            if ((i + 1) % columns == 0) {
                grid.row();
            }
        }
        return grid;
    }

    private Texture createSwatchTexture(int rgba8888) {
        Pixmap pm = new Pixmap(24, 24, Pixmap.Format.RGBA8888);
        pm.setColor(0.25f, 0.30f, 0.38f, 1f);
        pm.fill();
        pm.setColor(
                ColorPalette.red(rgba8888) / 255f,
                ColorPalette.green(rgba8888) / 255f,
                ColorPalette.blue(rgba8888) / 255f,
                1f
        );
        pm.fillRectangle(2, 2, 20, 20);
        Texture tex = new Texture(pm);
        pm.dispose();
        return tex;
    }

    private void showClearConfirmDialog() {
        drawingStroke = false;
        Dialog dialog = new Dialog("Clear Canvas", game.getSkin()) {
            @Override
            protected void result(Object object) {
                if (Boolean.TRUE.equals(object)) {
                    long cid = game.getNetworkClient().nextClientOpId();
                    DrawingOp clearOp = new DrawingOp(
                            0L, cid, game.getNetworkClient().getDisplayName(), OpType.CLEAR_CANVAS, 0, 0, 0, 0, 0, 1);
                    sendBulkOperation(clearOp);
                }
            }
        };
        dialog.getContentTable().pad(20f);
        dialog.text("Clear the entire canvas for everyone in " + roomName + "?");
        dialog.button("Cancel", false);
        dialog.button("Clear", true);
        dialog.key(Input.Keys.ESCAPE, false);
        dialog.show(stage);
    }

    private void updateClearButtonAuthorization() {
        String me = game.getNetworkClient().getDisplayName();
        boolean isOwner = me != null && me.equals(ownerName);
        clearButton.setDisabled(!isOwner || !canvasController.isSnapshotReady() || bulkCooldown > 0f
                || game.getNetworkClient().getStatus() != ConnectionStatus.CONNECTED);
    }

    private void rebuildUserListUi() {
        userListTable.clearChildren();
        for (UserPresence user : users) {
            Table row = new Table(game.getSkin());
            row.setBackground("panel");
            row.pad(8f, 10f, 8f, 10f);

            int rgba = ColorPalette.getRgba8888(ColorPalette.isValidIndex(user.colorIndex()) ? user.colorIndex() : 1);
            Image dot = new Image(game.getSkin().getDrawable("white"));
            dot.setColor(
                    ColorPalette.red(rgba) / 255f,
                    ColorPalette.green(rgba) / 255f,
                    ColorPalette.blue(rgba) / 255f,
                    1f
            );

            String suffix = user.name().equals(ownerName) ? " (Host)" : "";
            String status = user.online()
                    ? user.tool().displayName() + " (" + user.brushSize() + "px)" : "Reconnecting...";
            Label nameLbl = new Label(user.name() + suffix, game.getSkin());
            Label toolLbl = new Label(status, game.getSkin(), user.online() ? "muted" : "error");

            row.add(dot).size(16f, 16f).padRight(10f);
            Table info = new Table();
            info.add(nameLbl).left().row();
            info.add(toolLbl).left();
            row.add(info).left().expandX();

            userListTable.add(row).growX().padBottom(6f).row();
        }
    }

    private void broadcastToolState() {
        game.getNetworkClient().sendToolUpdate(activeTool, activeColorIndex, activeBrushSize);
    }

    private boolean screenToCanvas(int screenX, int screenY, Vector2 outCanvas) {
        // Convert top-down LibGDX input coordinates to bottom-up OpenGL screen coordinates.
        float glY = Gdx.graphics.getHeight() - screenY;
        if (!canvasViewportRect.contains(screenX, glY)) {
            return false;
        }
        float u = (screenX - canvasViewportRect.x) / canvasViewportRect.width;
        float v = 1.0f - (glY - canvasViewportRect.y) / canvasViewportRect.height;
        int cx = Math.clamp(Math.round(u * (CanvasConfig.CANVAS_WIDTH - 1)), 0, CanvasConfig.CANVAS_WIDTH - 1);
        int cy = Math.clamp(Math.round(v * (CanvasConfig.CANVAS_HEIGHT - 1)), 0, CanvasConfig.CANVAS_HEIGHT - 1);
        outCanvas.set(cx, cy);
        return true;
    }

    private void emitStrokeSegment(int x0, int y0, int x1, int y1) {
        if (!canvasController.canPredictLocalOp()
                || game.getNetworkClient().getStatus() != ConnectionStatus.CONNECTED) {
            return;
        }
        OpType type = (activeTool == DrawingTool.ERASER) ? OpType.ERASE_SEGMENT : OpType.STROKE_SEGMENT;
        int color = (activeTool == DrawingTool.ERASER) ? CanvasConfig.BACKGROUND_COLOR_INDEX : activeColorIndex;
        long cid = game.getNetworkClient().nextClientOpId();
        DrawingOp op = new DrawingOp(0L, cid, game.getNetworkClient().getDisplayName(), type, x0, y0, x1, y1,
                color, activeBrushSize);
        if (game.getNetworkClient().sendDrawOp(op)) {
            canvasController.predictLocalOp(op);
        }
    }

    private void emitFloodFill(int x, int y) {
        if (!canvasController.isSnapshotReady()) {
            return;
        }
        long cid = game.getNetworkClient().nextClientOpId();
        DrawingOp op = new DrawingOp(
                0L, cid, game.getNetworkClient().getDisplayName(),
                OpType.FLOOD_FILL, x, y, x, y, activeColorIndex, activeBrushSize
        );
        sendBulkOperation(op);
    }

    private void sendBulkOperation(DrawingOp operation) {
        if (!canvasController.isSnapshotReady()
                || game.getNetworkClient().getStatus() != ConnectionStatus.CONNECTED) {
            statusToastLabel.setText("Wait for the canvas to finish syncing");
            return;
        }
        if (bulkCooldown > 0f) {
            statusToastLabel.setText("Please wait before another fill or clear");
            return;
        }
        if (game.getNetworkClient().sendDrawOp(operation)) {
            pendingBulkOpId = operation.clientOpId();
            bulkCooldown = CanvasConfig.BULK_OPERATION_COOLDOWN_SECONDS;
            statusToastLabel.setText("Applying canvas operation...");
        }
    }

    private void updateCanvasViewportRect() {
        // Project placeholder stage bounds to physical screen pixels preserving 16:9 aspect ratio.
        tmpPointer.set(0f, 0f);
        canvasPlaceholder.localToStageCoordinates(tmpPointer);
        Vector2 bottomLeft = stage.getViewport().project(tmpPointer);
        float blX = bottomLeft.x;
        float blY = bottomLeft.y;

        tmpPointer.set(canvasPlaceholder.getWidth(), canvasPlaceholder.getHeight());
        canvasPlaceholder.localToStageCoordinates(tmpPointer);
        Vector2 topRight = stage.getViewport().project(tmpPointer);

        float availW = Math.max(1f, topRight.x - blX - 16f);
        float availH = Math.max(1f, topRight.y - blY - 16f);
        float targetAspect = (float) CanvasConfig.CANVAS_WIDTH / (float) CanvasConfig.CANVAS_HEIGHT;

        float drawW = availW;
        float drawH = drawW / targetAspect;
        if (drawH > availH) {
            drawH = availH;
            drawW = drawH * targetAspect;
        }
        float drawX = blX + (availW - drawW) * 0.5f + 8f;
        float drawY = blY + (availH - drawH) * 0.5f + 8f;
        canvasViewportRect.set(drawX, drawY, drawW, drawH);
    }

    private void uploadCanvasTextureIfDirty() {
        if (!canvasController.consumeDirtyFlag()) {
            return;
        }
        byte[] pixels = canvasController.getDisplayBuffer().getPixels();
        canvasPixelBuffer.clear();
        for (byte pixel : pixels) {
            int colorIndex = pixel & 0xFF;
            canvasPixelBuffer.put(ColorPalette.getRgba8888(
                    ColorPalette.isValidIndex(colorIndex) ? colorIndex : CanvasConfig.BACKGROUND_COLOR_INDEX));
        }
        canvasPixelBuffer.rewind();
        canvasTexture.draw(canvasPixmap, 0, 0);
    }

    @Override
    public void show() {
        InputMultiplexer mux = new InputMultiplexer(stage, new CanvasInputAdapter());
        Gdx.input.setInputProcessor(mux);
        game.getNetworkClient().setListener(this);
    }

    @Override
    public void render(float delta) {
        game.getNetworkClient().update(delta);
        if (game.getScreen() != this) {
            return;
        }
        bulkCooldown = Math.max(0f, bulkCooldown - delta);
        canvasController.update(delta, fromSeq -> game.getNetworkClient().sendOpSyncRequest(fromSeq));
        updateClearButtonAuthorization();
        uploadCanvasTextureIfDirty();

        Gdx.gl.glClearColor(0.059f, 0.090f, 0.165f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        stage.act(delta);
        root.validate();
        updateCanvasViewportRect();
        canvasBatch.getProjectionMatrix().setToOrtho2D(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        canvasBatch.begin();
        canvasBatch.draw(
                canvasTexture,
                canvasViewportRect.x,
                canvasViewportRect.y,
                canvasViewportRect.width,
                canvasViewportRect.height
        );
        canvasBatch.end();
        // UI and modal dialogs must remain above the drawing surface.
        stage.draw();
    }

    @Override
    public void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
    }

    @Override
    public void onStatusChanged(ConnectionStatus status, String detail) {
        connectionLabel.setText(game.getNetworkClient().getTransportBadge());
        if (status == ConnectionStatus.RECONNECTING) {
            drawingStroke = false;
            canvasController.reset(game.getNetworkClient().getDisplayName());
            statusToastLabel.setText("Reconnecting... canvas will restore automatically");
        } else if (status == ConnectionStatus.CONNECTED) {
            statusToastLabel.setText(detail);
        } else if (status == ConnectionStatus.DISCONNECTED) {
            game.openLogin();
        }
    }

    @Override
    public void onMessageReceived(DataMap message, boolean fromUdp) {
        byte op = message.getByte(ProtocolKeys.OP);
        switch (op) {
            case OpCode.SNAPSHOT_BEGIN -> {
                if (message.getLong(ProtocolKeys.ROOM_ID) == roomId) {
                    canvasController.beginSnapshot(message.getLong(ProtocolKeys.SEQ),
                            message.getInteger(ProtocolKeys.TOTAL_CHUNKS));
                    statusToastLabel.setText("Loading canvas...");
                }
            }
            case OpCode.SNAPSHOT_CHUNK -> {
                if (message.getLong(ProtocolKeys.ROOM_ID) == roomId) {
                    canvasController.addSnapshotChunk(
                            message.getLong(ProtocolKeys.SEQ),
                            message.getInteger(ProtocolKeys.CHUNK_INDEX),
                            message.getByteArray(ProtocolKeys.DATA)
                    );
                }
            }
            case OpCode.SNAPSHOT_END -> {
                if (message.getLong(ProtocolKeys.ROOM_ID) == roomId) {
                    boolean ok = canvasController.endSnapshot(
                            message.getLong(ProtocolKeys.SEQ), message.getLong(ProtocolKeys.CRC32),
                            message.getLong(ProtocolKeys.ACK_CLIENT_OP_ID)
                    );
                    if (ok) {
                        pendingBulkOpId = 0L;
                    }
                    statusToastLabel.setText(ok ? "Canvas synced" : "Checksum mismatch; requesting resync...");
                    if (!ok) {
                        game.getNetworkClient().sendOpSyncRequest(0L);
                    }
                }
            }
            case OpCode.DRAW_OP_BROADCAST, OpCode.CLEAR_CANVAS_BROADCAST -> {
                if (message.getLong(ProtocolKeys.ROOM_ID) == roomId) {
                    receiveAuthoritativeOperation(message);
                }
            }
            case OpCode.OP_SYNC_BATCH -> {
                if (message.getLong(ProtocolKeys.ROOM_ID) == roomId) {
                    DataArray ops = message.getArray(ProtocolKeys.OPS);
                    if (ops != null) {
                        for (int i = 0; i < ops.size(); i++) {
                            receiveAuthoritativeOperation(ops.getMap(i));
                        }
                    }
                    canvasController.onSyncComplete(message.getLong(ProtocolKeys.SEQ),
                            message.getLong(ProtocolKeys.ACK_CLIENT_OP_ID));
                    if (pendingBulkOpId > 0 && message.getLong(ProtocolKeys.ACK_CLIENT_OP_ID) >= pendingBulkOpId) {
                        pendingBulkOpId = 0L;
                        statusToastLabel.setText("Bulk request was not applied; canvas synchronized");
                    }
                }
            }
            case OpCode.ROOM_USERS_SYNC -> {
                if (message.getLong(ProtocolKeys.ROOM_ID) == roomId) {
                    if (message.contains(ProtocolKeys.OWNER)) {
                        ownerName = message.getString(ProtocolKeys.OWNER);
                    }
                    users.clear();
                    users.addAll(LobbyScreen.parseUsers(message.getArray(ProtocolKeys.USERS)));
                    updateClearButtonAuthorization();
                    rebuildUserListUi();
                }
            }
            case OpCode.TOOL_UPDATE -> {
                if (message.getLong(ProtocolKeys.ROOM_ID) == roomId) {
                    updateUserTool(
                            message.getString(ProtocolKeys.NAME),
                            DrawingTool.fromCode(message.getByte(ProtocolKeys.TOOL)),
                            message.getInteger(ProtocolKeys.COLOR),
                            message.getInteger(ProtocolKeys.BRUSH_SIZE)
                    );
                }
            }
            case OpCode.ERROR -> {
                pendingBulkOpId = 0L;
                statusToastLabel.setText(message.getString(ProtocolKeys.MSG));
            }
            default -> {
                // Handled elsewhere
            }
        }
    }

    private void receiveAuthoritativeOperation(DataMap message) {
        DrawingOp operation = parseDrawingOp(message);
        canvasController.onAuthoritativeOp(operation);
        if (pendingBulkOpId > 0 && operation.clientOpId() == pendingBulkOpId
                && game.getNetworkClient().getDisplayName().equals(operation.author())) {
            pendingBulkOpId = 0L;
            statusToastLabel.setText("Canvas synced");
        }
    }

    private void updateUserTool(String name, DrawingTool tool, int color, int size) {
        if (name == null || tool == null) {
            return;
        }
        for (int i = 0; i < users.size(); i++) {
            UserPresence u = users.get(i);
            if (u.name().equals(name)) {
                users.set(i, new UserPresence(name, tool, color, size, u.online()));
                rebuildUserListUi();
                return;
            }
        }
    }

    @Override
    public void dispose() {
        stage.dispose();
        canvasBatch.dispose();
        canvasTexture.dispose();
        canvasPixmap.dispose();
        for (int i = 0; i < ownedSwatchTextures.size; i++) {
            ownedSwatchTextures.get(i).dispose();
        }
        ownedSwatchTextures.clear();
    }

    private final class CanvasInputAdapter extends InputAdapter {
        @Override
        public boolean touchDown(int screenX, int screenY, int pointer, int button) {
            if (button != Input.Buttons.LEFT || pointer != 0) {
                return false;
            }
            if (!screenToCanvas(screenX, screenY, tmpPointer)) {
                return false;
            }
            int cx = (int) tmpPointer.x;
            int cy = (int) tmpPointer.y;
            if (activeTool == DrawingTool.BUCKET) {
                emitFloodFill(cx, cy);
                return true;
            }
            drawingStroke = true;
            lastCanvasX = cx;
            lastCanvasY = cy;
            emitStrokeSegment(cx, cy, cx, cy);
            return true;
        }

        @Override
        public boolean touchDragged(int screenX, int screenY, int pointer) {
            if (!drawingStroke || pointer != 0) {
                return false;
            }
            if (!screenToCanvas(screenX, screenY, tmpPointer)) {
                return false;
            }
            int cx = (int) tmpPointer.x;
            int cy = (int) tmpPointer.y;
            if (cx != lastCanvasX || cy != lastCanvasY) {
                emitStrokeSegment(lastCanvasX, lastCanvasY, cx, cy);
                lastCanvasX = cx;
                lastCanvasY = cy;
            }
            return true;
        }

        @Override
        public boolean touchUp(int screenX, int screenY, int pointer, int button) {
            if (button == Input.Buttons.LEFT && pointer == 0) {
                drawingStroke = false;
            }
            return false;
        }
    }
}

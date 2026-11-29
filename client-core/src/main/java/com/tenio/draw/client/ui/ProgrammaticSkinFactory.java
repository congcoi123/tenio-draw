package com.tenio.draw.client.ui;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.ui.Window;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;

/**
 * Programmatically generates the complete LibGDX {@link Skin} (panels, buttons, inputs,
 * dialogs, scrollbars, and default font) using only {@link Pixmap} and {@link Texture}.
 *
 * <p>Requires zero external assets, texture packs, or font files. All allocated GPU resources
 * are owned by {@link ManagedSkin} and disposed cleanly on application exit.
 */
public final class ProgrammaticSkinFactory {

    private ProgrammaticSkinFactory() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Builds a clean modern dark-slate UI skin with crisp borders and zero external assets.
     */
    public static ManagedSkin create() {
        Skin skin = new Skin();
        Array<Texture> ownedTextures = new Array<>();

        BitmapFont font = new BitmapFont();
        font.getRegion().getTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        font.getData().setScale(1.25f);
        skin.add("default-font", font, BitmapFont.class);

        NinePatchDrawable panelBg = createBorderedDrawable(
                ownedTextures, Color.valueOf("1E293B"), Color.valueOf("334155"));
        NinePatchDrawable cardBg = createBorderedDrawable(
                ownedTextures, Color.valueOf("0F172A"), Color.valueOf("334155"));
        NinePatchDrawable btnUp = createBorderedDrawable(
                ownedTextures, Color.valueOf("2563EB"), Color.valueOf("3B82F6"));
        NinePatchDrawable btnOver = createBorderedDrawable(
                ownedTextures, Color.valueOf("3B82F6"), Color.valueOf("60A5FA"));
        NinePatchDrawable btnDown = createBorderedDrawable(
                ownedTextures, Color.valueOf("1D4ED8"), Color.valueOf("2563EB"));
        NinePatchDrawable btnDisabled = createBorderedDrawable(
                ownedTextures, Color.valueOf("334155"), Color.valueOf("475569"));

        NinePatchDrawable secondaryUp = createBorderedDrawable(
                ownedTextures, Color.valueOf("334155"), Color.valueOf("475569"));
        NinePatchDrawable secondaryOver = createBorderedDrawable(
                ownedTextures, Color.valueOf("475569"), Color.valueOf("64748B"));
        NinePatchDrawable secondaryActive = createBorderedDrawable(
                ownedTextures, Color.valueOf("0EA5E9"), Color.valueOf("38BDF8"));

        NinePatchDrawable dangerUp = createBorderedDrawable(
                ownedTextures, Color.valueOf("DC2626"), Color.valueOf("EF4444"));
        NinePatchDrawable dangerOver = createBorderedDrawable(
                ownedTextures, Color.valueOf("EF4444"), Color.valueOf("F87171"));

        NinePatchDrawable inputBg = createBorderedDrawable(
                ownedTextures, Color.valueOf("0F172A"), Color.valueOf("475569"));
        NinePatchDrawable inputFocus = createBorderedDrawable(
                ownedTextures, Color.valueOf("0F172A"), Color.valueOf("38BDF8"));

        TextureRegionDrawable cursor = createSolidDrawable(ownedTextures, Color.valueOf("38BDF8"), 2, 16);
        TextureRegionDrawable selection = createSolidDrawable(ownedTextures, new Color(0.22f, 0.52f, 0.96f,
                0.45f), 2, 16);
        TextureRegionDrawable whitePixel = createSolidDrawable(ownedTextures, Color.WHITE, 2, 2);

        skin.add("panel", panelBg, Drawable.class);
        skin.add("card", cardBg, Drawable.class);
        skin.add("white", whitePixel, Drawable.class);

        Label.LabelStyle defaultLabel = new Label.LabelStyle(font, Color.valueOf("F8FAFC"));
        skin.add("default", defaultLabel);
        skin.add("muted", new Label.LabelStyle(font, Color.valueOf("94A3B8")));
        skin.add("title", new Label.LabelStyle(font, Color.valueOf("38BDF8")));
        skin.add("error", new Label.LabelStyle(font, Color.valueOf("F87171")));
        skin.add("success", new Label.LabelStyle(font, Color.valueOf("4ADE80")));

        TextButton.TextButtonStyle primaryBtn = new TextButton.TextButtonStyle();
        primaryBtn.font = font;
        primaryBtn.fontColor = Color.WHITE;
        primaryBtn.disabledFontColor = Color.valueOf("94A3B8");
        primaryBtn.up = btnUp;
        primaryBtn.over = btnOver;
        primaryBtn.down = btnDown;
        primaryBtn.disabled = btnDisabled;
        skin.add("default", primaryBtn);

        TextButton.TextButtonStyle secondaryBtn = new TextButton.TextButtonStyle();
        secondaryBtn.font = font;
        secondaryBtn.fontColor = Color.valueOf("F8FAFC");
        secondaryBtn.up = secondaryUp;
        secondaryBtn.over = secondaryOver;
        secondaryBtn.down = btnDown;
        secondaryBtn.checked = secondaryActive;
        skin.add("secondary", secondaryBtn);

        TextButton.TextButtonStyle dangerBtn = new TextButton.TextButtonStyle();
        dangerBtn.font = font;
        dangerBtn.fontColor = Color.WHITE;
        dangerBtn.disabledFontColor = Color.valueOf("94A3B8");
        dangerBtn.up = dangerUp;
        dangerBtn.over = dangerOver;
        dangerBtn.down = dangerUp;
        dangerBtn.disabled = btnDisabled;
        skin.add("danger", dangerBtn);

        TextField.TextFieldStyle fieldStyle = new TextField.TextFieldStyle();
        fieldStyle.font = font;
        fieldStyle.fontColor = Color.WHITE;
        fieldStyle.messageFontColor = Color.valueOf("64748B");
        fieldStyle.background = inputBg;
        fieldStyle.focusedBackground = inputFocus;
        fieldStyle.cursor = cursor;
        fieldStyle.selection = selection;
        skin.add("default", fieldStyle);

        Window.WindowStyle windowStyle = new Window.WindowStyle();
        windowStyle.titleFont = font;
        windowStyle.titleFontColor = Color.valueOf("38BDF8");
        windowStyle.background = panelBg;
        windowStyle.stageBackground = createSolidDrawable(ownedTextures, new Color(0f, 0f, 0f, 0.55f), 2, 2);
        skin.add("default", windowStyle);

        ScrollPane.ScrollPaneStyle scrollStyle = new ScrollPane.ScrollPaneStyle();
        scrollStyle.background = cardBg;
        scrollStyle.vScrollKnob = createSolidDrawable(ownedTextures, Color.valueOf("475569"), 8, 24);
        skin.add("default", scrollStyle);

        return new ManagedSkin(skin, ownedTextures, font);
    }

    private static NinePatchDrawable createBorderedDrawable(Array<Texture> ownedTextures, Color fill, Color border) {
        int size = 12;
        Pixmap pixmap = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pixmap.setColor(border);
        pixmap.fill();
        pixmap.setColor(fill);
        pixmap.fillRectangle(1, 1, size - 2, size - 2);
        Texture texture = new Texture(pixmap);
        pixmap.dispose();
        ownedTextures.add(texture);
        NinePatch patch = new NinePatch(texture, 3, 3, 3, 3);
        NinePatchDrawable drawable = new NinePatchDrawable(patch);
        drawable.setLeftWidth(10f);
        drawable.setRightWidth(10f);
        drawable.setTopHeight(8f);
        drawable.setBottomHeight(8f);
        return drawable;
    }

    private static TextureRegionDrawable createSolidDrawable(Array<Texture> ownedTextures, Color color,
            int width, int height) {
        Pixmap pixmap = new Pixmap(width, height, Pixmap.Format.RGBA8888);
        pixmap.setColor(color);
        pixmap.fill();
        Texture texture = new Texture(pixmap);
        pixmap.dispose();
        ownedTextures.add(texture);
        return new TextureRegionDrawable(texture);
    }

    /**
     * Wrapper pairing a generated {@link Skin} with all owned {@link Disposable} textures.
     */
    public static final class ManagedSkin implements Disposable {
        private final Skin skin;
        private final Array<Texture> textures;
        private final BitmapFont font;

        private ManagedSkin(Skin skin, Array<Texture> textures, BitmapFont font) {
            this.skin = skin;
            this.textures = textures;
            this.font = font;
        }

        public Skin skin() {
            return skin;
        }

        public BitmapFont font() {
            return font;
        }

        @Override
        public void dispose() {
            skin.dispose();
            for (int i = 0; i < textures.size; i++) {
                textures.get(i).dispose();
            }
            textures.clear();
        }
    }
}

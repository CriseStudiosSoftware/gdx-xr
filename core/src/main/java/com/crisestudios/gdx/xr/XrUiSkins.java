package com.crisestudios.gdx.xr;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;

/**
 * A minimal Scene2D {@link Skin} generated in code (libGDX's default font, flat colored drawables), so
 * {@link XrUiPanel}s work without skin assets. Real games will usually load their own skin.
 */
public final class XrUiSkins {

	private XrUiSkins () {
	}

	/**
	 * Creates a skin with {@code "default"} styles for {@link Label}, {@link TextButton}, {@link CheckBox}
	 * and {@link Slider} ({@code "default-horizontal"}). Dispose the skin when done; it owns its textures
	 * and font.
	 *
	 * @param fontScale scale of libGDX's built-in 15 px font, e.g. 2 for a panel of about 1000 px per meter
	 * @return the skin
	 */
	public static Skin createBasic (float fontScale) {
		Skin skin = new Skin();

		BitmapFont font = new BitmapFont();
		font.getData().setScale(fontScale);
		font.setUseIntegerPositions(false);
		font.getRegion().getTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
		skin.add("default", font);

		Pixmap pixmap = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
		pixmap.setColor(Color.WHITE);
		pixmap.fill();
		Texture white = new Texture(pixmap);
		pixmap.dispose();
		skin.add("white", white);
		TextureRegionDrawable whiteDrawable = new TextureRegionDrawable(new TextureRegion(white));

		int box = Math.round(16 * fontScale);
		Texture checkOff = boxTexture(box, false), checkOn = boxTexture(box, true);
		skin.add("check-off", checkOff);
		skin.add("check-on", checkOn);

		Color accent = new Color(0.25f, 0.55f, 0.95f, 1f);
		Color text = new Color(0.92f, 0.94f, 0.97f, 1f);

		skin.add("default", new Label.LabelStyle(font, text));

		TextButton.TextButtonStyle button = new TextButton.TextButtonStyle();
		button.up = padded(whiteDrawable.tint(new Color(0.2f, 0.24f, 0.32f, 1f)), fontScale);
		button.over = padded(whiteDrawable.tint(new Color(0.27f, 0.32f, 0.42f, 1f)), fontScale);
		button.down = padded(whiteDrawable.tint(accent), fontScale);
		button.disabled = padded(whiteDrawable.tint(new Color(0.15f, 0.16f, 0.18f, 1f)), fontScale);
		button.font = font;
		button.fontColor = text;
		button.disabledFontColor = Color.GRAY;
		skin.add("default", button);

		CheckBox.CheckBoxStyle checkBox = new CheckBox.CheckBoxStyle();
		checkBox.checkboxOff = new TextureRegionDrawable(new TextureRegion(checkOff));
		checkBox.checkboxOn = new TextureRegionDrawable(new TextureRegion(checkOn));
		checkBox.font = font;
		checkBox.fontColor = text;
		skin.add("default", checkBox);

		Slider.SliderStyle slider = new Slider.SliderStyle();
		Drawable track = whiteDrawable.tint(new Color(0.25f, 0.28f, 0.35f, 1f));
		track.setMinHeight(6 * fontScale);
		Drawable knob = whiteDrawable.tint(accent);
		knob.setMinWidth(10 * fontScale);
		knob.setMinHeight(20 * fontScale);
		Drawable before = whiteDrawable.tint(accent);
		before.setMinHeight(6 * fontScale);
		slider.background = track;
		slider.knob = knob;
		slider.knobBefore = before;
		skin.add("default-horizontal", slider);
		return skin;
	}

	private static Drawable padded (Drawable drawable, float scale) {
		drawable.setLeftWidth(12 * scale);
		drawable.setRightWidth(12 * scale);
		drawable.setTopHeight(6 * scale);
		drawable.setBottomHeight(6 * scale);
		return drawable;
	}

	/** A square check box: frame only, or frame with a filled center. */
	private static Texture boxTexture (int size, boolean checked) {
		Pixmap pixmap = new Pixmap(size, size, Pixmap.Format.RGBA8888);
		pixmap.setColor(0.92f, 0.94f, 0.97f, 1f);
		pixmap.fill();
		int border = Math.max(2, size / 10);
		pixmap.setColor(0.12f, 0.14f, 0.2f, 1f);
		pixmap.fillRectangle(border, border, size - 2 * border, size - 2 * border);
		if (checked) {
			pixmap.setColor(0.25f, 0.55f, 0.95f, 1f);
			pixmap.fillRectangle(border * 2, border * 2, size - 4 * border, size - 4 * border);
		}
		Texture texture = new Texture(pixmap);
		pixmap.dispose();
		return texture;
	}
}

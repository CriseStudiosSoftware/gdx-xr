package com.crisestudios.gdx.xr.examples.orbs;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.TextureAttribute;
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;

/**
 * A floating text panel in the world: text is drawn with a {@link SpriteBatch} into a
 * {@link FrameBuffer} (only when it changes) whose texture is shown on a quad. Call {@link #redraw}
 * from {@code render()}, never from {@code renderEye()} (that would unbind the eye framebuffer).
 */
final class Scoreboard implements Disposable {

	private static final int TEXTURE_WIDTH = 768, TEXTURE_HEIGHT = 256;
	static final float WIDTH = 1.2f, HEIGHT = WIDTH * TEXTURE_HEIGHT / TEXTURE_WIDTH;

	final ModelInstance instance;
	private final Model model;
	private final FrameBuffer frameBuffer;
	private final SpriteBatch batch;
	private final BitmapFont font;
	private final Vector3 tmp = new Vector3();

	Scoreboard () {
		frameBuffer = new FrameBuffer(Pixmap.Format.RGBA8888, TEXTURE_WIDTH, TEXTURE_HEIGHT, false);
		frameBuffer.getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
		batch = new SpriteBatch();
		batch.getProjectionMatrix().setToOrtho2D(0, 0, TEXTURE_WIDTH, TEXTURE_HEIGHT);
		font = new BitmapFont();
		font.getData().setScale(3f);
		font.getRegion().getTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);

		// framebuffer textures are bottom-up: flip V so the text reads upright on the quad
		TextureRegion region = new TextureRegion(frameBuffer.getColorBufferTexture());
		region.flip(false, true);
		Material material = new Material(TextureAttribute.createDiffuse(region), new BlendingAttribute(0.85f));
		float w = WIDTH / 2f, h = HEIGHT / 2f;
		model = new ModelBuilder().createRect(-w, -h, 0f, w, -h, 0f, w, h, 0f, -w, h, 0f, 0f, 0f, 1f, material,
			VertexAttributes.Usage.Position | VertexAttributes.Usage.Normal | VertexAttributes.Usage.TextureCoordinates);
		instance = new ModelInstance(model);
	}

	/** Places the panel at {@code position}, turned around Y so its front faces {@code viewer}. */
	void place (Vector3 position, Vector3 viewer) {
		tmp.set(viewer).sub(position);
		float yaw = MathUtils.atan2(tmp.x, tmp.z) * MathUtils.radiansToDegrees;
		instance.transform.setToTranslation(position).rotate(Vector3.Y, yaw);
	}

	/** Re-renders the panel texture with two centered lines. */
	void redraw (CharSequence title, CharSequence line, Color titleColor) {
		frameBuffer.begin();
		Gdx.gl.glClearColor(0.05f, 0.07f, 0.12f, 1f);
		Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
		batch.begin();
		font.setColor(titleColor);
		font.draw(batch, title, 0, TEXTURE_HEIGHT * 0.8f, TEXTURE_WIDTH, Align.center, false);
		font.setColor(Color.WHITE);
		font.draw(batch, line, 0, TEXTURE_HEIGHT * 0.4f, TEXTURE_WIDTH, Align.center, false);
		batch.end();
		frameBuffer.end();
	}

	@Override
	public void dispose () {
		model.dispose();
		frameBuffer.dispose();
		batch.dispose();
		font.dispose();
	}
}

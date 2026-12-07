package com.crisestudios.gdx.xr;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.attributes.TextureAttribute;
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.badlogic.gdx.utils.viewport.Viewport;

/**
 * A Scene2D {@link Stage} on a flat panel in the world: the stage is drawn into a {@link FrameBuffer},
 * whose texture is shown on a quad, and pointers (controller rays, fingertips) are fed in as touch
 * events. Build the UI with any {@link Stage} actors and a skin (e.g. {@link XrUiSkins#createBasic}).
 * <p>
 * Per frame, from {@code render()}: drive the pointers (usually with {@link XrUiPanelInput}), then call
 * {@link #update(float)}, which acts the stage and redraws the texture. In {@code renderEye} /
 * {@code renderEyes} call {@link #render(ModelBatch)}. Never call {@link #update(float)} while drawing an
 * eye: it binds its own framebuffer.
 * <p>
 * The panel's front faces local +Z. Pointer coordinates are panel pixels, origin top left, y down
 * (see {@link XrPanelHit}). Pointer ids are small integers, by convention the {@link XrHand} ordinal.
 * Scene2D hover styles ("over" drawables) only work for the desktop mouse; on a headset the panel draws a
 * cursor dot at every pointer instead.
 */
public class XrUiPanel implements Disposable {

	/** Maximum number of pointers (ids 0 to MAX_POINTERS - 1). */
	public static final int MAX_POINTERS = 4;

	private final int pixelWidth, pixelHeight;
	private final float width, height;
	private final FrameBuffer frameBuffer;
	private final Stage stage;
	private final Model model;
	private final ModelInstance instance;
	private final Texture cursor;
	private final Matrix4 transform = new Matrix4(), inverse = new Matrix4();
	private final Color background = new Color(0.08f, 0.1f, 0.15f, 1f);
	private final Vector3 tmp = new Vector3();
	private boolean visible = true;

	private final boolean[] over = new boolean[MAX_POINTERS], down = new boolean[MAX_POINTERS],
		lastPressed = new boolean[MAX_POINTERS];
	private final float[] pointerX = new float[MAX_POINTERS], pointerY = new float[MAX_POINTERS];

	/**
	 * @param pixelWidth  texture width in pixels (the stage's width)
	 * @param pixelHeight texture height in pixels (the stage's height)
	 * @param worldWidth  panel width in meters; the height follows from the pixel aspect ratio
	 */
	public XrUiPanel (int pixelWidth, int pixelHeight, float worldWidth) {
		this.pixelWidth = pixelWidth;
		this.pixelHeight = pixelHeight;
		this.width = worldWidth;
		this.height = worldWidth * pixelHeight / pixelWidth;

		frameBuffer = new FrameBuffer(Pixmap.Format.RGBA8888, pixelWidth, pixelHeight, false);
		frameBuffer.getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
		Viewport viewport = new FitViewport(pixelWidth, pixelHeight);
		stage = new PanelStage(viewport, pixelWidth, pixelHeight);
		viewport.update(pixelWidth, pixelHeight, true);

		// framebuffer textures are bottom-up: flip V so the UI reads upright. No blending attribute, so the
		// default shader writes alpha 1 (passthrough does not shine through anti-aliased text).
		TextureRegion region = new TextureRegion(frameBuffer.getColorBufferTexture());
		region.flip(false, true);
		float w = width / 2f, h = height / 2f;
		model = new ModelBuilder().createRect(-w, -h, 0f, w, -h, 0f, w, h, 0f, -w, h, 0f, 0f, 0f, 1f,
			new Material(TextureAttribute.createDiffuse(region)),
			VertexAttributes.Usage.Position | VertexAttributes.Usage.Normal | VertexAttributes.Usage.TextureCoordinates);
		instance = new ModelInstance(model);

		int size = 32;
		Pixmap pixmap = new Pixmap(size, size, Pixmap.Format.RGBA8888);
		pixmap.setColor(0.1f, 0.1f, 0.1f, 0.9f);
		pixmap.fillCircle(size / 2, size / 2, size / 2 - 1);
		pixmap.setColor(Color.WHITE);
		pixmap.fillCircle(size / 2, size / 2, size / 2 - 5);
		cursor = new Texture(pixmap);
		cursor.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
		pixmap.dispose();
	}

	/** @return the stage: add actors, set a skin, add listeners */
	public Stage getStage () {
		return stage;
	}

	/** @return panel width in meters */
	public float getWidth () {
		return width;
	}

	/** @return panel height in meters */
	public float getHeight () {
		return height;
	}

	/** @return texture width in pixels */
	public int getPixelWidth () {
		return pixelWidth;
	}

	/** @return texture height in pixels */
	public int getPixelHeight () {
		return pixelHeight;
	}

	/** @return the panel's world transform (read-only; change it with {@link #setTransform} or {@link #place}) */
	public Matrix4 getTransform () {
		return transform;
	}

	/** @return the inverse of {@link #getTransform()} */
	public Matrix4 getInverseTransform () {
		return inverse;
	}

	/**
	 * @param worldTransform position and rotation of the panel (no scale); its front faces local +Z
	 */
	public void setTransform (Matrix4 worldTransform) {
		transform.set(worldTransform);
		inverse.set(worldTransform).inv();
		instance.transform.set(worldTransform);
	}

	/**
	 * Places the panel upright at {@code position}, turned around Y so its front faces {@code viewer}.
	 *
	 * @param position panel center in world space
	 * @param viewer   usually the head position
	 */
	public void place (Vector3 position, Vector3 viewer) {
		tmp.set(viewer).sub(position);
		float yaw = MathUtils.atan2(tmp.x, tmp.z) * MathUtils.radiansToDegrees;
		transform.setToTranslation(position).rotate(Vector3.Y, yaw);
		inverse.set(transform).inv();
		instance.transform.set(transform);
	}

	/** @return whether the panel is drawn and accepts pointers */
	public boolean isVisible () {
		return visible;
	}

	/** @param visible hides the panel (releases all pointers) or shows it */
	public void setVisible (boolean visible) {
		if (!visible) {
			for (int p = 0; p < MAX_POINTERS; p++) releasePointer(p);
		}
		this.visible = visible;
	}

	/** @param color background of the panel texture (alpha is ignored when shown) */
	public void setBackground (Color color) {
		background.set(color);
	}

	/**
	 * Hits the panel with a ray.
	 *
	 * @param ray ray in world space with normalized direction
	 * @param out receives distance and pixel position
	 * @return {@code true} if the ray hits the panel rectangle from the front
	 */
	public boolean raycast (Ray ray, XrPanelHit out) {
		return out.ray(ray, inverse, transform, width, height, pixelWidth, pixelHeight) && out.inside && out.front;
	}

	/**
	 * Projects a point (fingertip) onto the panel; {@code out.distance} is its signed distance in front.
	 *
	 * @param point point in world space
	 * @param out   receives distance and pixel position
	 */
	public void project (Vector3 point, XrPanelHit out) {
		out.point(point, inverse, transform, width, height, pixelWidth, pixelHeight);
	}

	/**
	 * Feeds one pointer's state for this frame and turns it into Scene2D events: a press that starts
	 * over the panel sends {@code touchDown}; while held the pointer stays captured (drags are delivered
	 * even off the panel) until released ({@code touchUp}); otherwise it moves as a hover.
	 *
	 * @param pointer pointer id, {@code 0 <= pointer < MAX_POINTERS}
	 * @param overPanel whether the pointer is currently over the panel
	 * @param pixelX  position in panel pixels (top left origin), ignored if not over and not captured
	 * @param pixelY  position in panel pixels
	 * @param pressed whether the pointer's "button" (trigger, pinch, poke) is pressed
	 */
	public void updatePointer (int pointer, boolean overPanel, float pixelX, float pixelY, boolean pressed) {
		boolean pressEdge = pressed && !lastPressed[pointer];
		lastPressed[pointer] = pressed;
		if (!visible) return;
		if (down[pointer]) {
			if (overPanel || pressed) {
				pointerX[pointer] = pixelX;
				pointerY[pointer] = pixelY;
			}
			if (pressed) {
				stage.touchDragged((int)pointerX[pointer], (int)pointerY[pointer], pointer);
			} else {
				stage.touchUp((int)pointerX[pointer], (int)pointerY[pointer], pointer, Input.Buttons.LEFT);
				down[pointer] = false;
			}
			over[pointer] = overPanel;
			return;
		}
		over[pointer] = overPanel;
		if (!overPanel) return;
		pointerX[pointer] = pixelX;
		pointerY[pointer] = pixelY;
		if (pressEdge) {
			stage.touchDown((int)pixelX, (int)pixelY, pointer, Input.Buttons.LEFT);
			down[pointer] = true;
		} else if (!pressed) {
			stage.mouseMoved((int)pixelX, (int)pixelY);
		}
	}

	/**
	 * Lets go of a pointer (e.g. controller lost, focus lost): a held press is cancelled.
	 *
	 * @param pointer pointer id
	 */
	public void releasePointer (int pointer) {
		if (down[pointer]) {
			stage.touchCancelled((int)pointerX[pointer], (int)pointerY[pointer], pointer, Input.Buttons.LEFT);
			down[pointer] = false;
		}
		over[pointer] = false;
		lastPressed[pointer] = false;
	}

	/**
	 * @param pointer pointer id
	 * @return {@code true} if the pointer is over the panel or captured by a press
	 */
	public boolean isPointerActive (int pointer) {
		return visible && (over[pointer] || down[pointer]);
	}

	/**
	 * @param pointer pointer id
	 * @return {@code true} if the pointer is pressed on the panel (captured)
	 */
	public boolean isPointerDown (int pointer) {
		return visible && down[pointer];
	}

	/**
	 * Acts the stage and redraws the panel texture, with a cursor dot per active pointer. Call once per
	 * frame from {@code render()} (not while an eye is drawn). Does nothing while hidden.
	 *
	 * @param delta seconds since the last frame
	 */
	public void update (float delta) {
		if (!visible) return;
		stage.act(delta);
		frameBuffer.begin();
		Gdx.gl.glClearColor(background.r, background.g, background.b, 1f);
		Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
		stage.draw();
		Batch batch = stage.getBatch();
		batch.setProjectionMatrix(stage.getCamera().combined);
		batch.begin();
		batch.setColor(Color.WHITE);
		float size = Math.max(14f, pixelWidth / 60f);
		for (int p = 0; p < MAX_POINTERS; p++) {
			if (!over[p] && !down[p]) continue;
			float x = pointerX[p], y = pixelHeight - pointerY[p];
			if (down[p]) batch.setColor(Color.LIME);
			batch.draw(cursor, x - size / 2f, y - size / 2f, size, size);
			batch.setColor(Color.WHITE);
		}
		batch.end();
		frameBuffer.end();
	}

	/**
	 * Draws the panel quad (unlit). Call between {@code batch.begin(camera)} and {@code batch.end()} in
	 * {@code renderEye}/{@code renderEyes}.
	 *
	 * @param batch the model batch
	 */
	public void render (ModelBatch batch) {
		if (visible) batch.render(instance);
	}

	@Override
	public void dispose () {
		stage.dispose();
		frameBuffer.dispose();
		model.dispose();
		cursor.dispose();
	}

	/** Stage whose "screen" coordinates are panel pixels (top left origin), independent of the window size. */
	private static final class PanelStage extends Stage {
		private final int pixelWidth, pixelHeight;

		PanelStage (Viewport viewport, int pixelWidth, int pixelHeight) {
			super(viewport);
			this.pixelWidth = pixelWidth;
			this.pixelHeight = pixelHeight;
		}

		@Override
		protected boolean isInsideViewport (int screenX, int screenY) {
			return screenX >= 0 && screenX < pixelWidth && screenY >= 0 && screenY < pixelHeight;
		}

		@Override
		public Vector2 screenToStageCoordinates (Vector2 screenCoords) {
			screenCoords.y = pixelHeight - screenCoords.y;
			return screenCoords;
		}
	}
}

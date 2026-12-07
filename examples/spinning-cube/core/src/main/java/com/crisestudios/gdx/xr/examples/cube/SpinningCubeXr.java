package com.crisestudios.gdx.xr.examples.cube;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.crisestudios.gdx.xr.Xr;
import com.crisestudios.gdx.xr.XrApplicationAdapter;
import com.crisestudios.gdx.xr.XrButton;
import com.crisestudios.gdx.xr.XrHand;
import com.crisestudios.gdx.xr.XrHandJoint;
import com.crisestudios.gdx.xr.XrMultiviewListener;
import com.crisestudios.gdx.xr.XrMultiviewShaderProvider;
import com.crisestudios.gdx.xr.XrPose;
import com.crisestudios.gdx.xr.XrStereoCamera;
import com.crisestudios.gdx.xr.XrUiPanel;
import com.crisestudios.gdx.xr.XrUiPanelInput;
import com.crisestudios.gdx.xr.XrUiSkins;

/**
 * MVP example: a 30 cm cube floating 1.5 m in front of the tracking origin at 1.5 m height,
 * spinning around the Y axis, plus both controllers:
 * <ul>
 * <li>a small box at each grip pose (blue, green while the trigger is pressed)</li>
 * <li>a 1 m ray along each aim pose</li>
 * <li>A (right) / X (left) vibrates that controller</li>
 * <li>right thumbstick left/right changes the spin speed</li>
 * <li>B (right) toggles passthrough, if the backend supports it</li>
 * <li>tracked hands (hand tracking enabled) show a sphere per joint</li>
 * <li>a small UI panel to the right shows the render path and frame rate; its button reverses the spin</li>
 * </ul>
 * Game logic runs in {@link #render()}, drawing in {@link #renderEye} or, with multiview active, in
 * {@link #renderEyes} (one pass for both eyes, {@link XrMultiviewShaderProvider}); nothing is
 * allocated per frame.
 * <p>
 * Benchmark: with {@code stressCubes > 0} a wall of that many small cubes (one draw call each) is
 * added, and the CPU time spent submitting the eye rendering is logged every two seconds, so the
 * per-eye path and multiview can be compared.
 */
public class SpinningCubeXr extends XrApplicationAdapter implements XrMultiviewListener {

	private static final float BASE_DEGREES_PER_SECOND = 45f;
	private static final float THUMBSTICK_DEGREES_PER_SECOND = 135f;
	private static final float RAY_LENGTH = 1f;
	private static final XrHand[] HANDS = XrHand.values();

	private ModelBatch batch;
	private Model cubeModel, handModel, rayModel, jointModel;
	private ModelInstance cube;
	private final ModelInstance[] handBoxes = new ModelInstance[HANDS.length];
	private final ModelInstance[] rays = new ModelInstance[HANDS.length];
	private final ColorAttribute[] handColors = new ColorAttribute[HANDS.length];
	private final boolean[] handVisible = new boolean[HANDS.length];
	private final boolean[] rayVisible = new boolean[HANDS.length];
	private final ModelInstance[][] joints = new ModelInstance[HANDS.length][XrHandJoint.COUNT];
	private final boolean[][] jointVisible = new boolean[HANDS.length][XrHandJoint.COUNT];
	private static final XrHandJoint[] JOINTS = XrHandJoint.values();
	private final Vector2 thumbstick = new Vector2();
	private Environment environment;
	private float angle;

	private final int stressCubeCount;
	private Model stressModel;
	private ModelInstance[] stressCubes;
	private long renderNanos;
	private int renderFrames;
	private float statsTimer;

	private XrUiPanel panel;
	private XrUiPanelInput panelInput;
	private Skin skin;
	private Label infoLabel;
	private final StringBuilder info = new StringBuilder();
	private float infoTimer, direction = 1f;

	/** The plain example. */
	public SpinningCubeXr () {
		this(0);
	}

	/** @param stressCubes number of extra cubes for benchmarking (0 = none) */
	public SpinningCubeXr (int stressCubes) {
		this.stressCubeCount = Math.max(0, stressCubes);
	}

	@Override
	public void create () {
		// multiview needs shaders that render both eyes at once
		batch = Xr.session.isMultiviewActive() ? new ModelBatch(new XrMultiviewShaderProvider()) : new ModelBatch();
		ModelBuilder builder = new ModelBuilder();
		long attributes = VertexAttributes.Usage.Position | VertexAttributes.Usage.Normal;
		cubeModel = builder.createBox(0.3f, 0.3f, 0.3f, new Material(ColorAttribute.createDiffuse(Color.ORANGE)), attributes);
		handModel = builder.createBox(0.06f, 0.06f, 0.06f, new Material(ColorAttribute.createDiffuse(Color.SKY)), attributes);
		rayModel = builder.createBox(0.004f, 0.004f, RAY_LENGTH, new Material(ColorAttribute.createDiffuse(Color.WHITE)), attributes);
		// unit-radius sphere, scaled per joint to the tracked joint radius
		jointModel = builder.createSphere(2f, 2f, 2f, 10, 10, new Material(ColorAttribute.createDiffuse(Color.SALMON)), attributes);

		cube = new ModelInstance(cubeModel);
		for (int h = 0; h < HANDS.length; h++) {
			handBoxes[h] = new ModelInstance(handModel);
			handColors[h] = (ColorAttribute)handBoxes[h].materials.get(0).get(ColorAttribute.Diffuse);
			rays[h] = new ModelInstance(rayModel);
			for (int j = 0; j < XrHandJoint.COUNT; j++) joints[h][j] = new ModelInstance(jointModel);
		}

		if (stressCubeCount > 0) {
			stressModel = builder.createBox(0.06f, 0.06f, 0.06f, new Material(ColorAttribute.createDiffuse(Color.TEAL)), attributes);
			stressCubes = new ModelInstance[stressCubeCount];
			int columns = (int)Math.ceil(Math.sqrt(stressCubeCount));
			for (int i = 0; i < stressCubeCount; i++) {
				// a wall 3 m behind the cube, 10 cm grid, centered at 1.5 m height
				float x = (i % columns - columns / 2f) * 0.1f, y = 1.5f + (i / columns - columns / 2f) * 0.1f;
				stressCubes[i] = new ModelInstance(stressModel);
				stressCubes[i].transform.setToTranslation(x, y, -4.5f).rotate(Vector3.Y, 30f).rotate(Vector3.X, 20f);
			}
			Gdx.app.log("gdx-xr", "Stress test: " + stressCubeCount + " cubes, "
				+ (Xr.session.isMultiviewActive() ? "multiview" : "per-eye rendering"));
		}

		createPanel();

		environment = new Environment();
		environment.set(new ColorAttribute(ColorAttribute.AmbientLight, 0.4f, 0.4f, 0.4f, 1f));
		environment.add(new DirectionalLight().set(0.8f, 0.8f, 0.8f, -1f, -0.8f, -0.2f));
	}

	/** Info panel right of the cube, turned towards the user. */
	private void createPanel () {
		skin = XrUiSkins.createBasic(2f);
		panel = new XrUiPanel(512, 256, 0.4f);
		panelInput = new XrUiPanelInput(panel);
		panel.place(new Vector3(0.55f, 1.45f, -1.3f), new Vector3(0f, 1.6f, 0f));
		Table table = new Table(skin);
		table.setFillParent(true);
		infoLabel = new Label("", skin);
		table.add(infoLabel).pad(10f).row();
		TextButton reverse = new TextButton("Reverse spin", skin);
		reverse.addListener(new ChangeListener() {
			@Override
			public void changed (ChangeEvent event, Actor actor) {
				direction = -direction;
			}
		});
		table.add(reverse).pad(10f);
		panel.getStage().addActor(table);
	}

	@Override
	public void render () {
		float delta = Gdx.graphics.getDeltaTime();
		panelInput.update();
		Xr.input.getThumbstick(XrHand.RIGHT, thumbstick);
		float speed = (BASE_DEGREES_PER_SECOND + thumbstick.x * THUMBSTICK_DEGREES_PER_SECOND) * direction;
		angle = (angle + speed * delta) % 360f;
		cube.transform.setToRotation(Vector3.Y, angle).trn(0f, 1.5f, -1.5f);

		for (int h = 0; h < HANDS.length; h++) {
			XrHand hand = HANDS[h];
			boolean active = Xr.input.isControllerActive(hand);

			XrPose grip = Xr.input.getGripPose(hand);
			handVisible[h] = active && grip.isValid();
			if (handVisible[h]) {
				grip.toMatrix(handBoxes[h].transform);
				handColors[h].color.set(Xr.input.isButtonPressed(hand, XrButton.TRIGGER) ? Color.LIME : Color.SKY);
			}

			XrPose aim = Xr.input.getAimPose(hand);
			rayVisible[h] = active && aim.isValid();
			if (rayVisible[h]) aim.toMatrix(rays[h].transform).translate(0f, 0f, -RAY_LENGTH / 2f);

			XrButton vibrateButton = hand == XrHand.RIGHT ? XrButton.A : XrButton.X;
			if (Xr.input.isButtonJustPressed(hand, vibrateButton)) Xr.input.vibrate(hand, 0.6f, 0.15f, 0f);

			boolean tracked = Xr.input.isHandTracked(hand);
			for (int j = 0; j < XrHandJoint.COUNT; j++) {
				XrPose joint = Xr.input.getJointPose(hand, JOINTS[j]);
				jointVisible[h][j] = tracked && joint.isValid();
				if (jointVisible[h][j]) {
					float r = Xr.input.getJointRadius(hand, JOINTS[j]);
					joint.toMatrix(joints[h][j].transform).scale(r, r, r);
				}
			}
		}

		if (Xr.input.isButtonJustPressed(XrHand.RIGHT, XrButton.B) && Xr.session.isPassthroughSupported()) {
			Xr.session.setPassthroughEnabled(!Xr.session.isPassthroughEnabled());
		}

		infoTimer -= delta;
		if (infoTimer <= 0f) {
			infoTimer = 1f;
			info.setLength(0);
			info.append(Xr.session.isMultiviewActive() ? "Multiview" : "Per-eye rendering").append(", ")
				.append(Gdx.graphics.getFramesPerSecond()).append(" fps");
			infoLabel.setText(info);
		}
		panel.update(delta);

		if (stressCubeCount > 0) {
			statsTimer += delta;
			if (statsTimer >= 2f && renderFrames > 0) {
				Gdx.app.log("gdx-xr", "Eye rendering CPU time: " + (renderNanos / renderFrames / 1000) / 1000f + " ms/frame ("
					+ (Xr.session.isMultiviewActive() ? "multiview" : "per-eye") + ", " + Gdx.graphics.getFramesPerSecond() + " fps)");
				statsTimer = 0f;
				renderNanos = 0;
				renderFrames = 0;
			}
		}
	}

	/** Per-eye path: called twice per frame. */
	@Override
	public void renderEye (PerspectiveCamera eyeCamera, int eyeIndex) {
		long start = System.nanoTime();
		drawScene(eyeCamera);
		renderNanos += System.nanoTime() - start;
		if (eyeIndex == 1) renderFrames++;
	}

	/** Multiview path: called once per frame, every draw call renders both eyes. */
	@Override
	public void renderEyes (XrStereoCamera camera) {
		long start = System.nanoTime();
		drawScene(camera);
		renderNanos += System.nanoTime() - start;
		renderFrames++;
	}

	private void drawScene (Camera camera) {
		// alpha 0 lets passthrough show through wherever nothing is drawn
		if (Xr.session.isPassthroughEnabled()) Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
		else Gdx.gl.glClearColor(0.1f, 0.12f, 0.16f, 1f);
		Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
		batch.begin(camera);
		batch.render(cube, environment);
		panel.render(batch);
		if (stressCubes != null) {
			for (ModelInstance stressCube : stressCubes) batch.render(stressCube, environment);
		}
		for (int h = 0; h < HANDS.length; h++) {
			if (handVisible[h]) batch.render(handBoxes[h], environment);
			if (rayVisible[h]) batch.render(rays[h], environment);
			for (int j = 0; j < XrHandJoint.COUNT; j++) {
				if (jointVisible[h][j]) batch.render(joints[h][j], environment);
			}
		}
		batch.end();
	}

	@Override
	public void dispose () {
		batch.dispose();
		cubeModel.dispose();
		handModel.dispose();
		rayModel.dispose();
		jointModel.dispose();
		if (stressModel != null) stressModel.dispose();
		panel.dispose();
		skin.dispose();
	}
}

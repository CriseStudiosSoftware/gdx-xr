package com.crisestudios.gdx.xr.examples.orbs;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.audio.Sound;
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
import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.CharArray;
import com.crisestudios.gdx.xr.Xr;
import com.crisestudios.gdx.xr.XrApplicationAdapter;
import com.crisestudios.gdx.xr.XrButton;
import com.crisestudios.gdx.xr.XrHand;
import com.crisestudios.gdx.xr.XrHandJoint;
import com.crisestudios.gdx.xr.XrPose;
import com.crisestudios.gdx.xr.XrSpatialSound;
import com.crisestudios.gdx.xr.XrUiPanel;
import com.crisestudios.gdx.xr.XrUiPanelInput;
import com.crisestudios.gdx.xr.XrUiSkins;

/**
 * Orb Popper: a small game that uses most of the gdx-xr API.
 * <ul>
 * <li>Colored orbs float around you; pop as many as possible in {@value #ROUND_SECONDS} seconds.
 * Gold orbs are smaller, move more and count {@value #GOLD_POINTS} points.</li>
 * <li>Controllers: point with the aim ray (it turns green on a target) and pull the trigger; a hit
 * vibrates the controller.</li>
 * <li>Hand tracking: poke an orb with your index fingertip, or point and pinch if the runtime offers a
 * hand aim ray; finger joints are shown as small spheres.</li>
 * <li>Pop the white orb to start a round. B (right controller) toggles passthrough.</li>
 * <li>A scoreboard panel shows score, time and the best score (saved in preferences).</li>
 * <li>Sounds are placed in space with {@link XrSpatialSound}: pops come from the orb, round start/end and
 * the countdown ticks from the scoreboard.</li>
 * <li>Between rounds a Scene2D menu panel ({@link XrUiPanel}) offers start, passthrough, volume and
 * reset; use it with the controller ray + trigger, a pinch, or by poking it with a fingertip.</li>
 * </ul>
 * Orbs spawn around the direction you look. Nothing is allocated per frame except when the
 * scoreboard text changes (about once per second).
 */
public class OrbPopperXr extends XrApplicationAdapter {

	static final int ROUND_SECONDS = 60;
	static final int GOLD_POINTS = 3;
	private static final int ORB_COUNT = 7;
	private static final float ORB_RADIUS = 0.09f, GOLD_RADIUS = 0.06f, START_RADIUS = 0.14f;
	private static final float GOLD_CHANCE = 0.15f;
	private static final float MAX_RAY = 6f;
	private static final XrHand[] HANDS = XrHand.values();
	private static final XrHandJoint[] JOINTS = XrHandJoint.values();
	private static final Color[] COLORS = {Color.CORAL, Color.SKY, Color.LIME, Color.VIOLET, Color.ORANGE, Color.CYAN};

	private enum Phase {
		READY, PLAYING
	}

	private ModelBatch batch;
	private Environment environment;
	private Model orbModel, controllerModel, rayModel, jointModel;
	private final Orb[] orbs = new Orb[ORB_COUNT];
	private Orb startOrb;
	private Scoreboard scoreboard;
	private final Vector3 boardPosition = new Vector3();

	/** Null if audio is disabled ({@code Gdx.audio == null}). */
	private Sound popSound, goldSound, startSound, endSound, tickSound;
	private final XrSpatialSound spatial = new XrSpatialSound();
	private float volume = 1f;

	private XrUiPanel menu;
	private XrUiPanelInput menuInput;
	private Skin skin;
	private Label bestLabel;
	private CheckBox passthroughBox;

	private final ModelInstance[] controllers = new ModelInstance[HANDS.length];
	private final ModelInstance[] rays = new ModelInstance[HANDS.length];
	private final ColorAttribute[] rayColors = new ColorAttribute[HANDS.length];
	private final boolean[] controllerVisible = new boolean[HANDS.length];
	private final boolean[] rayVisible = new boolean[HANDS.length];
	private final ModelInstance[][] joints = new ModelInstance[HANDS.length][XrHandJoint.COUNT];
	private final boolean[][] jointVisible = new boolean[HANDS.length][XrHandJoint.COUNT];

	private Phase phase = Phase.READY;
	private float timeLeft;
	private int score, lastScore = -1, best, shownSeconds = -1;
	private boolean boardDirty = true;
	private Preferences preferences;

	private final Ray ray = new Ray();
	private final Vector3 hit = new Vector3(), tmp = new Vector3(), forward = new Vector3(), headPosition = new Vector3();
	private final CharArray title = new CharArray(), line = new CharArray();

	@Override
	public void create () {
		batch = new ModelBatch();
		environment = new Environment();
		environment.set(new ColorAttribute(ColorAttribute.AmbientLight, 0.45f, 0.45f, 0.5f, 1f));
		environment.add(new DirectionalLight().set(0.8f, 0.8f, 0.75f, -0.4f, -1f, -0.3f));

		ModelBuilder builder = new ModelBuilder();
		long attributes = VertexAttributes.Usage.Position | VertexAttributes.Usage.Normal;
		orbModel = builder.createSphere(2f, 2f, 2f, 24, 16, new Material(ColorAttribute.createDiffuse(Color.WHITE)), attributes);
		jointModel = builder.createSphere(2f, 2f, 2f, 8, 6, new Material(ColorAttribute.createDiffuse(Color.SALMON)), attributes);
		controllerModel = builder.createBox(0.04f, 0.04f, 0.1f, new Material(ColorAttribute.createDiffuse(Color.LIGHT_GRAY)),
			attributes);
		rayModel = builder.createBox(0.003f, 0.003f, 1f, new Material(ColorAttribute.createDiffuse(Color.WHITE)), attributes);

		for (int i = 0; i < ORB_COUNT; i++) orbs[i] = new Orb(orbModel);
		startOrb = new Orb(orbModel);
		for (int h = 0; h < HANDS.length; h++) {
			controllers[h] = new ModelInstance(controllerModel);
			rays[h] = new ModelInstance(rayModel);
			rayColors[h] = (ColorAttribute)rays[h].materials.get(0).get(ColorAttribute.Diffuse);
			for (int j = 0; j < XrHandJoint.COUNT; j++) joints[h][j] = new ModelInstance(jointModel);
		}

		scoreboard = new Scoreboard();
		if (Gdx.audio != null) {
			popSound = Gdx.audio.newSound(Gdx.files.internal("sounds/pop.wav"));
			goldSound = Gdx.audio.newSound(Gdx.files.internal("sounds/gold.wav"));
			startSound = Gdx.audio.newSound(Gdx.files.internal("sounds/start.wav"));
			endSound = Gdx.audio.newSound(Gdx.files.internal("sounds/end.wav"));
			tickSound = Gdx.audio.newSound(Gdx.files.internal("sounds/tick.wav"));
		}
		preferences = Gdx.app.getPreferences("gdx-xr-orb-popper");
		best = preferences.getInteger("best", 0);
		createMenu();
		readHead();
		enterReady();
	}

	/** The Scene2D menu: 720 x 560 px on a 60 cm wide panel. */
	private void createMenu () {
		skin = XrUiSkins.createBasic(2f);
		menu = new XrUiPanel(720, 560, 0.6f);
		menuInput = new XrUiPanelInput(menu);

		Table table = new Table(skin);
		table.setFillParent(true);
		table.defaults().pad(10f).fillX();

		Label title = new Label("Orb Popper", skin);
		title.setFontScale(3f);
		title.setColor(Color.SKY);
		table.add(title).center().fill(false).row();

		TextButton start = new TextButton("Start round", skin);
		start.addListener(new ChangeListener() {
			@Override
			public void changed (ChangeEvent event, Actor actor) {
				if (phase == Phase.READY) {
					startOrb.deactivate(-1f);
					startRound(); // plays the start sound
				}
			}
		});
		table.add(start).row();

		passthroughBox = new CheckBox(" Passthrough (B)", skin);
		passthroughBox.setDisabled(!Xr.session.isPassthroughSupported());
		passthroughBox.addListener(new ChangeListener() {
			@Override
			public void changed (ChangeEvent event, Actor actor) {
				if (Xr.session.isPassthroughSupported()) Xr.session.setPassthroughEnabled(passthroughBox.isChecked());
			}
		});
		table.add(passthroughBox).left().fill(false).row();

		Table volumeRow = new Table(skin);
		volumeRow.add(new Label("Volume", skin)).padRight(16f);
		final Slider volumeSlider = new Slider(0f, 1f, 0.05f, false, skin);
		volumeSlider.setValue(volume);
		volumeSlider.addListener(new ChangeListener() {
			@Override
			public void changed (ChangeEvent event, Actor actor) {
				volume = volumeSlider.getValue();
				if (!volumeSlider.isDragging()) playAt(popSound, boardPosition, 0.8f, 1f);
			}
		});
		volumeRow.add(volumeSlider).growX();
		table.add(volumeRow).row();

		bestLabel = new Label("", skin);
		table.add(bestLabel).center().fill(false).expandY().row();

		TextButton reset = new TextButton("Reset best score", skin);
		reset.addListener(new ChangeListener() {
			@Override
			public void changed (ChangeEvent event, Actor actor) {
				best = 0;
				preferences.putInteger("best", 0);
				preferences.flush();
				updateBestLabel();
				boardDirty = true;
			}
		});
		table.add(reset).row();

		menu.getStage().addActor(table);
		updateBestLabel();
	}

	private void updateBestLabel () {
		bestLabel.setText("Best score: " + best);
	}

	// --- game flow ---

	private void enterReady () {
		phase = Phase.READY;
		for (Orb orb : orbs) orb.deactivate(-1f);
		placeInFront(1.0f, 0f, -0.15f);
		startOrb.spawn(tmp.x, tmp.y, tmp.z, START_RADIUS, 0, Color.WHITE);
		placeScoreboard();
		boardDirty = true;
		if (menu != null) {
			placeInFront(1.0f, -38f, -0.05f);
			menu.place(tmp, headPosition);
			menu.setVisible(true);
			updateBestLabel();
		}
	}

	private void startRound () {
		phase = Phase.PLAYING;
		score = 0;
		timeLeft = ROUND_SECONDS;
		for (int i = 0; i < ORB_COUNT; i++) orbs[i].deactivate(0.15f * i);
		menu.setVisible(false);
		placeScoreboard();
		boardDirty = true;
		playAt(startSound, boardPosition, 0.8f, 1f);
	}

	private void endRound () {
		if (score > best) {
			best = score;
			preferences.putInteger("best", best);
			preferences.flush();
		}
		lastScore = score;
		enterReady();
		playAt(endSound, boardPosition, 0.8f, 1f);
	}

	/** Scores an orb and starts its pop animation. */
	private void popOrb (Orb orb, XrHand byController) {
		orb.pop();
		if (orb.points > 1) playAt(goldSound, orb.center, 0.9f, 1f);
		else if (orb != startOrb) playAt(popSound, orb.center, 0.8f, MathUtils.random(0.85f, 1.2f));
		if (byController != null) Xr.input.vibrate(byController, orb.points > 1 ? 0.9f : 0.5f, 0.08f, 0f);
		if (orb == startOrb) {
			startRound();
		} else {
			score += orb.points;
			boardDirty = true;
		}
	}

	// --- per frame ---

	@Override
	public void render () {
		float delta = Gdx.graphics.getDeltaTime();
		readHead();

		if (Xr.input.isButtonJustPressed(XrHand.RIGHT, XrButton.B) && Xr.session.isPassthroughSupported()) {
			Xr.session.setPassthroughEnabled(!Xr.session.isPassthroughEnabled());
			passthroughBox.setChecked(Xr.session.isPassthroughEnabled());
		}
		// UI first: hands pointing at the menu do not pop orbs
		menuInput.update();

		if (phase == Phase.PLAYING) {
			timeLeft -= delta;
			if (timeLeft <= 0f) {
				timeLeft = 0f;
				endRound();
			} else {
				int seconds = (int)Math.ceil(timeLeft);
				if (seconds != shownSeconds) {
					boardDirty = true;
					if (seconds <= 5) playAt(tickSound, boardPosition, 0.7f, 1f);
				}
			}
		}

		updateOrbs(delta);
		updateControllers();
		updateHands();
		if (boardDirty) redrawScoreboard();
		menu.update(delta);
	}

	private void updateOrbs (float delta) {
		for (Orb orb : orbs) {
			if (orb.state == Orb.State.INACTIVE) {
				if (phase == Phase.PLAYING && orb.timer >= 0f) {
					orb.timer -= delta;
					if (orb.timer < 0f) spawnOrb(orb);
				}
			} else {
				orb.update(delta);
				if (orb.state == Orb.State.POPPING && orb.timer >= Orb.POP_SECONDS) orb.deactivate(MathUtils.random(0.3f, 1.2f));
			}
		}
		if (startOrb.isVisible()) {
			startOrb.update(delta);
			if (startOrb.state == Orb.State.POPPING && startOrb.timer >= Orb.POP_SECONDS) startOrb.deactivate(-1f);
		}
	}

	private void spawnOrb (Orb orb) {
		boolean gold = MathUtils.random() < GOLD_CHANCE;
		placeInFront(MathUtils.random(0.7f, 2.2f), MathUtils.random(-70f, 70f), MathUtils.random(-0.6f, 0.5f));
		orb.spawn(tmp.x, tmp.y, tmp.z, gold ? GOLD_RADIUS : ORB_RADIUS, gold ? GOLD_POINTS : 1,
			gold ? Color.GOLD : COLORS[MathUtils.random(COLORS.length - 1)]);
	}

	/** Controllers: aim ray against all poppable orbs; trigger pops the one hit. */
	private void updateControllers () {
		for (int h = 0; h < HANDS.length; h++) {
			XrHand hand = HANDS[h];
			XrPose aim = Xr.input.getAimPose(hand);
			XrPose grip = Xr.input.getGripPose(hand);
			// With hand tracking the runtime may expose the hand as a simple controller (pinch = select):
			// then only the ray is shown, and pinching pops the targeted orb.
			rayVisible[h] = Xr.input.isControllerActive(hand) && aim.isValid();
			controllerVisible[h] = rayVisible[h] && !Xr.input.isHandTracked(hand) && grip.isValid();
			if (!rayVisible[h]) continue;
			if (controllerVisible[h]) grip.toMatrix(controllers[h].transform);

			ray.origin.set(aim.position);
			ray.direction.set(0f, 0f, -1f);
			aim.orientation.transform(ray.direction);
			Orb target = null;
			float nearest = MAX_RAY;
			boolean onMenu = menuInput.isPointing(hand);
			float menuDistance = menuInput.getRayDistance(hand);
			if (menuDistance >= 0f) nearest = menuDistance; // the menu blocks orbs behind it
			for (int i = -1; i < ORB_COUNT; i++) {
				Orb orb = i < 0 ? startOrb : orbs[i];
				if (!orb.isActive() || !Intersector.intersectRaySphere(ray, orb.center, orb.radius, hit)) continue;
				float distance = hit.dst(ray.origin);
				if (distance < nearest) {
					nearest = distance;
					target = orb;
				}
			}
			rayColors[h].color.set(onMenu ? Color.SKY : target != null ? Color.LIME : Color.WHITE);
			aim.toMatrix(rays[h].transform).translate(0f, 0f, -nearest / 2f).scale(1f, 1f, nearest);
			if (!onMenu && target != null && Xr.input.isButtonJustPressed(hand, XrButton.TRIGGER)) popOrb(target, hand);
		}
	}

	/** Hand tracking: joint spheres, index fingertip pokes orbs. */
	private void updateHands () {
		for (int h = 0; h < HANDS.length; h++) {
			XrHand hand = HANDS[h];
			boolean tracked = Xr.input.isHandTracked(hand);
			for (int j = 0; j < XrHandJoint.COUNT; j++) {
				XrPose joint = Xr.input.getJointPose(hand, JOINTS[j]);
				jointVisible[h][j] = tracked && joint.isValid();
				if (jointVisible[h][j]) {
					float r = Xr.input.getJointRadius(hand, JOINTS[j]);
					joint.toMatrix(joints[h][j].transform).scale(r, r, r);
				}
			}
			if (!tracked || menuInput.isPoking(hand)) continue;
			XrPose tip = Xr.input.getJointPose(hand, XrHandJoint.INDEX_TIP);
			if (!tip.positionValid) continue;
			float tipRadius = Xr.input.getJointRadius(hand, XrHandJoint.INDEX_TIP);
			for (int i = -1; i < ORB_COUNT; i++) {
				Orb orb = i < 0 ? startOrb : orbs[i];
				if (orb.isActive() && tip.position.dst(orb.center) < orb.radius + tipRadius) popOrb(orb, null);
			}
		}
	}

	private void redrawScoreboard () {
		boardDirty = false;
		title.clear();
		line.clear();
		Color titleColor;
		if (phase == Phase.PLAYING) {
			shownSeconds = (int)Math.ceil(timeLeft);
			title.append("Score ").append(score);
			line.append("Time ").append(shownSeconds).append(" s    Best ").append(best);
			titleColor = shownSeconds <= 10 ? Color.SALMON : Color.GOLD;
		} else {
			shownSeconds = -1;
			if (lastScore >= 0) title.append("Time's up! Score ").append(lastScore);
			else title.append("Orb Popper");
			line.append("Pop the white orb to start    Best ").append(best);
			titleColor = Color.SKY;
		}
		scoreboard.redraw(title, line, titleColor);
	}

	// --- placement helpers ---

	/** Reads the head position and its horizontal forward direction (defaults if not tracked yet). */
	private void readHead () {
		XrPose head = Xr.input.getHeadPose();
		if (head.positionValid) headPosition.set(head.position);
		else headPosition.set(0f, 1.6f, 0f);
		forward.set(0f, 0f, -1f);
		if (head.orientationValid) head.orientation.transform(forward);
		forward.y = 0f;
		if (forward.isZero(0.01f)) forward.set(0f, 0f, -1f);
		forward.nor();
	}

	/** Sets {@link #tmp} to a point {@code distance} m in front of the head, turned by {@code yaw}°, offset in height. */
	private void placeInFront (float distance, float yaw, float height) {
		tmp.set(forward).rotate(Vector3.Y, yaw).scl(distance).add(headPosition.x, 0f, headPosition.z);
		tmp.y = MathUtils.clamp(headPosition.y + height, 0.5f, 2.4f);
	}

	private void placeScoreboard () {
		tmp.set(forward).scl(2.4f).add(headPosition.x, 0f, headPosition.z);
		tmp.y = headPosition.y + 0.55f;
		hit.set(headPosition.x, tmp.y, headPosition.z);
		scoreboard.place(tmp, hit);
		boardPosition.set(tmp);
	}

	/** Plays a sound from a world position (no-op without audio). */
	private void playAt (Sound sound, Vector3 position, float volume, float pitch) {
		if (sound != null) spatial.play(sound, position, volume * this.volume, pitch);
	}

	// --- drawing ---

	@Override
	public void renderEye (PerspectiveCamera eyeCamera, int eyeIndex) {
		// alpha 0 lets passthrough show through wherever nothing is drawn
		if (Xr.session.isPassthroughEnabled()) Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
		else Gdx.gl.glClearColor(0.04f, 0.05f, 0.09f, 1f);
		Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);

		batch.begin(eyeCamera);
		for (Orb orb : orbs) {
			if (orb.isVisible()) batch.render(orb.instance, environment);
		}
		if (startOrb.isVisible()) batch.render(startOrb.instance, environment);
		for (int h = 0; h < HANDS.length; h++) {
			if (controllerVisible[h]) batch.render(controllers[h], environment);
			if (rayVisible[h]) batch.render(rays[h], environment);
			for (int j = 0; j < XrHandJoint.COUNT; j++) {
				if (jointVisible[h][j]) batch.render(joints[h][j], environment);
			}
		}
		batch.render(scoreboard.instance); // unlit
		menu.render(batch);
		batch.end();
	}

	@Override
	public void dispose () {
		batch.dispose();
		orbModel.dispose();
		jointModel.dispose();
		controllerModel.dispose();
		rayModel.dispose();
		scoreboard.dispose();
		menu.dispose();
		skin.dispose();
		if (popSound != null) {
			popSound.dispose();
			goldSound.dispose();
			startSound.dispose();
			endSound.dispose();
			tickSound.dispose();
		}
	}
}

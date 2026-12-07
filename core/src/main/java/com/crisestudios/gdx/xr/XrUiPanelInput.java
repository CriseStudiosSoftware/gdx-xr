package com.crisestudios.gdx.xr;

import com.badlogic.gdx.math.collision.Ray;

/**
 * Drives an {@link XrUiPanel} from {@link Xr#input}, one pointer per hand (pointer id = {@link XrHand}
 * ordinal):
 * <ul>
 * <li><b>Fingertip poke</b> (tracked hands): the index fingertip near the panel's front shows a cursor
 * and presses when it touches the surface, with a little depth hysteresis against jitter.</li>
 * <li><b>Ray</b> (controllers, or tracked hands via the runtime's aim pose): the aim ray points, the
 * trigger (or pinch) presses. A short vibration confirms a press on controllers.</li>
 * </ul>
 * Only one mode per hand per frame; poke wins while the fingertip is close. Call {@link #update()} in
 * {@code render()} before game logic, and skip game actions for hands where {@link #isPointing} is true.
 */
public class XrUiPanelInput {

	private static final XrHand[] HANDS = XrHand.values();

	/** Fingertip distance (m, surface to joint sphere) below which a poke presses. Default 0.005. */
	public float pokePressDepth = 0.005f;
	/** Fingertip distance (m) above which a pressed poke releases; must exceed {@link #pokePressDepth}. Default 0.02. */
	public float pokeReleaseDepth = 0.02f;
	/** Fingertip distance in front of the panel (m) within which poke mode is active. Default 0.1. */
	public float pokeHoverDistance = 0.1f;
	/** How far behind the surface (m) the fingertip may go and still count as poking. Default 0.05. */
	public float pokeBehindLimit = 0.05f;
	/** Vibrate controllers briefly on a press. Default {@code true}. */
	public boolean haptics = true;

	private final XrUiPanel panel;
	private final XrPanelHit hit = new XrPanelHit();
	private final Ray ray = new Ray();
	private final boolean[] poking = new boolean[HANDS.length], pokePressed = new boolean[HANDS.length];
	private final boolean[] wasDown = new boolean[HANDS.length];
	private final float[] rayDistance = new float[HANDS.length];

	/** @param panel the panel to drive */
	public XrUiPanelInput (XrUiPanel panel) {
		this.panel = panel;
	}

	/** Reads both hands and feeds the panel's pointers. Call once per frame from {@code render()}. */
	public void update () {
		boolean focused = Xr.session.isFocused();
		for (int h = 0; h < HANDS.length; h++) {
			XrHand hand = HANDS[h];
			rayDistance[h] = -1f;
			if (!panel.isVisible() || !focused) {
				reset(h);
				continue;
			}
			if (!updatePoke(hand, h) && !updateRay(hand, h)) reset(h);
			boolean down = panel.isPointerDown(h);
			if (down && !wasDown[h] && haptics && !poking[h] && !Xr.input.isHandTracked(hand)) {
				Xr.input.vibrate(hand, 0.3f, 0.02f, 0f);
			}
			wasDown[h] = down;
		}
	}

	/** @return true if the fingertip is in poke range (and the panel was fed) */
	private boolean updatePoke (XrHand hand, int h) {
		if (!Xr.input.isHandTracked(hand)) return poking[h] = pokePressed[h] = false;
		XrPose tip = Xr.input.getJointPose(hand, XrHandJoint.INDEX_TIP);
		if (!tip.positionValid) return poking[h] = pokePressed[h] = false;
		panel.project(tip.position, hit);
		float surface = hit.distance - Xr.input.getJointRadius(hand, XrHandJoint.INDEX_TIP);
		boolean inRange = hit.inside && hit.distance < pokeHoverDistance && hit.distance > -pokeBehindLimit;
		boolean captured = poking[h] && panel.isPointerDown(h);
		if (!inRange && !captured) return poking[h] = pokePressed[h] = false; // the ray (or a reset) feeds the pointer
		poking[h] = true;
		pokePressed[h] = pokePressed[h] ? surface < pokeReleaseDepth : surface < pokePressDepth;
		panel.updatePointer(h, hit.inside, hit.pixelX, hit.pixelY, pokePressed[h]);
		return true;
	}

	/** @return true if the hand has an aim ray (and the panel was fed) */
	private boolean updateRay (XrHand hand, int h) {
		XrPose aim = Xr.input.getAimPose(hand);
		if (!Xr.input.isControllerActive(hand) || !aim.isValid()) return false;
		ray.origin.set(aim.position);
		ray.direction.set(0f, 0f, -1f);
		aim.orientation.transform(ray.direction);
		boolean over = panel.raycast(ray, hit);
		boolean pressed = Xr.input.isButtonPressed(hand, XrButton.TRIGGER);
		panel.updatePointer(h, over, hit.pixelX, hit.pixelY, pressed);
		if (over) rayDistance[h] = hit.distance;
		return true;
	}

	private void reset (int h) {
		panel.releasePointer(h);
		poking[h] = pokePressed[h] = wasDown[h] = false;
	}

	/**
	 * @param hand which hand
	 * @return {@code true} if the hand points at the panel or holds a press on it: the game should ignore
	 *         that hand's trigger/poke this frame
	 */
	public boolean isPointing (XrHand hand) {
		return panel.isPointerActive(hand.ordinal());
	}

	/**
	 * @param hand which hand
	 * @return {@code true} if the hand interacts by fingertip (poke) rather than by ray
	 */
	public boolean isPoking (XrHand hand) {
		return poking[hand.ordinal()];
	}

	/**
	 * @param hand which hand
	 * @return distance (m) from the aim pose to the panel hit, or {@code -1} if the ray is not on the
	 *         panel; use it to shorten a drawn ray
	 */
	public float getRayDistance (XrHand hand) {
		return rayDistance[hand.ordinal()];
	}
}

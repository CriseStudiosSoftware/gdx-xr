package com.crisestudios.gdx.xr;

import com.badlogic.gdx.math.Vector2;

/**
 * Per-frame controller state shared by all backends: poses, analog values and digital buttons for
 * both hands, with "just pressed / just released" tracking across frames.
 * <p>
 * Backends call {@link #beginFrame()} once per frame, then feed raw values through the setters.
 * {@link XrButton#TRIGGER} and {@link XrButton#SQUEEZE} are derived from the analog values with
 * hysteresis (press at {@value #PRESS_THRESHOLD}, release at {@value #RELEASE_THRESHOLD}) so they
 * behave the same on every controller. No method allocates.
 */
public class XrControllerState {

	/** Analog value at which {@link XrButton#TRIGGER} / {@link XrButton#SQUEEZE} count as pressed. */
	public static final float PRESS_THRESHOLD = 0.55f;
	/** Analog value at which a pressed {@link XrButton#TRIGGER} / {@link XrButton#SQUEEZE} counts as released. */
	public static final float RELEASE_THRESHOLD = 0.45f;

	private static final int HANDS = XrHand.values().length;
	private static final int BUTTONS = XrButton.values().length;

	private final boolean[][] pressed = new boolean[HANDS][BUTTONS];
	private final boolean[][] previous = new boolean[HANDS][BUTTONS];
	private final float[] trigger = new float[HANDS];
	private final float[] squeeze = new float[HANDS];
	private final Vector2[] thumbstick = {new Vector2(), new Vector2()};
	private final boolean[] active = new boolean[HANDS];
	private final XrPose[] grip = {new XrPose(), new XrPose()};
	private final XrPose[] aim = {new XrPose(), new XrPose()};

	/** Starts a new frame: the current button states become the previous ones. */
	public void beginFrame () {
		for (int h = 0; h < HANDS; h++) {
			System.arraycopy(pressed[h], 0, previous[h], 0, BUTTONS);
		}
	}

	/**
	 * Releases all buttons, zeroes analog values and marks the hand inactive with invalid poses.
	 * Used when the controller is lost or the session is not focused.
	 *
	 * @param hand which hand
	 */
	public void reset (XrHand hand) {
		int h = hand.ordinal();
		for (int b = 0; b < BUTTONS; b++) pressed[h][b] = false;
		trigger[h] = 0f;
		squeeze[h] = 0f;
		thumbstick[h].setZero();
		active[h] = false;
		grip[h].positionValid = grip[h].orientationValid = false;
		aim[h].positionValid = aim[h].orientationValid = false;
	}

	/**
	 * @param hand   which hand
	 * @param active {@code true} if the controller is connected and delivering input
	 */
	public void setActive (XrHand hand, boolean active) {
		this.active[hand.ordinal()] = active;
	}

	/**
	 * Sets a digital button. For {@link XrButton#TRIGGER} and {@link XrButton#SQUEEZE} prefer
	 * {@link #setTrigger} / {@link #setSqueeze}, which derive the button from the analog value.
	 *
	 * @param hand   which hand
	 * @param button which button
	 * @param down   {@code true} while held
	 */
	public void setButton (XrHand hand, XrButton button, boolean down) {
		pressed[hand.ordinal()][button.ordinal()] = down;
	}

	/**
	 * Sets the trigger value and derives {@link XrButton#TRIGGER} with hysteresis.
	 *
	 * @param hand  which hand
	 * @param value trigger value in {@code [0, 1]}
	 */
	public void setTrigger (XrHand hand, float value) {
		trigger[hand.ordinal()] = value;
		applyThreshold(hand.ordinal(), XrButton.TRIGGER.ordinal(), value);
	}

	/**
	 * Sets the squeeze value and derives {@link XrButton#SQUEEZE} with hysteresis.
	 *
	 * @param hand  which hand
	 * @param value squeeze value in {@code [0, 1]}
	 */
	public void setSqueeze (XrHand hand, float value) {
		squeeze[hand.ordinal()] = value;
		applyThreshold(hand.ordinal(), XrButton.SQUEEZE.ordinal(), value);
	}

	private void applyThreshold (int h, int b, float value) {
		if (pressed[h][b]) {
			if (value <= RELEASE_THRESHOLD) pressed[h][b] = false;
		} else if (value >= PRESS_THRESHOLD) {
			pressed[h][b] = true;
		}
	}

	/**
	 * @param hand which hand
	 * @param x    thumbstick x in {@code [-1, 1]}, right positive
	 * @param y    thumbstick y in {@code [-1, 1]}, up positive
	 */
	public void setThumbstick (XrHand hand, float x, float y) {
		thumbstick[hand.ordinal()].set(x, y);
	}

	/**
	 * @param hand which hand
	 * @return the grip pose instance owned by this state; backends write into it directly
	 */
	public XrPose getGripPose (XrHand hand) {
		return grip[hand.ordinal()];
	}

	/**
	 * @param hand which hand
	 * @return the aim pose instance owned by this state; backends write into it directly
	 */
	public XrPose getAimPose (XrHand hand) {
		return aim[hand.ordinal()];
	}

	/**
	 * @param hand which hand
	 * @return {@code true} if the controller is connected and delivering input
	 */
	public boolean isActive (XrHand hand) {
		return active[hand.ordinal()];
	}

	/**
	 * @param hand   which hand
	 * @param button which button
	 * @return {@code true} while the button is held
	 */
	public boolean isPressed (XrHand hand, XrButton button) {
		return pressed[hand.ordinal()][button.ordinal()];
	}

	/**
	 * @param hand   which hand
	 * @param button which button
	 * @return {@code true} only in the frame the button went down
	 */
	public boolean isJustPressed (XrHand hand, XrButton button) {
		int h = hand.ordinal(), b = button.ordinal();
		return pressed[h][b] && !previous[h][b];
	}

	/**
	 * @param hand   which hand
	 * @param button which button
	 * @return {@code true} only in the frame the button was released
	 */
	public boolean isJustReleased (XrHand hand, XrButton button) {
		int h = hand.ordinal(), b = button.ordinal();
		return !pressed[h][b] && previous[h][b];
	}

	/**
	 * @param hand which hand
	 * @return trigger value in {@code [0, 1]}
	 */
	public float getTrigger (XrHand hand) {
		return trigger[hand.ordinal()];
	}

	/**
	 * @param hand which hand
	 * @return squeeze value in {@code [0, 1]}
	 */
	public float getSqueeze (XrHand hand) {
		return squeeze[hand.ordinal()];
	}

	/**
	 * @param hand which hand
	 * @param out  receives the thumbstick position
	 * @return {@code out}
	 */
	public Vector2 getThumbstick (XrHand hand, Vector2 out) {
		return out.set(thumbstick[hand.ordinal()]);
	}
}

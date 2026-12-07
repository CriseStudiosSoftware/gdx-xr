package com.crisestudios.gdx.xr.lwjgl3;

import com.badlogic.gdx.math.Vector2;
import com.crisestudios.gdx.xr.XrButton;
import com.crisestudios.gdx.xr.XrControllerState;
import com.crisestudios.gdx.xr.XrHand;
import com.crisestudios.gdx.xr.XrHandJoint;
import com.crisestudios.gdx.xr.XrHandJoints;
import com.crisestudios.gdx.xr.XrInput;
import com.crisestudios.gdx.xr.XrPose;

/**
 * Desktop {@link XrInput}: head pose from the VIEW space, controllers from the OpenXR action
 * system ({@link XrControllers}) via a shared {@link XrControllerState}.
 */
final class Lwjgl3XrInput implements XrInput {

	final XrPose head = new XrPose();
	final XrControllerState controllers = new XrControllerState();
	/** Set by {@link XrRuntime} once the actions exist; {@code null} before. */
	XrControllers actions;
	/** Written by {@link XrHandTracking}; stays untracked without hand tracking. */
	final XrHandJoints hands = new XrHandJoints();

	@Override
	public XrPose getHeadPose () {
		return head;
	}

	@Override
	public XrPose getGripPose (XrHand hand) {
		return controllers.getGripPose(hand);
	}

	@Override
	public XrPose getAimPose (XrHand hand) {
		return controllers.getAimPose(hand);
	}

	@Override
	public boolean isControllerActive (XrHand hand) {
		return controllers.isActive(hand);
	}

	@Override
	public boolean isButtonPressed (XrHand hand, XrButton button) {
		return controllers.isPressed(hand, button);
	}

	@Override
	public boolean isButtonJustPressed (XrHand hand, XrButton button) {
		return controllers.isJustPressed(hand, button);
	}

	@Override
	public boolean isButtonJustReleased (XrHand hand, XrButton button) {
		return controllers.isJustReleased(hand, button);
	}

	@Override
	public float getTrigger (XrHand hand) {
		return controllers.getTrigger(hand);
	}

	@Override
	public float getSqueeze (XrHand hand) {
		return controllers.getSqueeze(hand);
	}

	@Override
	public Vector2 getThumbstick (XrHand hand, Vector2 out) {
		return controllers.getThumbstick(hand, out);
	}

	@Override
	public void vibrate (XrHand hand, float amplitude, float durationSeconds, float frequencyHz) {
		if (actions != null) actions.vibrate(hand, amplitude, durationSeconds, frequencyHz);
	}

	@Override
	public void stopVibration (XrHand hand) {
		if (actions != null) actions.stopVibration(hand);
	}

	@Override
	public boolean isHandTracked (XrHand hand) {
		return hands.isTracked(hand);
	}

	@Override
	public XrPose getJointPose (XrHand hand, XrHandJoint joint) {
		return hands.getPose(hand, joint);
	}

	@Override
	public float getJointRadius (XrHand hand, XrHandJoint joint) {
		return hands.getRadius(hand, joint);
	}
}

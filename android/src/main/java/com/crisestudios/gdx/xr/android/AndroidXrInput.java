package com.crisestudios.gdx.xr.android;

import static com.crisestudios.gdx.xr.android.XrNative.*;

import com.badlogic.gdx.math.Vector2;
import com.crisestudios.gdx.xr.XrButton;
import com.crisestudios.gdx.xr.XrControllerState;
import com.crisestudios.gdx.xr.XrHand;
import com.crisestudios.gdx.xr.XrHandJoint;
import com.crisestudios.gdx.xr.XrHandJoints;
import com.crisestudios.gdx.xr.XrInput;
import com.crisestudios.gdx.xr.XrPose;
import java.nio.ByteBuffer;

/**
 * Quest {@link XrInput}: head pose from the VIEW space, controllers from the OpenXR action system
 * (native side, {@code gdxxr.cpp}) via the shared buffer into an {@link XrControllerState}.
 * Same actions, bindings and semantics as the desktop backend. Does not allocate.
 */
final class AndroidXrInput implements XrInput {

	private static final XrHand[] HANDS = XrHand.values();
	private static final XrButton[] BUTTONS = XrButton.values();

	final XrPose head = new XrPose();
	final XrControllerState controllers = new XrControllerState();
	final XrHandJoints hands = new XrHandJoints();
	/** Set once the native session exists; haptics are ignored before. */
	boolean ready;

	/** Copies this frame's controller records from the native buffer (written by {@code nBeginFrame}). */
	void update (ByteBuffer buffer) {
		controllers.beginFrame();
		for (int h = 0; h < HANDS.length; h++) {
			XrHand hand = HANDS[h];
			int base = OFF_HANDS + h * HAND_STRIDE;
			int flags = buffer.getInt(base + HAND_FLAGS);
			if ((flags & 1) == 0) {
				controllers.reset(hand);
				continue;
			}
			controllers.setActive(hand, true);
			controllers.setTrigger(hand, buffer.getFloat(base + HAND_TRIGGER));
			controllers.setSqueeze(hand, buffer.getFloat(base + HAND_SQUEEZE));
			controllers.setThumbstick(hand, buffer.getFloat(base + HAND_THUMBSTICK), buffer.getFloat(base + HAND_THUMBSTICK + 4));
			int buttons = buffer.getInt(base + HAND_BUTTONS);
			for (int b = 0; b < BUTTON_COUNT; b++) controllers.setButton(hand, BUTTONS[b], (buttons & (1 << b)) != 0);

			XrPose grip = controllers.getGripPose(hand);
			XrAndroidRuntime.readPose(buffer, base + HAND_GRIP_POSE, grip);
			grip.orientationValid = (flags & 2) != 0;
			grip.positionValid = (flags & 4) != 0;
			XrPose aim = controllers.getAimPose(hand);
			XrAndroidRuntime.readPose(buffer, base + HAND_AIM_POSE, aim);
			aim.orientationValid = (flags & 8) != 0;
			aim.positionValid = (flags & 16) != 0;
		}
		updateHands(buffer);
	}

	private void updateHands (ByteBuffer buffer) {
		for (int h = 0; h < HANDS.length; h++) {
			XrHand hand = HANDS[h];
			int base = OFF_JOINTS + h * JOINTS_HAND_STRIDE;
			if (buffer.getInt(base) == 0) {
				if (hands.isTracked(hand)) hands.reset(hand);
				continue;
			}
			hands.setTracked(hand, true);
			for (int j = 0; j < XrHandJoint.COUNT; j++) {
				int offset = base + 4 + j * JOINT_STRIDE;
				XrPose pose = hands.getPose(hand, j);
				XrAndroidRuntime.readPose(buffer, offset, pose);
				hands.setRadius(hand, j, buffer.getFloat(offset + 28));
				int flags = buffer.getInt(offset + 32);
				pose.orientationValid = (flags & 1) != 0;
				pose.positionValid = (flags & 2) != 0;
			}
		}
	}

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

	/** Must be called on the render thread (i.e. from the listener). */
	@Override
	public void vibrate (XrHand hand, float amplitude, float durationSeconds, float frequencyHz) {
		if (ready) XrNative.nVibrate(hand.ordinal(), amplitude, durationSeconds <= 0f ? 0L : (long)(durationSeconds * 1e9), frequencyHz);
	}

	/** Must be called on the render thread (i.e. from the listener). */
	@Override
	public void stopVibration (XrHand hand) {
		if (ready) XrNative.nStopVibration(hand.ordinal());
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

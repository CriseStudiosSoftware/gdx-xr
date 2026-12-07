package com.crisestudios.gdx.xr;

import com.badlogic.gdx.math.Vector2;

/**
 * Head, controller and hand-tracking input. Obtain it via {@link Xr#input}. Values are updated once per frame,
 * before {@link XrApplicationListener#render()}, and are expressed in the tracking space
 * (right-handed, Y up, meters, same as libGDX 3D).
 * <p>
 * Pose getters return instances owned by the backend that are overwritten every frame. They never
 * allocate; copy them with {@link XrPose#set(XrPose)} if you need to keep a value.
 */
public interface XrInput {

	/** @return the head (view space) pose; never {@code null}, check its validity flags */
	XrPose getHeadPose ();

	/**
	 * @param hand which controller
	 * @return the grip pose (where the hand holds the controller), for rendering held objects;
	 *         never {@code null}, check its validity flags
	 */
	XrPose getGripPose (XrHand hand);

	/**
	 * @param hand which controller
	 * @return the aim pose (pointing ray: position = ray origin, -Z = direction), for pointing and
	 *         selection; never {@code null}, check its validity flags
	 */
	XrPose getAimPose (XrHand hand);

	/**
	 * @param hand which controller
	 * @return {@code true} if the controller is connected and its input is active this frame
	 */
	boolean isControllerActive (XrHand hand);

	/**
	 * @param hand   which controller
	 * @param button which button
	 * @return {@code true} while the button is held down
	 */
	boolean isButtonPressed (XrHand hand, XrButton button);

	/**
	 * @param hand   which controller
	 * @param button which button
	 * @return {@code true} only in the frame in which the button went down
	 */
	boolean isButtonJustPressed (XrHand hand, XrButton button);

	/**
	 * @param hand   which controller
	 * @param button which button
	 * @return {@code true} only in the frame in which the button was released
	 */
	boolean isButtonJustReleased (XrHand hand, XrButton button);

	/**
	 * @param hand which controller
	 * @return index trigger value in {@code [0, 1]}
	 */
	float getTrigger (XrHand hand);

	/**
	 * @param hand which controller
	 * @return grip / squeeze value in {@code [0, 1]}
	 */
	float getSqueeze (XrHand hand);

	/**
	 * @param hand which controller
	 * @param out  vector receiving the thumbstick position, each axis in {@code [-1, 1]}
	 *             (x = right, y = up)
	 * @return {@code out}, for chaining
	 */
	Vector2 getThumbstick (XrHand hand, Vector2 out);

	/**
	 * Starts a haptic vibration on a controller, replacing any running one.
	 *
	 * @param hand            which controller
	 * @param amplitude       strength in {@code [0, 1]}
	 * @param durationSeconds duration in seconds; {@code 0} lets the runtime pick a minimal pulse
	 * @param frequencyHz     frequency in Hz; {@code 0} lets the runtime pick an optimal frequency
	 */
	void vibrate (XrHand hand, float amplitude, float durationSeconds, float frequencyHz);

	/**
	 * Stops any running haptic vibration on a controller.
	 *
	 * @param hand which controller
	 */
	void stopVibration (XrHand hand);

	/**
	 * Hand tracking (the user's real hands, without controllers). Only delivered if the backend and
	 * runtime support it and it is enabled in the backend configuration.
	 *
	 * @param hand which hand
	 * @return {@code true} if the hand is tracked this frame
	 */
	boolean isHandTracked (XrHand hand);

	/**
	 * @param hand  which hand
	 * @param joint which joint
	 * @return the joint pose; never {@code null}, invalid while the hand is not tracked
	 */
	XrPose getJointPose (XrHand hand, XrHandJoint joint);

	/**
	 * @param hand  which hand
	 * @param joint which joint
	 * @return the joint radius in meters (e.g. for drawing spheres or collision), 0 if untracked
	 */
	float getJointRadius (XrHand hand, XrHandJoint joint);
}

package com.crisestudios.gdx.xr;

/**
 * Per-frame hand-tracking state shared by all backends: whether each hand is tracked, and the pose
 * and radius of its {@link XrHandJoint joints}. Backends write it once per frame; no method allocates.
 */
public class XrHandJoints {

	private static final int HANDS = XrHand.values().length;

	private final boolean[] tracked = new boolean[HANDS];
	private final XrPose[][] poses = new XrPose[HANDS][XrHandJoint.COUNT];
	private final float[][] radii = new float[HANDS][XrHandJoint.COUNT];

	/** Creates the state with both hands untracked. */
	public XrHandJoints () {
		for (int h = 0; h < HANDS; h++) {
			for (int j = 0; j < XrHandJoint.COUNT; j++) poses[h][j] = new XrPose();
		}
	}

	/**
	 * Marks a hand as untracked and all its joint poses as invalid.
	 *
	 * @param hand which hand
	 */
	public void reset (XrHand hand) {
		int h = hand.ordinal();
		tracked[h] = false;
		for (int j = 0; j < XrHandJoint.COUNT; j++) {
			poses[h][j].positionValid = poses[h][j].orientationValid = false;
			radii[h][j] = 0f;
		}
	}

	/**
	 * @param hand    which hand
	 * @param tracked {@code true} if the hand is tracked this frame
	 */
	public void setTracked (XrHand hand, boolean tracked) {
		this.tracked[hand.ordinal()] = tracked;
	}

	/**
	 * @param hand   which hand
	 * @param joint  joint index ({@link XrHandJoint#ordinal()})
	 * @param radius joint radius in meters
	 */
	public void setRadius (XrHand hand, int joint, float radius) {
		radii[hand.ordinal()][joint] = radius;
	}

	/**
	 * @param hand which hand
	 * @return {@code true} if the hand is currently tracked
	 */
	public boolean isTracked (XrHand hand) {
		return tracked[hand.ordinal()];
	}

	/**
	 * @param hand  which hand
	 * @param joint joint index ({@link XrHandJoint#ordinal()})
	 * @return the mutable pose of the joint, for backends to write and applications to read
	 */
	public XrPose getPose (XrHand hand, int joint) {
		return poses[hand.ordinal()][joint];
	}

	/**
	 * @param hand  which hand
	 * @param joint which joint
	 * @return the joint pose; never {@code null}, check its validity flags
	 */
	public XrPose getPose (XrHand hand, XrHandJoint joint) {
		return poses[hand.ordinal()][joint.ordinal()];
	}

	/**
	 * @param hand  which hand
	 * @param joint which joint
	 * @return joint radius in meters (0 if untracked)
	 */
	public float getRadius (XrHand hand, XrHandJoint joint) {
		return radii[hand.ordinal()][joint.ordinal()];
	}
}

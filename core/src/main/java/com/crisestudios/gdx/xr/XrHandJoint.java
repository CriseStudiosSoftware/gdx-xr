package com.crisestudios.gdx.xr;

/**
 * The 26 hand-tracking joints, in the order of OpenXR's {@code XR_EXT_hand_tracking}
 * ({@code XrHandJointEXT}). Joint poses: position = joint center, -Z points along the bone towards the
 * fingertip, Y points out of the back of the hand.
 */
public enum XrHandJoint {
	PALM,
	WRIST,
	THUMB_METACARPAL,
	THUMB_PROXIMAL,
	THUMB_DISTAL,
	THUMB_TIP,
	INDEX_METACARPAL,
	INDEX_PROXIMAL,
	INDEX_INTERMEDIATE,
	INDEX_DISTAL,
	INDEX_TIP,
	MIDDLE_METACARPAL,
	MIDDLE_PROXIMAL,
	MIDDLE_INTERMEDIATE,
	MIDDLE_DISTAL,
	MIDDLE_TIP,
	RING_METACARPAL,
	RING_PROXIMAL,
	RING_INTERMEDIATE,
	RING_DISTAL,
	RING_TIP,
	LITTLE_METACARPAL,
	LITTLE_PROXIMAL,
	LITTLE_INTERMEDIATE,
	LITTLE_DISTAL,
	LITTLE_TIP;

	/** Number of joints per hand. */
	public static final int COUNT = 26;
}

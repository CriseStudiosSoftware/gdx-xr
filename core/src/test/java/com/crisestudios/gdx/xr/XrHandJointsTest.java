package com.crisestudios.gdx.xr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class XrHandJointsTest {

	@Test
	void jointCountMatchesOpenXr () {
		assertEquals(XrHandJoint.COUNT, XrHandJoint.values().length);
		assertEquals(25, XrHandJoint.LITTLE_TIP.ordinal()); // XR_HAND_JOINT_LITTLE_TIP_EXT
	}

	@Test
	void resetInvalidatesHand () {
		XrHandJoints joints = new XrHandJoints();
		joints.setTracked(XrHand.LEFT, true);
		XrPose tip = joints.getPose(XrHand.LEFT, XrHandJoint.INDEX_TIP.ordinal());
		tip.positionValid = tip.orientationValid = true;
		joints.setRadius(XrHand.LEFT, XrHandJoint.INDEX_TIP.ordinal(), 0.01f);
		assertTrue(joints.isTracked(XrHand.LEFT));
		assertTrue(joints.getPose(XrHand.LEFT, XrHandJoint.INDEX_TIP).isValid());

		joints.reset(XrHand.LEFT);
		assertFalse(joints.isTracked(XrHand.LEFT));
		assertFalse(joints.getPose(XrHand.LEFT, XrHandJoint.INDEX_TIP).isValid());
		assertEquals(0f, joints.getRadius(XrHand.LEFT, XrHandJoint.INDEX_TIP));
		assertFalse(joints.isTracked(XrHand.RIGHT));
	}
}

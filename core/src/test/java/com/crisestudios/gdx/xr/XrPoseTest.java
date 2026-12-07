package com.crisestudios.gdx.xr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

class XrPoseTest {

	private static final float EPS = 1e-5f;

	@Test
	void toMatrixRoundTrip () {
		XrPose pose = new XrPose().set(new Vector3(1f, 2f, 3f), new Quaternion(Vector3.Y, 90f));
		Matrix4 m = pose.toMatrix(new Matrix4());

		Vector3 t = m.getTranslation(new Vector3());
		Quaternion r = m.getRotation(new Quaternion(), true);
		assertTrue(t.epsilonEquals(pose.position, EPS));
		assertEquals(1f, Math.abs(r.dot(pose.orientation)), EPS);

		// local -Z rotated 90° about Y points along -X
		Vector3 forward = new Vector3(0, 0, -1).rot(m); // rot() applies only the 3x3 rotation part
		assertTrue(forward.epsilonEquals(-1f, 0f, 0f, EPS));
	}

	@Test
	void validityFlags () {
		XrPose pose = new XrPose();
		assertFalse(pose.isValid());
		pose.set(new Vector3(), new Quaternion());
		assertTrue(pose.isValid());
		XrPose copy = new XrPose().set(pose);
		assertTrue(copy.isValid());
		pose.positionValid = false;
		assertFalse(pose.isValid());
	}
}

package com.crisestudios.gdx.xr;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class XrEyeCameraTest {

	private static final float EPS = 1e-4f;

	@BeforeAll
	static void loadNatives () {
		GdxNativesLoader.load();
	}

	@Test
	void symmetricFovMatchesPerspectiveCamera () {
		float half = (float)Math.toRadians(45);
		XrEyeCamera eye = new XrEyeCamera(1000, 1000);
		eye.near = 0.1f;
		eye.far = 100f;
		eye.setFromView(new XrPose().set(new Vector3(), new Quaternion()), new XrFov(-half, half, half, -half));

		PerspectiveCamera reference = new PerspectiveCamera(90, 1000, 1000);
		reference.near = 0.1f;
		reference.far = 100f;
		reference.position.setZero();
		reference.update();

		assertArrayEquals(reference.projection.val, eye.projection.val, EPS);
		assertEquals(90f, eye.fieldOfView, EPS);
	}

	@Test
	void asymmetricFovMapsFrustumEdgesToNdcBounds () {
		XrFov fov = new XrFov(-0.9f, 0.7f, 0.8f, -0.95f);
		XrEyeCamera eye = new XrEyeCamera(800, 900);
		eye.setFromView(new XrPose().set(new Vector3(), new Quaternion()), fov);

		float d = 5f;
		assertEquals(-1f, new Vector3((float)Math.tan(fov.angleLeft) * d, 0, -d).prj(eye.combined).x, EPS);
		assertEquals(1f, new Vector3((float)Math.tan(fov.angleRight) * d, 0, -d).prj(eye.combined).x, EPS);
		assertEquals(1f, new Vector3(0, (float)Math.tan(fov.angleUp) * d, -d).prj(eye.combined).y, EPS);
		assertEquals(-1f, new Vector3(0, (float)Math.tan(fov.angleDown) * d, -d).prj(eye.combined).y, EPS);
		// near and far planes map to NDC z = -1 / +1
		assertEquals(-1f, new Vector3(0, 0, -eye.near).prj(eye.combined).z, EPS);
		assertEquals(1f, new Vector3(0, 0, -eye.far).prj(eye.combined).z, 1e-3f);
	}

	@Test
	void identityPoseGivesIdentityView () {
		XrEyeCamera eye = new XrEyeCamera(100, 100);
		eye.setFromView(new XrPose().set(new Vector3(), new Quaternion()), new XrFov());
		assertArrayEquals(new Matrix4().val, eye.view.val, EPS);
	}

	@Test
	void viewIsInverseOfPose () {
		XrPose pose = new XrPose().set(new Vector3(0.3f, 1.7f, -2f), new Quaternion().setEulerAngles(35f, -20f, 10f));
		XrEyeCamera eye = new XrEyeCamera(100, 100);
		eye.setFromView(pose, new XrFov());

		Matrix4 expected = pose.toMatrix(new Matrix4()).inv();
		assertArrayEquals(expected.val, eye.view.val, EPS);
		assertEquals(pose.position, eye.position);
	}
}

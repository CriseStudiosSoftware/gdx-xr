package com.crisestudios.gdx.xr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class XrMultiviewTest {

	private static final float EPS = 1e-5f;

	@BeforeAll
	static void loadNatives () {
		GdxNativesLoader.load(); // Frustum.update is native
	}

	@Test
	void stereoCameraCoversBothEyes () {
		XrEyeCamera left = new XrEyeCamera(100, 100), right = new XrEyeCamera(100, 100);
		Quaternion forward = new Quaternion();
		left.setFromView(new XrPose().set(new Vector3(-0.032f, 1.6f, 0f), forward), new XrFov(-0.9f, 0.7f, 0.8f, -0.85f));
		right.setFromView(new XrPose().set(new Vector3(0.032f, 1.6f, 0f), forward), new XrFov(-0.7f, 0.9f, 0.75f, -0.9f));

		XrStereoCamera stereo = new XrStereoCamera(left, right);
		stereo.updateFromEyes();

		assertTrue(stereo.position.epsilonEquals(0f, 1.6f, 0f, EPS));
		assertTrue(stereo.direction.epsilonEquals(0f, 0f, -1f, EPS));
		assertEquals(-0.9f, stereo.fov.angleLeft, EPS);
		assertEquals(0.9f, stereo.fov.angleRight, EPS);
		assertEquals(0.8f, stereo.fov.angleUp, EPS);
		assertEquals(-0.9f, stereo.fov.angleDown, EPS);
		assertTrue(stereo.getEye(0) == left && stereo.getEye(1) == right);
		// a point straight ahead of either eye is inside the combined frustum
		assertTrue(stereo.frustum.pointInFrustum(-0.032f, 1.6f, -2f));
		assertTrue(stereo.frustum.pointInFrustum(0.032f, 1.6f, -2f));
	}

	@Test
	void defaultShaderIsConverted () throws IOException {
		// guards against libGDX changing the uniform declarations the conversion relies on
		// (read like DefaultShader.getDefaultVertexShader(), which needs Gdx.files)
		String vertex;
		try (InputStream in = XrMultiviewTest.class.getResourceAsStream("/com/badlogic/gdx/graphics/g3d/shaders/default.vertex.glsl")) {
			vertex = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		assertTrue(vertex.contains("uniform mat4 u_projViewTrans;"));
		assertTrue(vertex.contains("uniform vec4 u_cameraPosition;"));

		String converted = XrMultiviewShader.toMultiviewVertex(vertex);
		assertFalse(converted.contains("uniform mat4 u_projViewTrans;"));
		assertTrue(converted.contains("uniform mat4 u_projViewTransMV[2];"));
		assertTrue(converted.contains("#define u_projViewTrans u_projViewTransMV[gl_ViewID_OVR]"));
		assertTrue(converted.contains("#define u_cameraPosition u_cameraPositionMV[gl_ViewID_OVR]"));
	}
}

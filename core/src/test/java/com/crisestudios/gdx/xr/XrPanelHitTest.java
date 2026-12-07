package com.crisestudios.gdx.xr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.GdxNativesLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class XrPanelHitTest {

	private static final float EPS = 1e-4f, PX_EPS = 0.01f;
	// 1 m x 0.5 m panel, 1000 x 500 px, at (0, 1.5, -2) facing +Z (towards the origin)
	private static final float W = 1f, H = 0.5f;
	private static final int PW = 1000, PH = 500;

	private final Matrix4 transform = new Matrix4(), inverse = new Matrix4();
	private final XrPanelHit hit = new XrPanelHit();

	@BeforeAll
	static void loadNatives () {
		GdxNativesLoader.load(); // Matrix4.inv is native
	}

	private void place (float yawDegrees) {
		transform.setToTranslation(0f, 1.5f, -2f).rotate(Vector3.Y, yawDegrees);
		inverse.set(transform).inv();
	}

	@Test
	void centerHit () {
		place(0f);
		assertTrue(hit.ray(new Ray(new Vector3(0f, 1.5f, 0f), new Vector3(0f, 0f, -1f)), inverse, transform, W, H, PW, PH));
		assertTrue(hit.inside);
		assertTrue(hit.front);
		assertEquals(2f, hit.distance, EPS);
		assertEquals(500f, hit.pixelX, PX_EPS);
		assertEquals(250f, hit.pixelY, PX_EPS);
		assertTrue(hit.position.epsilonEquals(0f, 1.5f, -2f, EPS));
	}

	@Test
	void topLeftIsPixelOrigin () {
		place(0f);
		// aim at the panel's top-left corner region: x = -0.4, y = 1.5 + 0.2
		hit.ray(new Ray(new Vector3(-0.4f, 1.7f, 0f), new Vector3(0f, 0f, -1f)), inverse, transform, W, H, PW, PH);
		assertTrue(hit.inside);
		assertEquals(100f, hit.pixelX, PX_EPS);
		assertEquals(50f, hit.pixelY, PX_EPS); // y down: higher in the world = smaller pixel y
	}

	@Test
	void missAndBackFace () {
		place(0f);
		hit.ray(new Ray(new Vector3(2f, 1.5f, 0f), new Vector3(0f, 0f, -1f)), inverse, transform, W, H, PW, PH);
		assertFalse(hit.inside);
		// ray pointing away from the panel
		assertFalse(hit.ray(new Ray(new Vector3(0f, 1.5f, 0f), new Vector3(0f, 0f, 1f)), inverse, transform, W, H, PW, PH));
		// from behind
		hit.ray(new Ray(new Vector3(0f, 1.5f, -3f), new Vector3(0f, 0f, 1f)), inverse, transform, W, H, PW, PH);
		assertTrue(hit.inside);
		assertFalse(hit.front);
	}

	@Test
	void rotatedPanel () {
		place(90f); // front now faces +X
		hit.ray(new Ray(new Vector3(2f, 1.5f, -2f), new Vector3(-1f, 0f, 0f)), inverse, transform, W, H, PW, PH);
		assertTrue(hit.inside && hit.front);
		assertEquals(2f, hit.distance, EPS);
		assertEquals(500f, hit.pixelX, PX_EPS);
		// the old frontal ray now runs along the panel plane: no hit
		assertFalse(hit.ray(new Ray(new Vector3(0f, 1.5f, 0f), new Vector3(0f, 0f, -1f)), inverse, transform, W, H, PW, PH)
			&& hit.inside);
	}

	@Test
	void pointDistance () {
		place(0f);
		hit.point(new Vector3(0.25f, 1.5f, -1.97f), inverse, transform, W, H, PW, PH);
		assertEquals(0.03f, hit.distance, EPS);
		assertTrue(hit.inside && hit.front);
		assertEquals(750f, hit.pixelX, PX_EPS);
		hit.point(new Vector3(0f, 1.5f, -2.01f), inverse, transform, W, H, PW, PH);
		assertEquals(-0.01f, hit.distance, EPS);
		assertFalse(hit.front);
	}
}

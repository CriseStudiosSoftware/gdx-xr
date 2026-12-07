package com.crisestudios.gdx.xr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

class XrSpatialSoundTest {

	private static final float EPS = 1e-5f;

	private final XrSpatialSound spatial = new XrSpatialSound();
	private final XrPose head = new XrPose().set(new Vector3(0f, 1.6f, 0f), new Quaternion());

	@Test
	void sourceInFrontIsCentered () {
		spatial.compute(head, new Vector3(0f, 1.6f, -1f), 1f);
		assertEquals(0f, spatial.pan, EPS);
		assertEquals(1f, spatial.volume, EPS);
	}

	@Test
	void panFollowsSide () {
		spatial.compute(head, new Vector3(2f, 1.6f, 0f), 1f);
		assertEquals(spatial.maxPan, spatial.pan, EPS);
		spatial.compute(head, new Vector3(-2f, 1.6f, 0f), 1f);
		assertEquals(-spatial.maxPan, spatial.pan, EPS);
	}

	@Test
	void panFollowsHeadRotation () {
		// turned 90° to the left: a source in front of the room (-Z) is now on the right
		head.orientation.set(Vector3.Y, 90f);
		spatial.compute(head, new Vector3(0f, 1.6f, -2f), 1f);
		assertEquals(spatial.maxPan, spatial.pan, 1e-4f);
	}

	@Test
	void volumeFallsOffWithDistance () {
		spatial.compute(head, new Vector3(0f, 1.6f, -2f), 0.8f);
		assertEquals(0.4f, spatial.volume, EPS); // inverse distance clamped, ref 1 m, rolloff 1
	}

	@Test
	void rearIsQuieter () {
		spatial.compute(head, new Vector3(0f, 1.6f, -2f), 1f);
		float front = spatial.volume;
		spatial.compute(head, new Vector3(0f, 1.6f, 2f), 1f);
		assertTrue(spatial.volume < front);
		assertEquals(front * (1f - spatial.rearAttenuation), spatial.volume, EPS);
	}

	@Test
	void invalidHeadPoseIsNeutral () {
		XrPose untracked = new XrPose();
		spatial.compute(untracked, new Vector3(5f, 0f, 0f), 0.7f);
		assertEquals(0f, spatial.pan, EPS);
		assertEquals(0.7f, spatial.volume, EPS);
	}
}

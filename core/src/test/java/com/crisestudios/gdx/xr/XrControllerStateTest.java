package com.crisestudios.gdx.xr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.badlogic.gdx.math.Vector2;
import org.junit.jupiter.api.Test;

class XrControllerStateTest {

	@Test
	void justPressedAndReleasedLastOneFrame () {
		XrControllerState state = new XrControllerState();

		state.beginFrame();
		state.setButton(XrHand.RIGHT, XrButton.A, true);
		assertTrue(state.isPressed(XrHand.RIGHT, XrButton.A));
		assertTrue(state.isJustPressed(XrHand.RIGHT, XrButton.A));
		assertFalse(state.isJustPressed(XrHand.LEFT, XrButton.A));

		state.beginFrame();
		state.setButton(XrHand.RIGHT, XrButton.A, true);
		assertTrue(state.isPressed(XrHand.RIGHT, XrButton.A));
		assertFalse(state.isJustPressed(XrHand.RIGHT, XrButton.A));

		state.beginFrame();
		state.setButton(XrHand.RIGHT, XrButton.A, false);
		assertTrue(state.isJustReleased(XrHand.RIGHT, XrButton.A));

		state.beginFrame();
		state.setButton(XrHand.RIGHT, XrButton.A, false);
		assertFalse(state.isJustReleased(XrHand.RIGHT, XrButton.A));
	}

	@Test
	void triggerUsesHysteresis () {
		XrControllerState state = new XrControllerState();
		float[] values = {0.3f, 0.5f, 0.6f, 0.5f, 0.46f, 0.45f, 0.5f, 0.56f};
		boolean[] expected = {false, false, true, true, true, false, false, true};
		for (int i = 0; i < values.length; i++) {
			state.beginFrame();
			state.setTrigger(XrHand.LEFT, values[i]);
			assertEquals(expected[i], state.isPressed(XrHand.LEFT, XrButton.TRIGGER), "value " + values[i]);
			assertEquals(values[i], state.getTrigger(XrHand.LEFT));
		}
	}

	@Test
	void resetReleasesEverythingAndReportsJustReleased () {
		XrControllerState state = new XrControllerState();
		state.beginFrame();
		state.setActive(XrHand.LEFT, true);
		state.setButton(XrHand.LEFT, XrButton.X, true);
		state.setSqueeze(XrHand.LEFT, 1f);
		state.setThumbstick(XrHand.LEFT, 0.5f, -0.25f);
		state.getGripPose(XrHand.LEFT).positionValid = true;
		assertEquals(new Vector2(0.5f, -0.25f), state.getThumbstick(XrHand.LEFT, new Vector2()));

		state.beginFrame();
		state.reset(XrHand.LEFT);
		assertFalse(state.isActive(XrHand.LEFT));
		assertFalse(state.isPressed(XrHand.LEFT, XrButton.X));
		assertTrue(state.isJustReleased(XrHand.LEFT, XrButton.X));
		assertTrue(state.isJustReleased(XrHand.LEFT, XrButton.SQUEEZE));
		assertEquals(0f, state.getSqueeze(XrHand.LEFT));
		assertEquals(Vector2.Zero, state.getThumbstick(XrHand.LEFT, new Vector2()));
		assertFalse(state.getGripPose(XrHand.LEFT).positionValid);
	}
}

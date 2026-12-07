package com.crisestudios.gdx.xr.examples.orbs.android;

import android.os.Bundle;
import com.crisestudios.gdx.xr.android.XrAndroidApplication;
import com.crisestudios.gdx.xr.android.XrAndroidApplicationConfiguration;
import com.crisestudios.gdx.xr.examples.orbs.OrbPopperXr;

/** Quest launcher for {@link OrbPopperXr}: 90 Hz, dynamic foveation, hand tracking and passthrough. */
public class OrbPopperActivity extends XrAndroidApplication {

	@Override
	protected void onCreate (Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		XrAndroidApplicationConfiguration config = new XrAndroidApplicationConfiguration();
		config.setXrApplicationName("gdx-xr orb popper");
		config.setReferenceSpace(XrAndroidApplicationConfiguration.ReferenceSpace.LOCAL_FLOOR);
		config.setDisplayRefreshRate(90f);
		config.setFoveation(XrAndroidApplicationConfiguration.FoveationLevel.MEDIUM, true);
		config.setHandTracking(true);
		config.setPassthroughAvailable(true);
		initialize(new OrbPopperXr(), config);
	}
}

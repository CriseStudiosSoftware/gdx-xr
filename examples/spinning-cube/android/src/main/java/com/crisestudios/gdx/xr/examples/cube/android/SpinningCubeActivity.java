package com.crisestudios.gdx.xr.examples.cube.android;

import android.os.Bundle;
import com.crisestudios.gdx.xr.android.XrAndroidApplication;
import com.crisestudios.gdx.xr.android.XrAndroidApplicationConfiguration;
import com.crisestudios.gdx.xr.examples.cube.SpinningCubeXr;

/**
 * Quest launcher for {@link SpinningCubeXr}. Optional intent extras for benchmarking:
 * {@code --ez multiview false} (default true) and {@code --ei stress 1000} (extra cubes).
 */
public class SpinningCubeActivity extends XrAndroidApplication {

	@Override
	protected void onCreate (Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		XrAndroidApplicationConfiguration config = new XrAndroidApplicationConfiguration();
		config.setXrApplicationName("gdx-xr spinning cube");
		// floor origin below the user, cube in front of the initial view direction
		config.setReferenceSpace(XrAndroidApplicationConfiguration.ReferenceSpace.LOCAL_FLOOR);
		config.setDisplayRefreshRate(90f);
		config.setFoveation(XrAndroidApplicationConfiguration.FoveationLevel.MEDIUM, true);
		config.setHandTracking(true);
		config.setPassthroughAvailable(true);
		config.setMultiview(getIntent().getBooleanExtra("multiview", true));
		initialize(new SpinningCubeXr(getIntent().getIntExtra("stress", 0)), config);
	}
}

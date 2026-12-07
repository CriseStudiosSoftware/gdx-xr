package com.crisestudios.gdx.xr.examples.cube.lwjgl3;

import com.crisestudios.gdx.xr.examples.cube.SpinningCubeXr;
import com.crisestudios.gdx.xr.lwjgl3.XrLwjgl3Application;
import com.crisestudios.gdx.xr.lwjgl3.XrLwjgl3ApplicationConfiguration;

/** Desktop launcher for {@link SpinningCubeXr}: Quest Link or SteamVR must be the active OpenXR runtime. */
public final class SpinningCubeLwjgl3Launcher {

	private SpinningCubeLwjgl3Launcher () {
	}

	/** @param args ignored */
	public static void main (String[] args) {
		XrLwjgl3ApplicationConfiguration config = new XrLwjgl3ApplicationConfiguration();
		config.setTitle("gdx-xr spinning cube");
		config.setXrApplicationName("gdx-xr spinning cube");
		// floor origin below the user, cube in front of the initial view direction
		config.setReferenceSpace(XrLwjgl3ApplicationConfiguration.ReferenceSpace.LOCAL_FLOOR);
		config.setHandTracking(true);
		config.setPassthroughAvailable(true);
		new XrLwjgl3Application(new SpinningCubeXr(), config);
	}
}

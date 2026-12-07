package com.crisestudios.gdx.xr.examples.orbs.lwjgl3;

import com.crisestudios.gdx.xr.examples.orbs.OrbPopperXr;
import com.crisestudios.gdx.xr.lwjgl3.XrLwjgl3Application;
import com.crisestudios.gdx.xr.lwjgl3.XrLwjgl3ApplicationConfiguration;

/** Desktop launcher for {@link OrbPopperXr}: SteamVR or Meta Horizon Link must be the active OpenXR runtime. */
public final class OrbPopperLwjgl3Launcher {

	private OrbPopperLwjgl3Launcher () {
	}

	/** @param args ignored */
	public static void main (String[] args) {
		XrLwjgl3ApplicationConfiguration config = new XrLwjgl3ApplicationConfiguration();
		config.setTitle("gdx-xr - orb popper");
		config.setXrApplicationName("gdx-xr orb popper");
		config.setReferenceSpace(XrLwjgl3ApplicationConfiguration.ReferenceSpace.LOCAL_FLOOR);
		config.setHandTracking(true);
		config.setPassthroughAvailable(true);
		new XrLwjgl3Application(new OrbPopperXr(), config);
	}
}

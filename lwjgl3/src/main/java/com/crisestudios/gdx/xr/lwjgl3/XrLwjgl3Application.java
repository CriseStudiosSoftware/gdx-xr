package com.crisestudios.gdx.xr.lwjgl3;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.utils.GdxRuntimeException;
import com.badlogic.gdx.utils.Os;
import com.badlogic.gdx.utils.SharedLibraryLoader;
import com.crisestudios.gdx.xr.XrApplicationListener;

/**
 * Desktop OpenXR application (Meta Quest Link, SteamVR) built on libGDX's LWJGL3 backend and
 * LWJGL's OpenXR bindings.
 * <p>
 * A regular {@link Lwjgl3Application} provides the OpenGL context, files, audio and a desktop
 * mirror window; each loop iteration runs one OpenXR frame, paced by {@code xrWaitFrame}.
 * Currently Windows only (OpenGL Win32 graphics binding).
 */
public class XrLwjgl3Application {

	/**
	 * Creates and runs the application. Blocks until the application exits.
	 *
	 * @param listener the application to run
	 * @param config   window and XR settings; VSync and the foreground FPS limit are disabled
	 * @throws GdxRuntimeException if the platform is unsupported or OpenXR initialization fails
	 */
	public XrLwjgl3Application (XrApplicationListener listener, XrLwjgl3ApplicationConfiguration config) {
		if (SharedLibraryLoader.os != Os.Windows) {
			throw new GdxRuntimeException("gdx-xr desktop currently supports Windows only, not " + SharedLibraryLoader.os);
		}
		config.useVsync(false);
		config.setForegroundFPS(0);
		config.setPauseWhenMinimized(false);
		config.setPauseWhenLostFocus(false);
		new Lwjgl3Application(new XrListenerWrapper(listener, config), config);
	}
}

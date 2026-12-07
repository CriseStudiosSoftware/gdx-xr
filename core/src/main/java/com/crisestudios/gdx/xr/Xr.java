package com.crisestudios.gdx.xr;

/**
 * Global access to the XR subsystems, analogous to libGDX's {@code Gdx} class. The fields are set
 * by the active backend before {@link XrApplicationListener#create()} is called and must be treated
 * as read-only by applications.
 */
public final class Xr {

	/** The running OpenXR session: state, eye resolution, refresh rate. */
	public static XrSession session;

	/** Head pose and controller input (poses, buttons, axes, haptics). */
	public static XrInput input;

	private Xr () {
	}
}

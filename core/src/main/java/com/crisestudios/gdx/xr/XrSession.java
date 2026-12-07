package com.crisestudios.gdx.xr;

/** Information about, and control of, the running OpenXR session. Obtain it via {@link Xr#session}. */
public interface XrSession {

	/** @return the current session lifecycle state */
	XrSessionState getState ();

	/** @return {@code true} while the frame loop runs (see {@link XrSessionState#isRunning()}) */
	boolean isRunning ();

	/** @return {@code true} if the application currently has input focus ({@link XrSessionState#FOCUSED}) */
	boolean isFocused ();

	/** @return number of rendered views, {@code 2} for a stereo headset */
	int getEyeCount ();

	/** @return width in pixels of one eye's swapchain image (same as {@code Gdx.graphics.getWidth()}) */
	int getEyeWidth ();

	/** @return height in pixels of one eye's swapchain image (same as {@code Gdx.graphics.getHeight()}) */
	int getEyeHeight ();

	/** @return display refresh rate in Hz as reported by the runtime, or {@code 0} if unknown */
	float getDisplayRefreshRate ();

	/**
	 * @return the predicted display time of the current frame in OpenXR time units (nanoseconds,
	 *         runtime clock), as returned by {@code xrWaitFrame}
	 */
	long getPredictedDisplayTime ();

	/**
	 * Asks the runtime to end the session ({@code xrRequestExitSession}). The application exits
	 * once the session reaches {@link XrSessionState#EXITING}; {@code dispose()} is called as usual.
	 */
	void requestExit ();

	/**
	 * @return {@code true} if passthrough (the real surroundings from the headset cameras, behind the
	 *         rendered scene) is available: supported by the runtime and enabled in the backend configuration
	 */
	boolean isPassthroughSupported ();

	/** @return {@code true} if passthrough is currently shown */
	boolean isPassthroughEnabled ();

	/**
	 * Shows or hides passthrough. While shown, pixels the application renders with alpha {@code 0} reveal
	 * the surroundings, so clear with {@code glClearColor(0, 0, 0, 0)}. Ignored if
	 * {@link #isPassthroughSupported()} is {@code false}. Must be called on the render thread.
	 *
	 * @param enabled {@code true} to show passthrough
	 */
	void setPassthroughEnabled (boolean enabled);

	/**
	 * @return {@code true} if single-pass stereo rendering is active, i.e. the backend calls
	 *         {@link XrMultiviewListener#renderEyes} instead of {@link XrApplicationListener#renderEye}.
	 *         Fixed for the lifetime of the session; valid from {@code create()} on.
	 */
	default boolean isMultiviewActive () {
		return false;
	}
}

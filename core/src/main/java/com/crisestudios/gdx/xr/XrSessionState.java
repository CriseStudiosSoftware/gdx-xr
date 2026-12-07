package com.crisestudios.gdx.xr;

/** Lifecycle state of an OpenXR session, mirroring {@code XrSessionState}. */
public enum XrSessionState {
	/** State not known yet (before the first state-change event). */
	UNKNOWN,
	/** Session created but the application should not render yet. */
	IDLE,
	/** Runtime asks the application to begin the session ({@code xrBeginSession}). */
	READY,
	/** Frame loop is synchronized with the runtime, but nothing is shown to the user. */
	SYNCHRONIZED,
	/** Frames are shown to the user, but the application has no input focus. */
	VISIBLE,
	/** Frames are shown and the application receives input. */
	FOCUSED,
	/** Runtime asks the application to end the session ({@code xrEndSession}). */
	STOPPING,
	/** Session is about to be lost (e.g. device disconnected); it must be destroyed. */
	LOSS_PENDING,
	/** Application should exit; the session must be destroyed. */
	EXITING;

	/**
	 * @return {@code true} if the frame loop runs in this state ({@link #SYNCHRONIZED},
	 *         {@link #VISIBLE} or {@link #FOCUSED})
	 */
	public boolean isRunning () {
		return this == SYNCHRONIZED || this == VISIBLE || this == FOCUSED;
	}

	/** @return {@code true} if rendered frames are shown to the user ({@link #VISIBLE} or {@link #FOCUSED}) */
	public boolean isVisible () {
		return this == VISIBLE || this == FOCUSED;
	}
}

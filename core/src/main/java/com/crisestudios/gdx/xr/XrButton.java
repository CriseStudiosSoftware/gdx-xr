package com.crisestudios.gdx.xr;

/**
 * Digital controller inputs. Not every button exists on every hand: on Touch controllers
 * {@link #A}/{@link #B} are on the right, {@link #X}/{@link #Y}/{@link #MENU} on the left. Querying
 * a button that does not exist on a hand always reports "not pressed".
 */
public enum XrButton {
	/** Lower face button, right controller. */
	A,
	/** Upper face button, right controller. */
	B,
	/** Lower face button, left controller. */
	X,
	/** Upper face button, left controller. */
	Y,
	/** Menu button (left controller on Touch). */
	MENU,
	/** Thumbstick click. */
	THUMBSTICK,
	/** Index trigger, pressed past the backend's click threshold. */
	TRIGGER,
	/** Grip / squeeze, pressed past the backend's click threshold. */
	SQUEEZE
}

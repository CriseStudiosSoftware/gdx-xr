package com.crisestudios.gdx.xr.lwjgl3;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;

/**
 * Configuration of an {@link XrLwjgl3Application}. All {@link Lwjgl3ApplicationConfiguration}
 * settings apply to the desktop mirror window; the XR-specific settings are added here.
 * <p>
 * VSync and the foreground frame limit are always disabled by {@link XrLwjgl3Application}: frame
 * pacing comes from the OpenXR runtime ({@code xrWaitFrame}).
 */
public class XrLwjgl3ApplicationConfiguration extends Lwjgl3ApplicationConfiguration {

	/** Origin of the tracking space the application renders in. */
	public enum ReferenceSpace {
		/**
		 * Origin on the floor at the center of the play area (Y = 0 is the floor); -Z points to the
		 * play area's forward direction set up in the runtime, not necessarily where the user looks.
		 * Falls back to {@link #LOCAL}.
		 */
		STAGE,
		/** Origin at the initial head position (Y = 0 is roughly eye height), -Z = initial view direction. */
		LOCAL,
		/**
		 * Origin on the floor below the initial head position (Y = 0 is the floor), -Z = initial view
		 * direction. Needs {@code XR_EXT_local_floor}; falls back to {@link #STAGE}, then {@link #LOCAL}.
		 */
		LOCAL_FLOOR
	}

	String xrApplicationName = "gdx-xr application";
	ReferenceSpace referenceSpace = ReferenceSpace.STAGE;
	int mirrorEye = 0;
	float near = 0.05f;
	float far = 1000f;
	String vrAudioDevice = AUTO_AUDIO_DEVICE;
	boolean handTracking;
	boolean passthrough;

	/**
	 * Value for {@link #setVrAudioOutputDevice(String)}: pick the headset's audio device of known
	 * runtimes automatically (default).
	 */
	public static final String AUTO_AUDIO_DEVICE = "auto";

	/** Creates a configuration with a 1280×720 mirror window. */
	@SuppressWarnings("this-escape")
	public XrLwjgl3ApplicationConfiguration () {
		setTitle("gdx-xr");
		setWindowedMode(1280, 720);
	}

	/**
	 * @param name application name reported to the OpenXR runtime (shown e.g. in the Quest Link UI);
	 *             at most 127 UTF-8 bytes
	 */
	public void setXrApplicationName (String name) {
		this.xrApplicationName = name;
	}

	/**
	 * @param referenceSpace preferred tracking origin (default {@link ReferenceSpace#STAGE}); unsupported
	 *                       spaces fall back as documented on {@link ReferenceSpace}
	 */
	public void setReferenceSpace (ReferenceSpace referenceSpace) {
		this.referenceSpace = referenceSpace;
	}

	/**
	 * @param eye eye shown in the desktop window: {@code 0} = left, {@code 1} = right, {@code -1} = no
	 *            mirror (window stays black, saves a blit per frame)
	 */
	public void setMirrorEye (int eye) {
		if (eye < -1 || eye > 1) throw new IllegalArgumentException("eye must be -1, 0 or 1: " + eye);
		this.mirrorEye = eye;
	}

	/**
	 * @param near near clipping plane of the eye cameras in meters (default 0.05)
	 * @param far  far clipping plane of the eye cameras in meters (default 1000)
	 */
	public void setEyeClippingPlanes (float near, float far) {
		this.near = near;
		this.far = far;
	}

	/**
	 * Chooses the audio output device for {@code Gdx.audio}. libGDX plays on the system default device;
	 * SteamVR switches that to the headset by itself, Meta Horizon Link does not, so sound would come
	 * from the PC speakers.
	 *
	 * @param nameContains {@link #AUTO_AUDIO_DEVICE} (default) switches to the headset device of known
	 *                     runtimes (Meta Horizon Link: "Oculus Virtual Audio Device"); any other text
	 *                     selects the first output device whose name contains it (case-insensitive);
	 *                     {@code null} keeps the system default
	 */
	public void setVrAudioOutputDevice (String nameContains) {
		this.vrAudioDevice = nameContains;
	}

	/**
	 * Enables hand tracking ({@code XR_EXT_hand_tracking}) if the runtime offers it, e.g. Meta Horizon
	 * Link with "Hand tracking over Link". Joints are read through {@code Xr.input}. Default {@code false}.
	 *
	 * @param enabled whether to track hands
	 */
	public void setHandTracking (boolean enabled) {
		this.handTracking = enabled;
	}

	/**
	 * Makes passthrough available; switch it on and off with {@code Xr.session.setPassthroughEnabled}.
	 * Uses {@code XR_FB_passthrough} (Meta Horizon Link with "Passthrough over Link") or, if offered,
	 * the runtime's alpha-blend environment mode. Default {@code false}.
	 *
	 * @param available whether to set up passthrough
	 */
	public void setPassthroughAvailable (boolean available) {
		this.passthrough = available;
	}
}

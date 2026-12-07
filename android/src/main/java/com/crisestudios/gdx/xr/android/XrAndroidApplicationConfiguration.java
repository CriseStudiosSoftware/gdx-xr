package com.crisestudios.gdx.xr.android;

import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;

/** Configuration of an {@link XrAndroidApplication}. */
public class XrAndroidApplicationConfiguration {

	/** Tracking origin of the world coordinates handed to the application. */
	public enum ReferenceSpace {
		/**
		 * Origin on the floor at the center of the play area (Y = 0 is the floor); -Z points to the
		 * play area's forward direction set up on the headset, not necessarily where the user looks.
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

	/** Fixed foveated rendering: lower resolution towards the image edges, where lenses blur anyway. */
	public enum FoveationLevel {
		/** Full resolution everywhere. */
		OFF,
		LOW,
		MEDIUM,
		HIGH
	}

	String xrApplicationName = "gdx-xr application";
	ReferenceSpace referenceSpace = ReferenceSpace.STAGE;
	float near = 0.05f, far = 1000f;
	boolean useAudio = true;
	float displayRefreshRate = 0f;
	FoveationLevel foveationLevel = FoveationLevel.OFF;
	boolean foveationDynamic;
	boolean handTracking;
	boolean passthrough;
	boolean multiview;
	/** Settings passed to libGDX's Android audio backend. */
	public final AndroidApplicationConfiguration audio = new AndroidApplicationConfiguration();

	/** @param name the application name reported to the OpenXR runtime */
	public void setXrApplicationName (String name) {
		xrApplicationName = name;
	}

	/** @param space preferred tracking origin, default {@link ReferenceSpace#STAGE}; falls back as documented on {@link ReferenceSpace} */
	public void setReferenceSpace (ReferenceSpace space) {
		referenceSpace = space;
	}

	/**
	 * @param near near clipping plane in meters, default 0.05
	 * @param far  far clipping plane in meters, default 1000
	 */
	public void setEyeClippingPlanes (float near, float far) {
		this.near = near;
		this.far = far;
	}

	/**
	 * @param hz wanted display refresh rate, e.g. 72, 90 or 120 on a Quest 3. The highest supported rate
	 *           {@code <= hz} is used ({@code XR_FB_display_refresh_rate}); 0 (default) keeps the runtime's
	 *           default. Higher rates halve the frame time budget: 90 Hz = 11.1 ms, 120 Hz = 8.3 ms.
	 */
	public void setDisplayRefreshRate (float hz) {
		displayRefreshRate = hz;
	}

	/**
	 * @param level   fixed foveation level ({@code XR_FB_foveation}), default {@link FoveationLevel#OFF}
	 * @param dynamic {@code true} lets the runtime lower the level while the GPU has headroom
	 *                ({@code level} is then the maximum)
	 */
	public void setFoveation (FoveationLevel level, boolean dynamic) {
		foveationLevel = level;
		foveationDynamic = dynamic;
	}

	/**
	 * Enables hand tracking ({@code XR_EXT_hand_tracking}), read via {@code Xr.input.isHandTracked} /
	 * {@code getJointPose}. The app manifest must request {@code com.oculus.permission.HAND_TRACKING} and
	 * declare {@code <uses-feature android:name="oculus.software.handtracking" android:required="false"/>}.
	 *
	 * @param enabled default {@code false}
	 */
	public void setHandTracking (boolean enabled) {
		handTracking = enabled;
	}

	/**
	 * Makes passthrough available ({@code XR_FB_passthrough}); switch it on and off at runtime with
	 * {@code Xr.session.setPassthroughEnabled}. The app manifest must declare
	 * {@code <uses-feature android:name="com.oculus.feature.PASSTHROUGH" android:required="false"/>}.
	 *
	 * @param available default {@code false}
	 */
	public void setPassthroughAvailable (boolean available) {
		passthrough = available;
	}

	/**
	 * Enables single-pass stereo rendering ({@code GL_OVR_multiview2}): both eyes are drawn by one set of
	 * draw calls, roughly halving the CPU/driver cost of rendering. Only takes effect if the listener
	 * implements {@link com.crisestudios.gdx.xr.XrMultiviewListener} and the GPU supports the extension;
	 * otherwise each eye is rendered separately. Check {@code Xr.session.isMultiviewActive()}.
	 *
	 * @param enabled default {@code false}
	 */
	public void setMultiview (boolean enabled) {
		multiview = enabled;
	}

	/** @param useAudio whether to initialize {@code Gdx.audio}, default {@code true} */
	public void setUseAudio (boolean useAudio) {
		this.useAudio = useAudio;
	}
}

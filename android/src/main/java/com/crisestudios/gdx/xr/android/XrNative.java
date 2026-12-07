package com.crisestudios.gdx.xr.android;

import android.app.Activity;
import java.nio.ByteBuffer;

/**
 * JNI bindings to {@code libgdxxr.so} (see {@code src/main/cpp/gdxxr.cpp}). All methods must be
 * called from the render thread that owns the EGL context. Failures throw
 * {@link com.badlogic.gdx.utils.GdxRuntimeException}. Per-frame results are written into the shared
 * direct buffer passed to {@link #nInit}; the offsets below describe its layout.
 */
final class XrNative {

	static final int OFF_DISPLAY_TIME = 0;
	static final int OFF_DISPLAY_PERIOD = 8;
	static final int OFF_SHOULD_RENDER = 16;
	static final int OFF_VIEWS_VALID = 20;
	static final int OFF_HEAD_FLAGS = 24;
	static final int OFF_HEAD_POSE = 28;
	static final int OFF_EYES = 56;
	static final int EYE_STRIDE = 44;
	/** Offset of the four FOV angles (left, right, up, down) within an eye record. */
	static final int EYE_FOV = 28;
	static final int OFF_EYE_WIDTH = 144;
	static final int OFF_EYE_HEIGHT = 148;
	static final int OFF_FORMAT = 152;
	/** Reference space actually used ({@code SPACE_*}). */
	static final int OFF_SPACE = 156;
	/** float: display refresh rate after {@link #nInit}, 0 if unknown. */
	static final int OFF_REFRESH_RATE = 160;
	/** int32: foveation level applied (0 = none or unsupported). */
	static final int OFF_FOVEATION = 164;
	/** int32: 1 if single-pass multiview rendering is active. */
	static final int OFF_MULTIVIEW = 168;
	/** Controller records, one per hand (left, right), {@link #HAND_STRIDE} bytes each. */
	static final int OFF_HANDS = 192;
	static final int HAND_STRIDE = 80;
	/** int32: bit0 active, bit1/2 grip orientation/position valid, bit3/4 aim orientation/position valid. */
	static final int HAND_FLAGS = 0;
	/** int32: bit i = pressed, i = {@link com.crisestudios.gdx.xr.XrButton} ordinal (A..THUMBSTICK). */
	static final int HAND_BUTTONS = 4;
	static final int HAND_TRIGGER = 8;
	static final int HAND_SQUEEZE = 12;
	static final int HAND_THUMBSTICK = 16;
	static final int HAND_GRIP_POSE = 24;
	static final int HAND_AIM_POSE = 52;
	/** Number of digital buttons reported in {@link #HAND_BUTTONS}. */
	static final int BUTTON_COUNT = 6;
	/** Hand-tracking records, one per hand: int32 tracked, then 26 joints of {@link #JOINT_STRIDE} bytes. */
	static final int OFF_JOINTS = 384;
	/** Per joint: 7 floats pose, float radius, int32 flags (bit0 orientation valid, bit1 position valid). */
	static final int JOINT_STRIDE = 36;
	static final int JOINTS_HAND_STRIDE = 4 + 26 * JOINT_STRIDE;
	static final int BUFFER_SIZE = 2304;

	static final int SPACE_STAGE = 0;
	static final int SPACE_LOCAL = 1;
	static final int SPACE_LOCAL_FLOOR = 2;

	static final int EVENT_NONE = 0;
	static final int EVENT_INSTANCE_LOSS = 1;
	static final int EVENT_INTERACTION_PROFILE = 2;
	/** Session state changes are reported as {@code EVENT_STATE_BASE + XrSessionState} (OpenXR enum value). */
	static final int EVENT_STATE_BASE = 100;

	static {
		System.loadLibrary("gdxxr");
	}

	private XrNative () {
	}

	/**
	 * Initializes the loader and creates instance, system, session, spaces and swapchains. The EGL
	 * context must be current. {@code referenceSpace} is a {@code SPACE_*} id, {@code refreshRate} the
	 * wanted display rate in Hz (0 = runtime default), {@code foveationLevel} 0 (off) to 3 (high). With
	 * {@code multiview} a single 2-layer swapchain and multiview framebuffers are created if
	 * {@code GL_OVR_multiview2} is available (see {@link #OFF_MULTIVIEW}).
	 */
	static native void nInit (Activity activity, String appName, long eglDisplay, long eglConfig, long eglContext, int referenceSpace,
		float refreshRate, int foveationLevel, boolean foveationDynamic, boolean handTracking, boolean passthrough, boolean multiview,
		ByteBuffer buffer);

	/** Copies the GL texture names of an eye's swapchain images into {@code out}. @return the image count */
	static native int nGetSwapchainImages (int eye, int[] out);

	/**
	 * Copies the multiview framebuffer names (one per swapchain image, owned by the native layer) into
	 * {@code out}. @return their count, 0 without multiview
	 */
	static native int nGetMultiviewFramebuffers (int[] out);

	/** @return the next event ({@code EVENT_*}), {@link #EVENT_NONE} when the queue is empty */
	static native int nPollEvent ();

	/** @return whether the session has been begun and frames must be submitted */
	static native boolean nIsSessionRunning ();

	/** xrWaitFrame, xrBeginFrame, head pose, controller input (xrSyncActions) and xrLocateViews into the buffer. */
	static native void nBeginFrame ();

	/** @return the acquired (and waited-for) swapchain image index of the eye */
	static native int nAcquireImage (int eye);

	static native void nReleaseImage (int eye);

	/** Ends the frame, with the projection layer if {@code submitLayer}, otherwise empty. */
	static native void nEndFrame (boolean submitLayer);

	/**
	 * Starts a vibration on a controller; ignored without focus.
	 *
	 * @param hand          0 = left, 1 = right
	 * @param durationNanos {@code <= 0} for the runtime's shortest pulse
	 * @param frequency     Hz, {@code 0} for the runtime's default
	 */
	static native void nVibrate (int hand, float amplitude, long durationNanos, float frequency);

	static native void nStopVibration (int hand);

	/** Logs the interaction profile currently bound to each hand. */
	static native void nLogInteractionProfiles ();

	/** @return whether passthrough is available (supported, enabled in the configuration, allowed by the manifest) */
	static native boolean nIsPassthroughSupported ();

	/** Starts or pauses passthrough. @return the new state */
	static native boolean nSetPassthrough (boolean enabled);

	static native void nRequestExit ();

	/** Destroys all OpenXR objects. Safe after a partial {@link #nInit}. */
	static native void nDestroy ();
}

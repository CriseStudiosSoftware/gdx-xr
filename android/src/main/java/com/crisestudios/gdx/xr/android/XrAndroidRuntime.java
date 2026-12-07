package com.crisestudios.gdx.xr.android;

import static com.crisestudios.gdx.xr.android.XrNative.*;

import android.app.Activity;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.utils.GdxRuntimeException;
import com.crisestudios.gdx.xr.XrApplicationListener;
import com.crisestudios.gdx.xr.XrEyeCamera;
import com.crisestudios.gdx.xr.XrFov;
import com.crisestudios.gdx.xr.XrMultiviewListener;
import com.crisestudios.gdx.xr.XrPose;
import com.crisestudios.gdx.xr.XrSession;
import com.crisestudios.gdx.xr.XrSessionState;
import com.crisestudios.gdx.xr.XrStereoCamera;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Java half of the Quest backend's OpenXR core: owns the shared native buffer, the eye framebuffers
 * and the session state, and runs the per-frame loop on top of {@link XrNative}. Must only be used
 * on the render thread. {@link #frame} does not allocate.
 */
final class XrAndroidRuntime implements XrSession {

	private static final String TAG = "gdx-xr";
	private static final int EYES = 2;
	private static final int MAX_IMAGES = 8;
	private static final XrSessionState[] STATES = new XrSessionState[9];

	static {
		// OpenXR XrSessionState enum values 0..8
		STATES[0] = XrSessionState.UNKNOWN;
		STATES[1] = XrSessionState.IDLE;
		STATES[2] = XrSessionState.READY;
		STATES[3] = XrSessionState.SYNCHRONIZED;
		STATES[4] = XrSessionState.VISIBLE;
		STATES[5] = XrSessionState.FOCUSED;
		STATES[6] = XrSessionState.STOPPING;
		STATES[7] = XrSessionState.LOSS_PENDING;
		STATES[8] = XrSessionState.EXITING;
	}

	private final XrAndroidApplicationConfiguration config;
	private final AndroidXrInput input;
	private final ByteBuffer buffer = ByteBuffer.allocateDirect(BUFFER_SIZE).order(ByteOrder.nativeOrder());

	private boolean initialized;
	private int eyeWidth, eyeHeight;
	private final int[] depthBuffers = new int[EYES];
	private final int[][] framebuffers = new int[EYES][];

	private XrSessionState state = XrSessionState.UNKNOWN;
	private boolean exiting;
	private boolean passthroughSupported, passthroughEnabled;
	/** Single-pass stereo: framebuffers[0] holds the native multiview framebuffers, one per image. */
	private boolean multiview;
	private long predictedDisplayTime;
	private float refreshRate;

	private final XrEyeCamera[] eyeCameras = new XrEyeCamera[EYES];
	private XrStereoCamera stereoCamera;
	private final XrPose eyePose = new XrPose();
	private final XrFov eyeFov = new XrFov();

	XrAndroidRuntime (XrAndroidApplicationConfiguration config, AndroidXrInput input) {
		this.config = config;
		this.input = input;
	}

	/**
	 * Creates all OpenXR objects and the eye framebuffers. The EGL context must be current on this thread.
	 *
	 * @param wantMultiview multiview requested and supported by the listener
	 */
	void init (Activity activity, EGLDisplay display, EGLConfig eglConfig, EGLContext context, boolean wantMultiview) {
		XrNative.nInit(activity, config.xrApplicationName, display.getNativeHandle(), eglConfig.getNativeHandle(),
			context.getNativeHandle(), spaceId(config.referenceSpace), config.displayRefreshRate, config.foveationLevel.ordinal(),
			config.foveationDynamic, config.handTracking, config.passthrough, wantMultiview, buffer);
		initialized = true;
		input.ready = true;
		eyeWidth = buffer.getInt(OFF_EYE_WIDTH);
		eyeHeight = buffer.getInt(OFF_EYE_HEIGHT);
		refreshRate = buffer.getFloat(OFF_REFRESH_RATE);
		passthroughSupported = XrNative.nIsPassthroughSupported();
		multiview = buffer.getInt(OFF_MULTIVIEW) != 0;
		if (multiview) {
			int[] fbos = new int[MAX_IMAGES];
			framebuffers[0] = java.util.Arrays.copyOf(fbos, Math.min(XrNative.nGetMultiviewFramebuffers(fbos), MAX_IMAGES));
		} else {
			createFramebuffers();
		}
		for (int eye = 0; eye < EYES; eye++) {
			eyeCameras[eye] = new XrEyeCamera(eyeWidth, eyeHeight);
			eyeCameras[eye].near = config.near;
			eyeCameras[eye].far = config.far;
		}
		stereoCamera = new XrStereoCamera(eyeCameras[0], eyeCameras[1]);
	}

	private static int spaceId (XrAndroidApplicationConfiguration.ReferenceSpace space) {
		switch (space) {
		case LOCAL:
			return SPACE_LOCAL;
		case LOCAL_FLOOR:
			return SPACE_LOCAL_FLOOR;
		default:
			return SPACE_STAGE;
		}
	}

	private void createFramebuffers () {
		GL30 gl = Gdx.gl30;
		int[] images = new int[MAX_IMAGES];
		for (int eye = 0; eye < EYES; eye++) {
			int imageCount = Math.min(XrNative.nGetSwapchainImages(eye, images), MAX_IMAGES);
			depthBuffers[eye] = gl.glGenRenderbuffer();
			gl.glBindRenderbuffer(GL20.GL_RENDERBUFFER, depthBuffers[eye]);
			gl.glRenderbufferStorage(GL20.GL_RENDERBUFFER, GL30.GL_DEPTH24_STENCIL8, eyeWidth, eyeHeight);
			gl.glBindRenderbuffer(GL20.GL_RENDERBUFFER, 0);

			framebuffers[eye] = new int[imageCount];
			for (int i = 0; i < imageCount; i++) {
				int fbo = gl.glGenFramebuffer();
				gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, fbo);
				gl.glFramebufferTexture2D(GL20.GL_FRAMEBUFFER, GL20.GL_COLOR_ATTACHMENT0, GL20.GL_TEXTURE_2D, images[i], 0);
				gl.glFramebufferRenderbuffer(GL20.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL20.GL_RENDERBUFFER,
					depthBuffers[eye]);
				int status = gl.glCheckFramebufferStatus(GL20.GL_FRAMEBUFFER);
				if (status != GL20.GL_FRAMEBUFFER_COMPLETE) {
					throw new GdxRuntimeException("Eye framebuffer incomplete: 0x" + Integer.toHexString(status));
				}
				framebuffers[eye][i] = fbo;
			}
			gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, 0);
		}
	}

	/** Drains the OpenXR event queue and tracks session state changes. */
	void pollEvents () {
		while (true) {
			int event = XrNative.nPollEvent();
			if (event == EVENT_NONE) return;
			if (event == EVENT_INSTANCE_LOSS) {
				Gdx.app.log(TAG, "OpenXR instance loss pending, exiting");
				exiting = true;
			} else if (event == EVENT_INTERACTION_PROFILE) {
				XrNative.nLogInteractionProfiles();
			} else if (event >= EVENT_STATE_BASE) {
				int s = event - EVENT_STATE_BASE;
				state = s >= 0 && s < STATES.length ? STATES[s] : XrSessionState.UNKNOWN;
				Gdx.app.log(TAG, "Session state: " + state);
				if (state == XrSessionState.EXITING || state == XrSessionState.LOSS_PENDING) exiting = true;
			}
		}
	}

	/** @return {@code true} once the session is exiting (or the instance is lost): the render loop must stop */
	boolean isExiting () {
		return exiting;
	}

	/** @return {@code true} if the session has been begun and frames must be submitted */
	boolean isSessionRunning () {
		return !exiting && XrNative.nIsSessionRunning();
	}

	/**
	 * Runs one OpenXR frame: wait, begin, locate, {@code listener.render()}, render both eyes, end.
	 * Does not allocate.
	 */
	void frame (XrApplicationListener listener, XrAndroidGraphics graphics) {
		XrNative.nBeginFrame();
		long time = buffer.getLong(OFF_DISPLAY_TIME);
		predictedDisplayTime = time;
		long period = buffer.getLong(OFF_DISPLAY_PERIOD);
		if (period > 0) refreshRate = 1e9f / period;
		graphics.frameStarted(time);

		int headFlags = buffer.getInt(OFF_HEAD_FLAGS);
		readPose(buffer, OFF_HEAD_POSE, input.head);
		input.head.orientationValid = (headFlags & 1) != 0;
		input.head.positionValid = (headFlags & 2) != 0;
		input.update(buffer);

		listener.render();

		boolean submit = buffer.getInt(OFF_SHOULD_RENDER) != 0 && buffer.getInt(OFF_VIEWS_VALID) != 0;
		if (submit) {
			if (multiview) {
				renderEyes((XrMultiviewListener)listener);
			} else {
				for (int eye = 0; eye < EYES; eye++) renderEye(listener, eye);
			}
		}
		XrNative.nEndFrame(submit);
		Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, 0);
	}

	private void renderEye (XrApplicationListener listener, int eye) {
		int image = XrNative.nAcquireImage(eye);
		updateEyeCamera(eye);
		Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, framebuffers[eye][image]);
		Gdx.gl.glViewport(0, 0, eyeWidth, eyeHeight);
		listener.renderEye(eyeCameras[eye], eye);
		XrNative.nReleaseImage(eye);
	}

	/** Single pass: one swapchain image with a layer per eye, drawn through the multiview framebuffer. */
	private void renderEyes (XrMultiviewListener listener) {
		int image = XrNative.nAcquireImage(0);
		updateEyeCamera(0);
		updateEyeCamera(1);
		stereoCamera.updateFromEyes();
		Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, framebuffers[0][image]);
		Gdx.gl.glViewport(0, 0, eyeWidth, eyeHeight);
		listener.renderEyes(stereoCamera);
		XrNative.nReleaseImage(0);
	}

	/** Sets an eye camera from the located view in the shared buffer. */
	private void updateEyeCamera (int eye) {
		int offset = OFF_EYES + eye * EYE_STRIDE;
		readPose(buffer, offset, eyePose);
		eyePose.positionValid = eyePose.orientationValid = true;
		int fov = offset + EYE_FOV;
		eyeFov.set(buffer.getFloat(fov), buffer.getFloat(fov + 4), buffer.getFloat(fov + 8), buffer.getFloat(fov + 12));
		XrEyeCamera camera = eyeCameras[eye];
		camera.near = config.near;
		camera.far = config.far;
		camera.setFromView(eyePose, eyeFov);
	}

	/** Reads 7 floats (position, orientation xyzw) at {@code offset}; leaves the valid flags unchanged. */
	static void readPose (ByteBuffer buffer, int offset, XrPose out) {
		out.position.set(buffer.getFloat(offset), buffer.getFloat(offset + 4), buffer.getFloat(offset + 8));
		out.orientation.set(buffer.getFloat(offset + 12), buffer.getFloat(offset + 16), buffer.getFloat(offset + 20),
			buffer.getFloat(offset + 24));
	}

	/** Destroys GL and OpenXR resources. Safe after a partial {@link #init}. */
	void dispose () {
		for (int eye = 0; eye < EYES; eye++) {
			if (framebuffers[eye] != null) {
				// multiview framebuffers belong to the native layer and are deleted by nDestroy
				if (!multiview) {
					for (int fbo : framebuffers[eye]) Gdx.gl.glDeleteFramebuffer(fbo);
				}
				framebuffers[eye] = null;
			}
			if (depthBuffers[eye] != 0) {
				Gdx.gl.glDeleteRenderbuffer(depthBuffers[eye]);
				depthBuffers[eye] = 0;
			}
		}
		input.ready = false;
		XrNative.nDestroy();
		initialized = false;
		multiview = false;
	}

	// --- XrSession ---

	@Override
	public XrSessionState getState () {
		return state;
	}

	@Override
	public boolean isRunning () {
		return initialized && isSessionRunning();
	}

	@Override
	public boolean isFocused () {
		return state == XrSessionState.FOCUSED;
	}

	@Override
	public int getEyeCount () {
		return EYES;
	}

	@Override
	public int getEyeWidth () {
		return eyeWidth;
	}

	@Override
	public int getEyeHeight () {
		return eyeHeight;
	}

	@Override
	public float getDisplayRefreshRate () {
		return refreshRate;
	}

	@Override
	public long getPredictedDisplayTime () {
		return predictedDisplayTime;
	}

	/** Must be called on the render thread; use {@code Gdx.app.exit()} from elsewhere. */
	@Override
	public void requestExit () {
		if (initialized && XrNative.nIsSessionRunning()) {
			XrNative.nRequestExit();
		} else {
			exiting = true;
		}
	}

	@Override
	public boolean isMultiviewActive () {
		return multiview;
	}

	@Override
	public boolean isPassthroughSupported () {
		return passthroughSupported;
	}

	@Override
	public boolean isPassthroughEnabled () {
		return passthroughEnabled;
	}

	@Override
	public void setPassthroughEnabled (boolean enabled) {
		if (passthroughSupported) passthroughEnabled = XrNative.nSetPassthrough(enabled);
	}
}

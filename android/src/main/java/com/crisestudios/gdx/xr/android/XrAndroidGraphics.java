package com.crisestudios.gdx.xr.android;

import android.opengl.GLES20;
import com.badlogic.gdx.Application.ApplicationType;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.Cursor.SystemCursor;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.GL31;
import com.badlogic.gdx.graphics.GL32;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.glutils.GLVersion;

/**
 * {@link Graphics} of the Quest backend. There is no window: width/height are the per-eye swapchain
 * size, delta time comes from the OpenXR predicted display times, and rendering is always continuous.
 */
final class XrAndroidGraphics implements Graphics {

	private final XrAndroidRuntime runtime;
	private GL20 gl20;
	private GL30 gl30;
	private GLVersion glVersion;
	private String extensions = "";
	private final BufferFormat bufferFormat = new BufferFormat(8, 8, 8, 8, 24, 8, 0, false);
	private final XrMonitor monitor = new XrMonitor();
	private final XrDisplayMode displayMode = new XrDisplayMode(0, 0, 0);

	private long frameId = -1;
	private long lastDisplayTime;
	private float deltaTime;
	private long fpsWindowStart;
	private int fpsFrames, fps;

	XrAndroidGraphics (XrAndroidRuntime runtime) {
		this.runtime = runtime;
	}

	/** Called on the render thread once the EGL context is current. */
	void initGL (GL30 gl) {
		gl20 = gl;
		gl30 = gl;
		glVersion = new GLVersion(ApplicationType.Android, GLES20.glGetString(GLES20.GL_VERSION),
			GLES20.glGetString(GLES20.GL_VENDOR), GLES20.glGetString(GLES20.GL_RENDERER));
		String ext = GLES20.glGetString(GLES20.GL_EXTENSIONS);
		if (ext != null) extensions = ext;
	}

	/** Advances frame id, delta time and FPS from the predicted display time (nanoseconds). Does not allocate. */
	void frameStarted (long displayTimeNanos) {
		frameId++;
		if (lastDisplayTime != 0 && displayTimeNanos > lastDisplayTime) {
			deltaTime = Math.min((displayTimeNanos - lastDisplayTime) / 1e9f, 0.1f);
		} else {
			deltaTime = 0f;
		}
		lastDisplayTime = displayTimeNanos;
		if (fpsWindowStart == 0) fpsWindowStart = displayTimeNanos;
		fpsFrames++;
		if (displayTimeNanos - fpsWindowStart >= 1_000_000_000L) {
			fps = fpsFrames;
			fpsFrames = 0;
			fpsWindowStart = displayTimeNanos;
		}
	}

	/** Forgets the last display time, so the first frame after an idle phase has no huge delta. */
	void resetDeltaTime () {
		lastDisplayTime = 0;
	}

	@Override
	public boolean isGL30Available () {
		return gl30 != null;
	}

	@Override
	public boolean isGL31Available () {
		return false;
	}

	@Override
	public boolean isGL32Available () {
		return false;
	}

	@Override
	public GL20 getGL20 () {
		return gl20;
	}

	@Override
	public GL30 getGL30 () {
		return gl30;
	}

	@Override
	public GL31 getGL31 () {
		return null;
	}

	@Override
	public GL32 getGL32 () {
		return null;
	}

	@Override
	public void setGL20 (GL20 gl20) {
		this.gl20 = gl20;
	}

	@Override
	public void setGL30 (GL30 gl30) {
		this.gl30 = gl30;
	}

	@Override
	public void setGL31 (GL31 gl31) {
	}

	@Override
	public void setGL32 (GL32 gl32) {
	}

	@Override
	public int getWidth () {
		return runtime.getEyeWidth();
	}

	@Override
	public int getHeight () {
		return runtime.getEyeHeight();
	}

	@Override
	public int getBackBufferWidth () {
		return runtime.getEyeWidth();
	}

	@Override
	public int getBackBufferHeight () {
		return runtime.getEyeHeight();
	}

	@Override
	public float getBackBufferScale () {
		return 1f;
	}

	@Override
	public int getSafeInsetLeft () {
		return 0;
	}

	@Override
	public int getSafeInsetTop () {
		return 0;
	}

	@Override
	public int getSafeInsetBottom () {
		return 0;
	}

	@Override
	public int getSafeInsetRight () {
		return 0;
	}

	@Override
	public long getFrameId () {
		return frameId;
	}

	@Override
	public float getDeltaTime () {
		return deltaTime;
	}

	@Override
	@Deprecated
	public float getRawDeltaTime () {
		return deltaTime;
	}

	@Override
	public int getFramesPerSecond () {
		return fps;
	}

	@Override
	public GraphicsType getType () {
		return GraphicsType.AndroidGL;
	}

	@Override
	public GLVersion getGLVersion () {
		return glVersion;
	}

	@Override
	public float getPpiX () {
		return 160f;
	}

	@Override
	public float getPpiY () {
		return 160f;
	}

	@Override
	public float getPpcX () {
		return 160f / 2.54f;
	}

	@Override
	public float getPpcY () {
		return 160f / 2.54f;
	}

	@Override
	public float getDensity () {
		return 1f;
	}

	@Override
	public boolean supportsDisplayModeChange () {
		return false;
	}

	@Override
	public Monitor getPrimaryMonitor () {
		return monitor;
	}

	@Override
	public Monitor getMonitor () {
		return monitor;
	}

	@Override
	public Monitor[] getMonitors () {
		return new Monitor[] {monitor};
	}

	@Override
	public DisplayMode[] getDisplayModes () {
		return new DisplayMode[] {getDisplayMode()};
	}

	@Override
	public DisplayMode[] getDisplayModes (Monitor monitor) {
		return getDisplayModes();
	}

	@Override
	public DisplayMode getDisplayMode () {
		return displayMode;
	}

	@Override
	public DisplayMode getDisplayMode (Monitor monitor) {
		return displayMode;
	}

	@Override
	public boolean setFullscreenMode (DisplayMode displayMode) {
		return false;
	}

	@Override
	public boolean setWindowedMode (int width, int height) {
		return false;
	}

	@Override
	public void setTitle (String title) {
	}

	@Override
	public void setUndecorated (boolean undecorated) {
	}

	@Override
	public void setResizable (boolean resizable) {
	}

	/** Ignored: frame pacing comes from the OpenXR runtime. */
	@Override
	public void setVSync (boolean vsync) {
	}

	/** Ignored: frame pacing comes from the OpenXR runtime. */
	@Override
	public void setForegroundFPS (int fps) {
	}

	@Override
	public BufferFormat getBufferFormat () {
		return bufferFormat;
	}

	@Override
	public boolean supportsExtension (String extension) {
		return extensions.contains(extension);
	}

	/** Ignored: an XR application must render continuously. */
	@Override
	public void setContinuousRendering (boolean isContinuous) {
	}

	@Override
	public boolean isContinuousRendering () {
		return true;
	}

	@Override
	public void requestRendering () {
	}

	@Override
	public boolean isFullscreen () {
		return true;
	}

	@Override
	public Cursor newCursor (Pixmap pixmap, int xHotspot, int yHotspot) {
		return null;
	}

	@Override
	public void setCursor (Cursor cursor) {
	}

	@Override
	public void setSystemCursor (SystemCursor systemCursor) {
	}

	private static final class XrMonitor extends Monitor {
		XrMonitor () {
			super(0, 0, "OpenXR headset");
		}
	}

	private static final class XrDisplayMode extends DisplayMode {
		XrDisplayMode (int width, int height, int refreshRate) {
			super(width, height, refreshRate, 32);
		}
	}
}

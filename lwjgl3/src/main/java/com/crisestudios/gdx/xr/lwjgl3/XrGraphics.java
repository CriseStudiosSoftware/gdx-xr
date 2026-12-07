package com.crisestudios.gdx.xr.lwjgl3;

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
 * {@link Graphics} seen by the application: delegates to the mirror window's LWJGL3 graphics but
 * reports the per-eye swapchain size as width/height and back buffer size.
 */
final class XrGraphics implements Graphics {

	private final Graphics window;
	private final XrRuntime runtime;

	XrGraphics (Graphics window, XrRuntime runtime) {
		this.window = window;
		this.runtime = runtime;
	}

	/** @return the mirror window's graphics */
	Graphics getWindowGraphics () {
		return window;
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

	// --- everything below delegates to the window ---

	@Override
	public boolean isGL30Available () {
		return window.isGL30Available();
	}

	@Override
	public boolean isGL31Available () {
		return window.isGL31Available();
	}

	@Override
	public boolean isGL32Available () {
		return window.isGL32Available();
	}

	@Override
	public GL20 getGL20 () {
		return window.getGL20();
	}

	@Override
	public GL30 getGL30 () {
		return window.getGL30();
	}

	@Override
	public GL31 getGL31 () {
		return window.getGL31();
	}

	@Override
	public GL32 getGL32 () {
		return window.getGL32();
	}

	@Override
	public void setGL20 (GL20 gl20) {
		window.setGL20(gl20);
	}

	@Override
	public void setGL30 (GL30 gl30) {
		window.setGL30(gl30);
	}

	@Override
	public void setGL31 (GL31 gl31) {
		window.setGL31(gl31);
	}

	@Override
	public void setGL32 (GL32 gl32) {
		window.setGL32(gl32);
	}

	@Override
	public long getFrameId () {
		return window.getFrameId();
	}

	@Override
	public float getDeltaTime () {
		return window.getDeltaTime();
	}

	@Override
	@SuppressWarnings("deprecation")
	public float getRawDeltaTime () {
		return window.getRawDeltaTime();
	}

	@Override
	public int getFramesPerSecond () {
		return window.getFramesPerSecond();
	}

	@Override
	public GraphicsType getType () {
		return window.getType();
	}

	@Override
	public GLVersion getGLVersion () {
		return window.getGLVersion();
	}

	@Override
	public float getPpiX () {
		return window.getPpiX();
	}

	@Override
	public float getPpiY () {
		return window.getPpiY();
	}

	@Override
	public float getPpcX () {
		return window.getPpcX();
	}

	@Override
	public float getPpcY () {
		return window.getPpcY();
	}

	@Override
	public float getDensity () {
		return window.getDensity();
	}

	@Override
	public boolean supportsDisplayModeChange () {
		return window.supportsDisplayModeChange();
	}

	@Override
	public Monitor getPrimaryMonitor () {
		return window.getPrimaryMonitor();
	}

	@Override
	public Monitor getMonitor () {
		return window.getMonitor();
	}

	@Override
	public Monitor[] getMonitors () {
		return window.getMonitors();
	}

	@Override
	public DisplayMode[] getDisplayModes () {
		return window.getDisplayModes();
	}

	@Override
	public DisplayMode[] getDisplayModes (Monitor monitor) {
		return window.getDisplayModes(monitor);
	}

	@Override
	public DisplayMode getDisplayMode () {
		return window.getDisplayMode();
	}

	@Override
	public DisplayMode getDisplayMode (Monitor monitor) {
		return window.getDisplayMode(monitor);
	}

	@Override
	public boolean setFullscreenMode (DisplayMode displayMode) {
		return window.setFullscreenMode(displayMode);
	}

	@Override
	public boolean setWindowedMode (int width, int height) {
		return window.setWindowedMode(width, height);
	}

	@Override
	public void setTitle (String title) {
		window.setTitle(title);
	}

	@Override
	public void setUndecorated (boolean undecorated) {
		window.setUndecorated(undecorated);
	}

	@Override
	public void setResizable (boolean resizable) {
		window.setResizable(resizable);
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
		return window.getBufferFormat();
	}

	@Override
	public boolean supportsExtension (String extension) {
		return window.supportsExtension(extension);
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
		return window.isFullscreen();
	}

	@Override
	public Cursor newCursor (Pixmap pixmap, int xHotspot, int yHotspot) {
		return window.newCursor(pixmap, xHotspot, yHotspot);
	}

	@Override
	public void setCursor (Cursor cursor) {
		window.setCursor(cursor);
	}

	@Override
	public void setSystemCursor (SystemCursor systemCursor) {
		window.setSystemCursor(systemCursor);
	}
}

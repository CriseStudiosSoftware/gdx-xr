package com.crisestudios.gdx.xr.lwjgl3;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import java.util.Locale;
import com.badlogic.gdx.graphics.GL20;
import com.crisestudios.gdx.xr.Xr;
import com.crisestudios.gdx.xr.XrApplicationListener;

/**
 * The listener actually handed to {@link com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application}. It
 * owns the {@link XrRuntime} and turns each LWJGL3 loop iteration into one OpenXR frame.
 */
final class XrListenerWrapper implements ApplicationListener {

	private static final long IDLE_SLEEP_MILLIS = 10;

	private final XrApplicationListener listener;
	private final XrLwjgl3ApplicationConfiguration config;
	private final Lwjgl3XrInput input = new Lwjgl3XrInput();
	private XrRuntime runtime;
	private XrGraphics graphics;
	private Graphics windowGraphics;

	XrListenerWrapper (XrApplicationListener listener, XrLwjgl3ApplicationConfiguration config) {
		this.listener = listener;
		this.config = config;
	}

	@Override
	public void create () {
		windowGraphics = Gdx.graphics;
		runtime = new XrRuntime(config, input);
		try {
			runtime.init();
		} catch (RuntimeException e) {
			runtime.dispose();
			runtime = null;
			throw e;
		}
		selectAudioDevice();
		graphics = new XrGraphics(windowGraphics, runtime);
		Xr.session = runtime;
		Xr.input = input;
		Gdx.graphics = graphics;
		listener.create();
		listener.resize(runtime.getEyeWidth(), runtime.getEyeHeight());
	}

	/** Switches {@code Gdx.audio} to the headset's output device, see {@link XrLwjgl3ApplicationConfiguration#setVrAudioOutputDevice}. */
	private void selectAudioDevice () {
		String wanted = config.vrAudioDevice;
		if (wanted == null || Gdx.audio == null) return;
		if (XrLwjgl3ApplicationConfiguration.AUTO_AUDIO_DEVICE.equals(wanted)) {
			// SteamVR already moves the system default to the headset; Meta's runtime does not
			if (!runtime.getRuntimeName().toLowerCase(Locale.ROOT).contains("oculus")) return;
			wanted = "Oculus Virtual Audio";
		}
		String needle = wanted.toLowerCase(Locale.ROOT);
		String[] devices = Gdx.audio.getAvailableOutputDevices();
		if (devices != null) {
			for (String device : devices) {
				if (device == null || !device.toLowerCase(Locale.ROOT).contains(needle)) continue;
				if (Gdx.audio.switchOutputDevice(device)) {
					Gdx.app.log("gdx-xr", "Audio output: " + device);
					return;
				}
			}
		}
		Gdx.app.log("gdx-xr", "Audio output: no device matching \"" + wanted + "\", keeping the system default");
	}

	/** Window resizes only affect the mirror; the application always sees the eye size. */
	@Override
	public void resize (int width, int height) {
	}

	@Override
	public void render () {
		// Lwjgl3Window.makeCurrent() resets Gdx.graphics before every render() call
		Gdx.graphics = graphics;
		runtime.pollEvents();
		int windowWidth = windowGraphics.getBackBufferWidth();
		int windowHeight = windowGraphics.getBackBufferHeight();
		if (!runtime.isSessionRunning()) {
			Gdx.gl.glViewport(0, 0, windowWidth, windowHeight);
			Gdx.gl.glClearColor(0f, 0f, 0f, 1f);
			Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
			try {
				Thread.sleep(IDLE_SLEEP_MILLIS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return;
		}
		runtime.frame(listener, windowWidth, windowHeight);
	}

	@Override
	public void pause () {
		listener.pause();
	}

	@Override
	public void resume () {
		listener.resume();
	}

	@Override
	public void dispose () {
		try {
			listener.dispose();
		} finally {
			if (runtime != null) runtime.dispose();
			Xr.session = null;
			Xr.input = null;
		}
	}
}

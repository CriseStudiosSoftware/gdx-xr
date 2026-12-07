package com.crisestudios.gdx.xr;

import com.badlogic.gdx.graphics.PerspectiveCamera;

/**
 * Convenience implementation of {@link XrApplicationListener} with empty methods, so subclasses
 * only override what they need (like libGDX's {@code ApplicationAdapter}).
 */
public abstract class XrApplicationAdapter implements XrApplicationListener {

	@Override
	public void create () {
	}

	@Override
	public void resize (int width, int height) {
	}

	@Override
	public void render () {
	}

	@Override
	public void renderEye (PerspectiveCamera eyeCamera, int eyeIndex) {
	}

	@Override
	public void pause () {
	}

	@Override
	public void resume () {
	}

	@Override
	public void dispose () {
	}
}

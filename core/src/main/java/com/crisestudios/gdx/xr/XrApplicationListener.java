package com.crisestudios.gdx.xr;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.graphics.PerspectiveCamera;

/**
 * An {@link ApplicationListener} that renders to an OpenXR headset.
 * <p>
 * Per frame the backend calls {@link #render()} exactly once (after {@code xrWaitFrame} and
 * {@code xrLocateViews}, so head and controller poses are already up to date), followed by
 * {@link #renderEye(PerspectiveCamera, int)} once per eye. Put game logic in {@code render()} and
 * only drawing in {@code renderEye()}.
 * <p>
 * {@code Gdx.graphics.getWidth()/getHeight()} report the per-eye swapchain size.
 */
public interface XrApplicationListener extends ApplicationListener {

	/**
	 * Draws the scene for one eye. The eye's swapchain image is already bound as the current
	 * framebuffer and the viewport is set; the backend clears nothing, so clear it yourself if needed.
	 * Don't change game state here, this method is called more than once per frame.
	 *
	 * @param eyeCamera camera already positioned and oriented for this eye with the runtime's
	 *                  (possibly asymmetric) projection; {@code combined} is up to date. Do not keep
	 *                  a reference across frames, the instance is reused.
	 * @param eyeIndex  {@code 0} = left eye, {@code 1} = right eye
	 */
	void renderEye (PerspectiveCamera eyeCamera, int eyeIndex);
}

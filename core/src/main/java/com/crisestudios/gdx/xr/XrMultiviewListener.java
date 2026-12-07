package com.crisestudios.gdx.xr;

/**
 * Opt-in single-pass stereo rendering ({@code GL_OVR_multiview2}). When the backend has multiview
 * enabled (Quest: {@code XrAndroidApplicationConfiguration.setMultiview(true)}) and the extension is
 * available, it calls {@link #renderEyes(XrStereoCamera)} once per frame instead of
 * {@link #renderEye} twice: a two-layer array framebuffer is bound and every draw call renders both
 * eyes at once, halving the CPU and driver cost of drawing.
 * <p>
 * Shaders used in {@code renderEyes} must be multiview shaders (they select the eye's matrices by
 * {@code gl_ViewID_OVR}). For {@code ModelBatch} use {@link XrMultiviewShaderProvider}; plain
 * {@code SpriteBatch} / {@code ShapeRenderer} / stock shaders do <b>not</b> work there. Offscreen
 * rendering (e.g. into a {@code FrameBuffer}) belongs in {@code render()} as usual.
 * <p>
 * {@link #renderEye} must still be implemented: it is used when multiview is unavailable (desktop,
 * missing extension, disabled in the configuration). Check {@link XrSession#isMultiviewActive()} if
 * resources depend on the path, e.g. which {@code ModelBatch} to create.
 */
public interface XrMultiviewListener extends XrApplicationListener {

	/**
	 * Draws the scene for both eyes in one pass. The multiview framebuffer is bound and the viewport
	 * set; clearing clears both eyes. Do not change game state here.
	 *
	 * @param camera a camera covering both eyes (for sorting and culling) that also carries the exact
	 *               per-eye cameras ({@link XrStereoCamera#getEye(int)}); reused every frame
	 */
	void renderEyes (XrStereoCamera camera);
}

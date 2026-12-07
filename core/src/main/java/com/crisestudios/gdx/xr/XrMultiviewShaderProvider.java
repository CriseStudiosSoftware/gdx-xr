package com.crisestudios.gdx.xr;

import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.Shader;
import com.badlogic.gdx.graphics.g3d.shaders.DefaultShader;
import com.badlogic.gdx.graphics.g3d.utils.DefaultShaderProvider;

/**
 * Shader provider for a {@code ModelBatch} used in {@link XrMultiviewListener#renderEyes}: creates
 * {@link XrMultiviewShader}s, i.e. libGDX's default shader rendering both eyes per draw call.
 *
 * <pre>
 * ModelBatch batch = Xr.session.isMultiviewActive() ? new ModelBatch(new XrMultiviewShaderProvider()) : new ModelBatch();
 * </pre>
 */
public class XrMultiviewShaderProvider extends DefaultShaderProvider {

	/** Uses the default {@link DefaultShader.Config}. */
	public XrMultiviewShaderProvider () {
		super();
	}

	/** @param config DefaultShader configuration (number of lights, custom shader sources, ...) */
	public XrMultiviewShaderProvider (DefaultShader.Config config) {
		super(config);
	}

	@Override
	protected Shader createShader (Renderable renderable) {
		return new XrMultiviewShader(renderable, config);
	}
}

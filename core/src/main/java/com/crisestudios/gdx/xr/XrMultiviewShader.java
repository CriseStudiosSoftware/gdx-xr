package com.crisestudios.gdx.xr;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.shaders.DefaultShader;
import com.badlogic.gdx.graphics.g3d.utils.RenderContext;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

/**
 * libGDX's {@link DefaultShader} turned into a multiview shader ({@code GL_OVR_multiview2}, GLSL ES
 * 3.00): it renders both eyes in one draw call, picking each eye's view-projection matrix and camera
 * position by {@code gl_ViewID_OVR}. Lighting, textures, skinning, fog and all other DefaultShader
 * features stay unchanged.
 * <p>
 * Only usable inside {@link XrMultiviewListener#renderEyes(XrStereoCamera)} with an
 * {@link XrStereoCamera}; create it through {@link XrMultiviewShaderProvider}.
 * <p>
 * Custom shaders can be converted the same way with {@link #toMultiviewVertex(String)} and
 * {@link #toMultiviewFragment(String)} if they use {@code u_projViewTrans} / {@code u_cameraPosition}
 * as the only camera uniforms.
 */
public class XrMultiviewShader extends DefaultShader {

	private static final String VERTEX_HEADER = "#version 300 es\n" //
		+ "#extension GL_OVR_multiview2 : require\n" //
		+ "layout(num_views = 2) in;\n" //
		+ "#define attribute in\n" //
		+ "#define varying out\n" //
		+ "#define texture2D texture\n" //
		+ "#define textureCube texture\n";
	private static final String FRAGMENT_HEADER = "#version 300 es\n" //
		+ "#extension GL_OVR_multiview2 : require\n" //
		+ "#define varying in\n" //
		+ "#define texture2D texture\n" //
		+ "#define textureCube texture\n" //
		+ "layout(location = 0) out mediump vec4 gdx_FragColor;\n" //
		+ "#define gl_FragColor gdx_FragColor\n";

	private final int uProjViewTrans, uCameraPosition;
	private final float[] matrices = new float[32];
	private final float[] positions = new float[8];

	/**
	 * @param renderable the renderable the shader is created for
	 * @param config     DefaultShader configuration; custom {@code vertexShader}/{@code fragmentShader} are
	 *                   converted as well
	 */
	public XrMultiviewShader (Renderable renderable, Config config) {
		super(renderable, config, createProgram(renderable, config));
		uProjViewTrans = register(new Uniform("u_projViewTransMV"));
		uCameraPosition = register(new Uniform("u_cameraPositionMV"));
	}

	private static ShaderProgram createProgram (Renderable renderable, Config config) {
		String prefix = createPrefix(renderable, config);
		String vertex = config.vertexShader != null ? config.vertexShader : getDefaultVertexShader();
		String fragment = config.fragmentShader != null ? config.fragmentShader : getDefaultFragmentShader();
		// #version must be the first line, so global prepends are suspended for this program
		String prependVertex = ShaderProgram.prependVertexCode, prependFragment = ShaderProgram.prependFragmentCode;
		ShaderProgram.prependVertexCode = null;
		ShaderProgram.prependFragmentCode = null;
		try {
			return new ShaderProgram(VERTEX_HEADER + prefix + toMultiviewVertex(vertex),
				FRAGMENT_HEADER + prefix + toMultiviewFragment(fragment));
		} finally {
			ShaderProgram.prependVertexCode = prependVertex;
			ShaderProgram.prependFragmentCode = prependFragment;
		}
	}

	/**
	 * Replaces the camera uniforms {@code u_projViewTrans} and {@code u_cameraPosition} by per-view arrays
	 * indexed with {@code gl_ViewID_OVR}. The source must not contain a {@code #version} line.
	 *
	 * @param vertexShader GLSL ES 1.00 style vertex shader body ({@code attribute}/{@code varying})
	 * @return the converted body; prepend the multiview header (as this class does)
	 */
	public static String toMultiviewVertex (String vertexShader) {
		return vertexShader
			.replace("uniform mat4 u_projViewTrans;",
				"uniform mat4 u_projViewTransMV[2];\n#define u_projViewTrans u_projViewTransMV[gl_ViewID_OVR]")
			.replace("uniform vec4 u_cameraPosition;",
				"uniform vec4 u_cameraPositionMV[2];\n#define u_cameraPosition u_cameraPositionMV[gl_ViewID_OVR]");
	}

	/**
	 * @param fragmentShader GLSL ES 1.00 style fragment shader body
	 * @return the body, with {@code u_cameraPosition} converted like {@link #toMultiviewVertex(String)}
	 */
	public static String toMultiviewFragment (String fragmentShader) {
		return fragmentShader.replace("uniform vec4 u_cameraPosition;",
			"uniform vec4 u_cameraPositionMV[2];\n#define u_cameraPosition u_cameraPositionMV[gl_ViewID_OVR]");
	}

	/** Uploads both eyes' matrices and positions; {@code camera} must be an {@link XrStereoCamera}. */
	@Override
	public void begin (Camera camera, RenderContext context) {
		super.begin(camera, context);
		if (!(camera instanceof XrStereoCamera)) {
			throw new IllegalArgumentException("XrMultiviewShader needs an XrStereoCamera (use it in renderEyes)");
		}
		XrStereoCamera stereo = (XrStereoCamera)camera;
		float fog = 1.1881f / (camera.far * camera.far); // same fog factor as DefaultShader
		for (int eye = 0; eye < 2; eye++) {
			XrEyeCamera eyeCamera = stereo.getEye(eye);
			System.arraycopy(eyeCamera.combined.val, 0, matrices, eye * 16, 16);
			positions[eye * 4] = eyeCamera.position.x;
			positions[eye * 4 + 1] = eyeCamera.position.y;
			positions[eye * 4 + 2] = eyeCamera.position.z;
			positions[eye * 4 + 3] = fog;
		}
		if (has(uProjViewTrans)) program.setUniformMatrix4fv(loc(uProjViewTrans), matrices, 0, 32);
		if (has(uCameraPosition)) program.setUniform4fv(loc(uCameraPosition), positions, 0, 8);
	}
}

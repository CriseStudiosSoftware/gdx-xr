package com.crisestudios.gdx.xr.android;

import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import com.badlogic.gdx.utils.GdxRuntimeException;

/**
 * The render thread's own OpenGL ES 3 context, current on a tiny pbuffer surface. All eye rendering
 * goes to OpenXR swapchain framebuffers, so no window surface is needed.
 */
final class XrEgl {

	EGLDisplay display = EGL14.EGL_NO_DISPLAY;
	EGLConfig config;
	EGLContext context = EGL14.EGL_NO_CONTEXT;
	private EGLSurface surface = EGL14.EGL_NO_SURFACE;

	/** Creates display, config, context and pbuffer and makes the context current on the calling thread. */
	void create () {
		display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
		if (display == EGL14.EGL_NO_DISPLAY) throw error("eglGetDisplay");
		int[] version = new int[2];
		if (!EGL14.eglInitialize(display, version, 0, version, 1)) throw error("eglInitialize");

		int[] attributes = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
			EGL14.EGL_DEPTH_SIZE, 0, EGL14.EGL_STENCIL_SIZE, 0, EGL14.EGL_SAMPLES, 0, EGL14.EGL_RENDERABLE_TYPE,
			EGLExt.EGL_OPENGL_ES3_BIT_KHR, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE};
		EGLConfig[] configs = new EGLConfig[1];
		int[] count = new int[1];
		if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) || count[0] == 0) {
			throw error("eglChooseConfig (no RGBA8 OpenGL ES 3 config)");
		}
		config = configs[0];

		int[] contextAttributes = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE};
		context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, contextAttributes, 0);
		if (context == EGL14.EGL_NO_CONTEXT) throw error("eglCreateContext");

		int[] surfaceAttributes = {EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE};
		surface = EGL14.eglCreatePbufferSurface(display, config, surfaceAttributes, 0);
		if (surface == EGL14.EGL_NO_SURFACE) throw error("eglCreatePbufferSurface");
		if (!EGL14.eglMakeCurrent(display, surface, surface, context)) throw error("eglMakeCurrent");
	}

	/** Releases everything created by {@link #create()}; safe after a partial create. */
	void destroy () {
		if (display == EGL14.EGL_NO_DISPLAY) return;
		EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
		if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface);
		if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
		EGL14.eglTerminate(display);
		surface = EGL14.EGL_NO_SURFACE;
		context = EGL14.EGL_NO_CONTEXT;
		display = EGL14.EGL_NO_DISPLAY;
	}

	private static GdxRuntimeException error (String call) {
		return new GdxRuntimeException(call + " failed: EGL error 0x" + Integer.toHexString(EGL14.eglGetError()));
	}
}

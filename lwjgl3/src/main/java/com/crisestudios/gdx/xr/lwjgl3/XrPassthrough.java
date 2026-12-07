package com.crisestudios.gdx.xr.lwjgl3;

import static com.crisestudios.gdx.xr.lwjgl3.XrResults.check;
import static org.lwjgl.openxr.FBPassthrough.*;
import static org.lwjgl.openxr.XR10.XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT;
import static org.lwjgl.openxr.XR10.XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND;
import static org.lwjgl.openxr.XR10.XR_SUCCEEDED;
import static org.lwjgl.openxr.XR10.xrEnumerateEnvironmentBlendModes;
import static org.lwjgl.system.MemoryStack.stackPush;

import com.badlogic.gdx.Gdx;
import java.nio.IntBuffer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.openxr.XrCompositionLayerPassthroughFB;
import org.lwjgl.openxr.XrInstance;
import org.lwjgl.openxr.XrPassthroughCreateInfoFB;
import org.lwjgl.openxr.XrPassthroughFB;
import org.lwjgl.openxr.XrPassthroughLayerCreateInfoFB;
import org.lwjgl.openxr.XrPassthroughLayerFB;
import org.lwjgl.openxr.XrSession;
import org.lwjgl.system.MemoryStack;

/**
 * Desktop passthrough. Two mechanisms, chosen at startup:
 * <ul>
 * <li>{@code XR_FB_passthrough}: a camera layer below the projection layer (Meta Horizon Link with
 * "Passthrough over Link" enabled);</li>
 * <li>{@code XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND}: the runtime blends the eye images over the camera
 * view by their alpha (e.g. SteamVR with Steam Link, if offered).</li>
 * </ul>
 * In both cases the application clears with alpha 0 where the real world should show.
 */
final class XrPassthrough {

	private final XrPassthroughFB passthrough;
	private final XrPassthroughLayerFB layer;
	private final XrCompositionLayerPassthroughFB composition;
	private boolean enabled;

	private XrPassthrough (XrPassthroughFB passthrough, XrPassthroughLayerFB layer) {
		this.passthrough = passthrough;
		this.layer = layer;
		composition = layer == null ? null
			: XrCompositionLayerPassthroughFB.calloc().type$Default().flags(XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT)
				.layerHandle(layer);
	}

	/**
	 * Sets passthrough up, preferring {@code XR_FB_passthrough} when its extension was enabled.
	 *
	 * @param fbExtension whether {@code XR_FB_passthrough} was enabled on the instance
	 * @return the passthrough, or {@code null} if the runtime offers neither mechanism (logged)
	 */
	static XrPassthrough create (XrInstance instance, long systemId, int viewConfig, XrSession session, boolean fbExtension) {
		try (MemoryStack stack = stackPush()) {
			if (fbExtension) {
				PointerBuffer handle = stack.mallocPointer(1);
				XrPassthroughCreateInfoFB createInfo = XrPassthroughCreateInfoFB.calloc(stack).type$Default();
				int result = xrCreatePassthroughFB(session, createInfo, handle);
				if (XR_SUCCEEDED(result)) {
					XrPassthroughFB passthrough = new XrPassthroughFB(handle.get(0), session);
					XrPassthroughLayerCreateInfoFB layerInfo = XrPassthroughLayerCreateInfoFB.calloc(stack)
						.type$Default()
						.passthrough(passthrough)
						.purpose(XR_PASSTHROUGH_LAYER_PURPOSE_RECONSTRUCTION_FB);
					result = xrCreatePassthroughLayerFB(session, layerInfo, handle);
					if (XR_SUCCEEDED(result)) {
						Gdx.app.log("gdx-xr", "Passthrough: available (XR_FB_passthrough)");
						return new XrPassthrough(passthrough, new XrPassthroughLayerFB(handle.get(0), session));
					}
					xrDestroyPassthroughFB(passthrough);
				}
				Gdx.app.log("gdx-xr", "XR_FB_passthrough unavailable: " + XrResults.name(result)
					+ " (Meta Horizon Link: enable Settings > Beta > Passthrough over Link)");
			}

			IntBuffer count = stack.mallocInt(1);
			check(xrEnumerateEnvironmentBlendModes(instance, systemId, viewConfig, count, null), "xrEnumerateEnvironmentBlendModes");
			IntBuffer modes = stack.mallocInt(count.get(0));
			check(xrEnumerateEnvironmentBlendModes(instance, systemId, viewConfig, count, modes), "xrEnumerateEnvironmentBlendModes");
			for (int i = 0; i < count.get(0); i++) {
				if (modes.get(i) == XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND) {
					Gdx.app.log("gdx-xr", "Passthrough: available (alpha blend mode)");
					return new XrPassthrough(null, null);
				}
			}
			Gdx.app.log("gdx-xr", "Passthrough not supported by the runtime");
			return null;
		}
	}

	/** @return the camera layer to submit below the projection layer, or {@code null} for blend-mode passthrough */
	XrCompositionLayerPassthroughFB getCompositionLayer () {
		return composition;
	}

	/** @return {@code true} if passthrough is done by the environment blend mode instead of a layer */
	boolean usesBlendMode () {
		return layer == null;
	}

	boolean isEnabled () {
		return enabled;
	}

	/** Starts or pauses the camera feed (layer mode); blend mode just switches at the next frame. */
	void setEnabled (boolean on) {
		if (on == enabled) return;
		if (layer != null) {
			if (on) {
				check(xrPassthroughStartFB(passthrough), "xrPassthroughStartFB");
				check(xrPassthroughLayerResumeFB(layer), "xrPassthroughLayerResumeFB");
			} else {
				check(xrPassthroughLayerPauseFB(layer), "xrPassthroughLayerPauseFB");
				check(xrPassthroughPauseFB(passthrough), "xrPassthroughPauseFB");
			}
		}
		enabled = on;
	}

	void dispose () {
		if (layer != null) xrDestroyPassthroughLayerFB(layer);
		if (passthrough != null) xrDestroyPassthroughFB(passthrough);
		if (composition != null) composition.free();
		enabled = false;
	}
}

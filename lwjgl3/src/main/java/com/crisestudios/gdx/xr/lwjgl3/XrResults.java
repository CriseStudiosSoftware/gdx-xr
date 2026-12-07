package com.crisestudios.gdx.xr.lwjgl3;

import static org.lwjgl.openxr.XR10.*;
import static org.lwjgl.system.MemoryStack.stackPush;

import com.badlogic.gdx.utils.GdxRuntimeException;
import java.nio.ByteBuffer;
import org.lwjgl.openxr.XrInstance;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/** {@code XrResult} checking: failures become a {@link GdxRuntimeException} carrying the result name. */
final class XrResults {

	/** Instance used for {@code xrResultToString}; {@code null} until the instance exists. */
	static XrInstance instance;

	private XrResults () {
	}

	/**
	 * Throws if {@code result} is an error code. Success codes (including qualified successes like
	 * {@code XR_SESSION_LOSS_PENDING}) are returned for the caller to inspect.
	 *
	 * @param result value returned by an OpenXR call
	 * @param call   name of the call, used in the exception message
	 * @return {@code result}
	 */
	static int check (int result, String call) {
		if (XR_SUCCEEDED(result)) return result;
		String message = call + " failed: " + name(result);
		if (result == XR_ERROR_RUNTIME_UNAVAILABLE || result == XR_ERROR_RUNTIME_FAILURE
			|| result == XR_ERROR_INSTANCE_LOST) {
			message += " - is an OpenXR runtime (Meta Quest Link, SteamVR) installed and set as the active runtime?";
		} else if (result == XR_ERROR_FORM_FACTOR_UNAVAILABLE) {
			message += " - is the headset connected (Quest Link / Air Link active)?";
		}
		throw new GdxRuntimeException(message);
	}

	/**
	 * @param result an {@code XrResult} value
	 * @return the result's enum name, e.g. {@code XR_ERROR_SESSION_LOST}
	 */
	static String name (int result) {
		if (instance != null) {
			try (MemoryStack stack = stackPush()) {
				ByteBuffer buffer = stack.calloc(XR_MAX_RESULT_STRING_SIZE);
				if (XR_SUCCEEDED(xrResultToString(instance, result, buffer))) return MemoryUtil.memUTF8(buffer, MemoryUtil.memLengthNT1(buffer)); // without the trailing NULs
			}
		}
		switch (result) {
		case XR_SUCCESS:
			return "XR_SUCCESS";
		case XR_ERROR_RUNTIME_FAILURE:
			return "XR_ERROR_RUNTIME_FAILURE";
		case XR_ERROR_RUNTIME_UNAVAILABLE:
			return "XR_ERROR_RUNTIME_UNAVAILABLE";
		case XR_ERROR_INSTANCE_LOST:
			return "XR_ERROR_INSTANCE_LOST";
		case XR_ERROR_EXTENSION_NOT_PRESENT:
			return "XR_ERROR_EXTENSION_NOT_PRESENT";
		case XR_ERROR_API_VERSION_UNSUPPORTED:
			return "XR_ERROR_API_VERSION_UNSUPPORTED";
		case XR_ERROR_FORM_FACTOR_UNAVAILABLE:
			return "XR_ERROR_FORM_FACTOR_UNAVAILABLE";
		default:
			return "XrResult(" + result + ")";
		}
	}
}

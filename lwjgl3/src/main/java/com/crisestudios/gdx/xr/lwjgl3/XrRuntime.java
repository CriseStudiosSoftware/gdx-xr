package com.crisestudios.gdx.xr.lwjgl3;

import static com.crisestudios.gdx.xr.lwjgl3.XrResults.check;
import static org.lwjgl.openxr.XR10.*;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.system.MemoryUtil.NULL;
import static org.lwjgl.system.MemoryUtil.memCopy;
import static org.lwjgl.system.MemoryUtil.memGetFloat;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.glutils.GLVersion;
import com.badlogic.gdx.utils.GdxRuntimeException;
import com.crisestudios.gdx.xr.XrApplicationListener;
import com.crisestudios.gdx.xr.XrEyeCamera;
import com.crisestudios.gdx.xr.XrFov;
import com.crisestudios.gdx.xr.XrPose;
import com.crisestudios.gdx.xr.XrSession;
import com.crisestudios.gdx.xr.XrSessionState;
import com.crisestudios.gdx.xr.lwjgl3.XrLwjgl3ApplicationConfiguration.ReferenceSpace;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWNativeWGL;
import org.lwjgl.openxr.EXTHandTracking;
import org.lwjgl.openxr.EXTHandTrackingDataSource;
import org.lwjgl.openxr.EXTLocalFloor;
import org.lwjgl.openxr.FBPassthrough;
import org.lwjgl.openxr.KHROpenGLEnable;
import org.lwjgl.openxr.XrApplicationInfo;
import org.lwjgl.openxr.XrCompositionLayerPassthroughFB;
import org.lwjgl.openxr.XrCompositionLayerProjection;
import org.lwjgl.openxr.XrCompositionLayerProjectionView;
import org.lwjgl.openxr.XrEventDataBuffer;
import org.lwjgl.openxr.XrEventDataSessionStateChanged;
import org.lwjgl.openxr.XrExtensionProperties;
import org.lwjgl.openxr.XrFovf;
import org.lwjgl.openxr.XrFrameBeginInfo;
import org.lwjgl.openxr.XrFrameEndInfo;
import org.lwjgl.openxr.XrFrameState;
import org.lwjgl.openxr.XrFrameWaitInfo;
import org.lwjgl.openxr.XrGraphicsBindingOpenGLWin32KHR;
import org.lwjgl.openxr.XrGraphicsRequirementsOpenGLKHR;
import org.lwjgl.openxr.XrInstance;
import org.lwjgl.openxr.XrInstanceCreateInfo;
import org.lwjgl.openxr.XrInstanceProperties;
import org.lwjgl.openxr.XrPosef;
import org.lwjgl.openxr.XrReferenceSpaceCreateInfo;
import org.lwjgl.openxr.XrSessionBeginInfo;
import org.lwjgl.openxr.XrSessionCreateInfo;
import org.lwjgl.openxr.XrSpace;
import org.lwjgl.openxr.XrSpaceLocation;
import org.lwjgl.openxr.XrSwapchain;
import org.lwjgl.openxr.XrSwapchainCreateInfo;
import org.lwjgl.openxr.XrSwapchainImageAcquireInfo;
import org.lwjgl.openxr.XrSwapchainImageBaseHeader;
import org.lwjgl.openxr.XrSwapchainImageOpenGLKHR;
import org.lwjgl.openxr.XrSwapchainImageReleaseInfo;
import org.lwjgl.openxr.XrSwapchainImageWaitInfo;
import org.lwjgl.openxr.XrSystemGetInfo;
import org.lwjgl.openxr.XrSystemProperties;
import org.lwjgl.openxr.XrView;
import org.lwjgl.openxr.XrViewConfigurationView;
import org.lwjgl.openxr.XrViewLocateInfo;
import org.lwjgl.openxr.XrViewState;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.WGL;
import org.lwjgl.system.MemoryStack;

/**
 * The OpenXR core of the desktop backend: instance, system, session, spaces, swapchains, event
 * handling and the per-frame loop. All per-frame structs are allocated once in {@link #init()}, so
 * {@link #frame} does not allocate.
 */
final class XrRuntime implements XrSession {

	private static final String TAG = "gdx-xr";
	private static final int EYES = 2;
	private static final int VIEW_CONFIG = XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;

	private final XrLwjgl3ApplicationConfiguration config;
	private final Lwjgl3XrInput input;

	// OpenXR handles
	private XrInstance instance;
	private long systemId;
	private String runtimeName = "";
	private boolean hasLocalFloorExtension;
	private boolean handTrackingExtension;
	private boolean handDataSourceExtension;
	private boolean passthroughExtension;
	private org.lwjgl.openxr.XrSession session;
	private XrSpace appSpace;
	private XrSpace viewSpace;
	private final XrSwapchain[] swapchains = new XrSwapchain[EYES];
	private XrControllers controllers;
	/** {@code null} if hand tracking is disabled or unsupported. */
	private XrHandTracking handTracking;
	/** {@code null} if passthrough is disabled or unsupported. */
	private XrPassthrough passthrough;

	// GL resources: per eye one depth buffer and one FBO per swapchain image
	private final int[] eyeWidth = new int[EYES];
	private final int[] eyeHeight = new int[EYES];
	private final int[] depthBuffers = new int[EYES];
	private final int[][] framebuffers = new int[EYES][];

	// state
	private XrSessionState state = XrSessionState.UNKNOWN;
	private boolean sessionRunning;
	private boolean exitRequested;
	private long predictedDisplayTime;
	private float refreshRate;

	// reusable per-frame data
	private final XrEyeCamera[] eyeCameras = new XrEyeCamera[EYES];
	private final XrPose eyePose = new XrPose();
	private final XrFov eyeFov = new XrFov();
	private XrEventDataBuffer eventBuffer;
	private XrFrameWaitInfo frameWaitInfo;
	private XrFrameState frameState;
	private XrFrameBeginInfo frameBeginInfo;
	private XrFrameEndInfo frameEndInfo;
	private XrViewLocateInfo viewLocateInfo;
	private XrViewState viewState;
	private XrView.Buffer views;
	private XrCompositionLayerProjection projectionLayer;
	private XrCompositionLayerProjectionView.Buffer projectionViews;
	private PointerBuffer layers;
	private XrSpaceLocation headLocation;
	private XrSwapchainImageAcquireInfo acquireInfo;
	private XrSwapchainImageWaitInfo waitInfo;
	private XrSwapchainImageReleaseInfo releaseInfo;
	private IntBuffer imageIndex;
	private IntBuffer viewCountOut;

	XrRuntime (XrLwjgl3ApplicationConfiguration config, Lwjgl3XrInput input) {
		this.config = config;
		this.input = input;
	}

	/** Creates instance, session, spaces, swapchains and framebuffers. The GL context must be current. */
	void init () {
		try (MemoryStack stack = stackPush()) {
			createInstance(stack);
			createSystem(stack);
			checkGraphicsRequirements(stack);
			createSession(stack);
			createSpaces(stack);
			controllers = new XrControllers(instance, session, input.controllers);
			controllers.init();
			input.actions = controllers;
			if (handTrackingExtension) handTracking = XrHandTracking.create(instance, systemId, session, handDataSourceExtension);
			if (config.passthrough) passthrough = XrPassthrough.create(instance, systemId, VIEW_CONFIG, session, passthroughExtension);
			createSwapchains(stack);
		}
		allocateFrameStructs();
		for (int eye = 0; eye < EYES; eye++) {
			eyeCameras[eye] = new XrEyeCamera(eyeWidth[eye], eyeHeight[eye]);
			eyeCameras[eye].near = config.near;
			eyeCameras[eye].far = config.far;
		}
	}

	private void createInstance (MemoryStack stack) {
		IntBuffer count = stack.mallocInt(1);
		check(xrEnumerateInstanceExtensionProperties((CharSequence)null, count, null), "xrEnumerateInstanceExtensionProperties");
		XrExtensionProperties.Buffer properties = XrExtensionProperties.calloc(count.get(0), stack);
		for (int i = 0; i < properties.capacity(); i++) properties.get(i).type$Default();
		check(xrEnumerateInstanceExtensionProperties((CharSequence)null, count, properties), "xrEnumerateInstanceExtensionProperties");

		boolean hasOpenGL = false, hasHandTracking = false, hasHandDataSource = false, hasPassthrough = false;
		for (int i = 0; i < count.get(0); i++) {
			String name = properties.get(i).extensionNameString();
			if (KHROpenGLEnable.XR_KHR_OPENGL_ENABLE_EXTENSION_NAME.equals(name)) hasOpenGL = true;
			if (EXTLocalFloor.XR_EXT_LOCAL_FLOOR_EXTENSION_NAME.equals(name)) hasLocalFloorExtension = true;
			if (EXTHandTracking.XR_EXT_HAND_TRACKING_EXTENSION_NAME.equals(name)) hasHandTracking = true;
			if (FBPassthrough.XR_FB_PASSTHROUGH_EXTENSION_NAME.equals(name)) hasPassthrough = true;
			if (EXTHandTrackingDataSource.XR_EXT_HAND_TRACKING_DATA_SOURCE_EXTENSION_NAME.equals(name)) hasHandDataSource = true;
		}
		if (Gdx.app.getLogLevel() >= com.badlogic.gdx.Application.LOG_DEBUG) {
			StringBuilder all = new StringBuilder("Runtime extensions:");
			for (int i = 0; i < count.get(0); i++) all.append(' ').append(properties.get(i).extensionNameString());
			Gdx.app.debug(TAG, all.toString());
		}
		handTrackingExtension = hasHandTracking && config.handTracking;
		handDataSourceExtension = handTrackingExtension && hasHandDataSource;
		passthroughExtension = hasPassthrough && config.passthrough;
		if (config.handTracking && !hasHandTracking) Gdx.app.log(TAG, "Hand tracking not supported by the runtime");
		boolean enableLocalFloor = hasLocalFloorExtension && config.referenceSpace == ReferenceSpace.LOCAL_FLOOR;
		if (!hasOpenGL) {
			throw new GdxRuntimeException("The active OpenXR runtime does not support "
				+ KHROpenGLEnable.XR_KHR_OPENGL_ENABLE_EXTENSION_NAME + " (OpenGL rendering)");
		}

		PointerBuffer extensions = stack.mallocPointer(5);
		extensions.put(stack.UTF8(KHROpenGLEnable.XR_KHR_OPENGL_ENABLE_EXTENSION_NAME));
		if (enableLocalFloor) extensions.put(stack.UTF8(EXTLocalFloor.XR_EXT_LOCAL_FLOOR_EXTENSION_NAME));
		if (handTrackingExtension) extensions.put(stack.UTF8(EXTHandTracking.XR_EXT_HAND_TRACKING_EXTENSION_NAME));
		if (handDataSourceExtension) {
			extensions.put(stack.UTF8(EXTHandTrackingDataSource.XR_EXT_HAND_TRACKING_DATA_SOURCE_EXTENSION_NAME));
		}
		if (passthroughExtension) extensions.put(stack.UTF8(FBPassthrough.XR_FB_PASSTHROUGH_EXTENSION_NAME));
		extensions.flip();

		XrInstanceCreateInfo createInfo = XrInstanceCreateInfo.calloc(stack)
			.type$Default()
			.applicationInfo(XrApplicationInfo.calloc(stack)
				.applicationName(stack.UTF8(config.xrApplicationName))
				.applicationVersion(1)
				.engineName(stack.UTF8("gdx-xr"))
				.engineVersion(1)
				.apiVersion(XR_API_VERSION_1_0))
			.enabledExtensionNames(extensions);
		PointerBuffer handle = stack.mallocPointer(1);
		check(xrCreateInstance(createInfo, handle), "xrCreateInstance");
		instance = new XrInstance(handle.get(0), createInfo);
		XrResults.instance = instance;

		XrInstanceProperties properties2 = XrInstanceProperties.calloc(stack).type$Default();
		check(xrGetInstanceProperties(instance, properties2), "xrGetInstanceProperties");
		long v = properties2.runtimeVersion();
		runtimeName = properties2.runtimeNameString();
		Gdx.app.log(TAG, "OpenXR runtime: " + properties2.runtimeNameString() + " " + XR_VERSION_MAJOR(v) + "."
			+ XR_VERSION_MINOR(v) + "." + XR_VERSION_PATCH(v));
	}

	private void createSystem (MemoryStack stack) {
		XrSystemGetInfo getInfo = XrSystemGetInfo.calloc(stack).type$Default().formFactor(XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY);
		LongBuffer id = stack.mallocLong(1);
		check(xrGetSystem(instance, getInfo, id), "xrGetSystem");
		systemId = id.get(0);

		XrSystemProperties properties = XrSystemProperties.calloc(stack).type$Default();
		check(xrGetSystemProperties(instance, systemId, properties), "xrGetSystemProperties");

		IntBuffer count = stack.mallocInt(1);
		check(xrEnumerateViewConfigurationViews(instance, systemId, VIEW_CONFIG, count, null), "xrEnumerateViewConfigurationViews");
		if (count.get(0) != EYES) throw new GdxRuntimeException("Expected 2 stereo views, runtime reports " + count.get(0));
		XrViewConfigurationView.Buffer configViews = XrViewConfigurationView.calloc(count.get(0), stack);
		for (int i = 0; i < configViews.capacity(); i++) configViews.get(i).type$Default();
		check(xrEnumerateViewConfigurationViews(instance, systemId, VIEW_CONFIG, count, configViews), "xrEnumerateViewConfigurationViews");
		for (int eye = 0; eye < EYES; eye++) {
			eyeWidth[eye] = configViews.get(eye).recommendedImageRectWidth();
			eyeHeight[eye] = configViews.get(eye).recommendedImageRectHeight();
		}
		Gdx.app.log(TAG, "System: " + properties.systemNameString() + ", eye resolution " + eyeWidth[0] + "x" + eyeHeight[0]);
	}

	private void checkGraphicsRequirements (MemoryStack stack) {
		XrGraphicsRequirementsOpenGLKHR requirements = XrGraphicsRequirementsOpenGLKHR.calloc(stack).type$Default();
		check(KHROpenGLEnable.xrGetOpenGLGraphicsRequirementsKHR(instance, systemId, requirements),
			"xrGetOpenGLGraphicsRequirementsKHR");
		GLVersion gl = Gdx.graphics.getGLVersion();
		long version = XR_MAKE_VERSION(gl.getMajorVersion(), gl.getMinorVersion(), 0);
		long min = requirements.minApiVersionSupported();
		if (version < min) {
			throw new GdxRuntimeException("OpenGL " + gl.getMajorVersion() + "." + gl.getMinorVersion()
				+ " is too old for the OpenXR runtime, it requires " + XR_VERSION_MAJOR(min) + "." + XR_VERSION_MINOR(min));
		}
	}

	private void createSession (MemoryStack stack) {
		XrGraphicsBindingOpenGLWin32KHR binding = XrGraphicsBindingOpenGLWin32KHR.calloc(stack)
			.type$Default()
			.hDC(WGL.wglGetCurrentDC())
			.hGLRC(GLFWNativeWGL.glfwGetWGLContext(GLFW.glfwGetCurrentContext()));
		XrSessionCreateInfo createInfo = XrSessionCreateInfo.calloc(stack).type$Default().next(binding).systemId(systemId);
		PointerBuffer handle = stack.mallocPointer(1);
		check(xrCreateSession(instance, createInfo, handle), "xrCreateSession");
		session = new org.lwjgl.openxr.XrSession(handle.get(0), instance);
	}

	private void createSpaces (MemoryStack stack) {
		IntBuffer count = stack.mallocInt(1);
		check(xrEnumerateReferenceSpaces(session, count, null), "xrEnumerateReferenceSpaces");
		IntBuffer types = stack.mallocInt(count.get(0));
		check(xrEnumerateReferenceSpaces(session, count, types), "xrEnumerateReferenceSpaces");
		boolean hasStage = false, hasLocalFloor = false;
		for (int i = 0; i < count.get(0); i++) {
			if (types.get(i) == XR_REFERENCE_SPACE_TYPE_STAGE) hasStage = true;
			if (types.get(i) == EXTLocalFloor.XR_REFERENCE_SPACE_TYPE_LOCAL_FLOOR_EXT) hasLocalFloor = hasLocalFloorExtension;
		}
		int type;
		String name;
		if (config.referenceSpace == ReferenceSpace.LOCAL_FLOOR && hasLocalFloor) {
			type = EXTLocalFloor.XR_REFERENCE_SPACE_TYPE_LOCAL_FLOOR_EXT;
			name = "LOCAL_FLOOR";
		} else if (config.referenceSpace != ReferenceSpace.LOCAL && hasStage) {
			type = XR_REFERENCE_SPACE_TYPE_STAGE;
			name = "STAGE";
		} else {
			type = XR_REFERENCE_SPACE_TYPE_LOCAL;
			name = "LOCAL";
		}
		appSpace = createReferenceSpace(stack, type);
		viewSpace = createReferenceSpace(stack, XR_REFERENCE_SPACE_TYPE_VIEW);
		Gdx.app.log(TAG, "Reference space: " + name
			+ (config.referenceSpace.name().equals(name) ? "" : " (" + config.referenceSpace + " not available)"));
	}

	private XrSpace createReferenceSpace (MemoryStack stack, int type) {
		XrReferenceSpaceCreateInfo createInfo = XrReferenceSpaceCreateInfo.calloc(stack).type$Default().referenceSpaceType(type);
		createInfo.poseInReferenceSpace().orientation().w(1f);
		PointerBuffer handle = stack.mallocPointer(1);
		check(xrCreateReferenceSpace(session, createInfo, handle), "xrCreateReferenceSpace");
		return new XrSpace(handle.get(0), session);
	}

	private void createSwapchains (MemoryStack stack) {
		IntBuffer count = stack.mallocInt(1);
		check(xrEnumerateSwapchainFormats(session, count, null), "xrEnumerateSwapchainFormats");
		LongBuffer formats = stack.mallocLong(count.get(0));
		check(xrEnumerateSwapchainFormats(session, count, formats), "xrEnumerateSwapchainFormats");
		long format = chooseFormat(formats, count.get(0));
		Gdx.app.log(TAG, "Swapchain format: " + (format == GL21.GL_SRGB8_ALPHA8 ? "GL_SRGB8_ALPHA8"
			: format == GL11.GL_RGBA8 ? "GL_RGBA8" : "0x" + Long.toHexString(format)));

		for (int eye = 0; eye < EYES; eye++) {
			XrSwapchainCreateInfo createInfo = XrSwapchainCreateInfo.calloc(stack)
				.type$Default()
				.usageFlags(XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT | XR_SWAPCHAIN_USAGE_SAMPLED_BIT)
				.format(format)
				.sampleCount(1)
				.width(eyeWidth[eye])
				.height(eyeHeight[eye])
				.faceCount(1)
				.arraySize(1)
				.mipCount(1);
			PointerBuffer handle = stack.mallocPointer(1);
			check(xrCreateSwapchain(session, createInfo, handle), "xrCreateSwapchain");
			swapchains[eye] = new XrSwapchain(handle.get(0), session);

			check(xrEnumerateSwapchainImages(swapchains[eye], count, null), "xrEnumerateSwapchainImages");
			int imageCount = count.get(0);
			XrSwapchainImageOpenGLKHR.Buffer images = XrSwapchainImageOpenGLKHR.calloc(imageCount, stack);
			for (int i = 0; i < imageCount; i++) images.get(i).type$Default();
			check(xrEnumerateSwapchainImages(swapchains[eye], count,
				XrSwapchainImageBaseHeader.create(images.address(), imageCount)), "xrEnumerateSwapchainImages");

			depthBuffers[eye] = GL30.glGenRenderbuffers();
			GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depthBuffers[eye]);
			GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH24_STENCIL8, eyeWidth[eye], eyeHeight[eye]);
			GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, 0);

			framebuffers[eye] = new int[imageCount];
			for (int i = 0; i < imageCount; i++) {
				int fbo = GL30.glGenFramebuffers();
				GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
				GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, images.get(i).image(), 0);
				GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL30.GL_RENDERBUFFER,
					depthBuffers[eye]);
				int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
				if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
					throw new GdxRuntimeException("Eye framebuffer incomplete: 0x" + Integer.toHexString(status));
				}
				framebuffers[eye][i] = fbo;
			}
			GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
		}
	}

	/**
	 * Prefers an sRGB format: libGDX writes gamma-space colors, and with GL_FRAMEBUFFER_SRGB left
	 * disabled they are stored unchanged and interpreted as sRGB by the compositor.
	 */
	private static long chooseFormat (LongBuffer formats, int count) {
		for (int i = 0; i < count; i++) {
			if (formats.get(i) == GL21.GL_SRGB8_ALPHA8) return GL21.GL_SRGB8_ALPHA8;
		}
		for (int i = 0; i < count; i++) {
			if (formats.get(i) == GL11.GL_RGBA8) return GL11.GL_RGBA8;
		}
		if (count == 0) throw new GdxRuntimeException("OpenXR runtime offers no swapchain formats");
		return formats.get(0);
	}

	private void allocateFrameStructs () {
		eventBuffer = XrEventDataBuffer.calloc();
		frameWaitInfo = XrFrameWaitInfo.calloc().type$Default();
		frameState = XrFrameState.calloc().type$Default();
		frameBeginInfo = XrFrameBeginInfo.calloc().type$Default();
		viewLocateInfo = XrViewLocateInfo.calloc().type$Default().viewConfigurationType(VIEW_CONFIG).space(appSpace);
		viewState = XrViewState.calloc().type$Default();
		views = XrView.calloc(EYES);
		for (int i = 0; i < EYES; i++) views.get(i).type$Default();
		headLocation = XrSpaceLocation.calloc().type$Default();

		projectionViews = XrCompositionLayerProjectionView.calloc(EYES);
		for (int eye = 0; eye < EYES; eye++) {
			XrCompositionLayerProjectionView view = projectionViews.get(eye).type$Default();
			view.subImage().swapchain(swapchains[eye]).imageArrayIndex(0);
			view.subImage().imageRect().extent().width(eyeWidth[eye]).height(eyeHeight[eye]);
		}
		projectionLayer = XrCompositionLayerProjection.calloc().type$Default().space(appSpace).views(projectionViews);
		layers = PointerBuffer.allocateDirect(2); // optional passthrough layer + projection layer
		layers.put(0, projectionLayer.address());
		frameEndInfo = XrFrameEndInfo.calloc().type$Default().environmentBlendMode(XR_ENVIRONMENT_BLEND_MODE_OPAQUE).layers(layers);

		acquireInfo = XrSwapchainImageAcquireInfo.calloc().type$Default();
		waitInfo = XrSwapchainImageWaitInfo.calloc().type$Default().timeout(XR_INFINITE_DURATION);
		releaseInfo = XrSwapchainImageReleaseInfo.calloc().type$Default();
		imageIndex = org.lwjgl.BufferUtils.createIntBuffer(1);
		viewCountOut = org.lwjgl.BufferUtils.createIntBuffer(1);
	}

	/** Drains the OpenXR event queue and reacts to session state changes. */
	void pollEvents () {
		while (true) {
			eventBuffer.type$Default().next(NULL);
			int result = check(xrPollEvent(instance, eventBuffer), "xrPollEvent");
			if (result == XR_EVENT_UNAVAILABLE) return;
			switch (eventBuffer.type()) {
			case XR_TYPE_EVENT_DATA_INSTANCE_LOSS_PENDING:
				Gdx.app.log(TAG, "OpenXR instance loss pending, exiting");
				exit();
				return;
			case XR_TYPE_EVENT_DATA_INTERACTION_PROFILE_CHANGED:
				controllers.logInteractionProfiles();
				break;
			case XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED:
				onStateChanged(XrEventDataSessionStateChanged.nstate(eventBuffer.address()));
				break;
			default:
				break;
			}
		}
	}

	private void onStateChanged (int newState) {
		state = toState(newState);
		Gdx.app.log(TAG, "Session state: " + state);
		switch (newState) {
		case XR_SESSION_STATE_READY:
			try (MemoryStack stack = stackPush()) {
				XrSessionBeginInfo beginInfo = XrSessionBeginInfo.calloc(stack).type$Default().primaryViewConfigurationType(VIEW_CONFIG);
				check(xrBeginSession(session, beginInfo), "xrBeginSession");
			}
			sessionRunning = true;
			break;
		case XR_SESSION_STATE_STOPPING:
			sessionRunning = false;
			check(xrEndSession(session), "xrEndSession");
			break;
		case XR_SESSION_STATE_EXITING:
		case XR_SESSION_STATE_LOSS_PENDING:
			sessionRunning = false;
			exit();
			break;
		default:
			break;
		}
	}

	private void exit () {
		if (exitRequested) return;
		exitRequested = true;
		Gdx.app.exit();
	}

	private static XrSessionState toState (int state) {
		switch (state) {
		case XR_SESSION_STATE_IDLE:
			return XrSessionState.IDLE;
		case XR_SESSION_STATE_READY:
			return XrSessionState.READY;
		case XR_SESSION_STATE_SYNCHRONIZED:
			return XrSessionState.SYNCHRONIZED;
		case XR_SESSION_STATE_VISIBLE:
			return XrSessionState.VISIBLE;
		case XR_SESSION_STATE_FOCUSED:
			return XrSessionState.FOCUSED;
		case XR_SESSION_STATE_STOPPING:
			return XrSessionState.STOPPING;
		case XR_SESSION_STATE_LOSS_PENDING:
			return XrSessionState.LOSS_PENDING;
		case XR_SESSION_STATE_EXITING:
			return XrSessionState.EXITING;
		default:
			return XrSessionState.UNKNOWN;
		}
	}

	/** @return {@code true} if the session has been begun and frames must be submitted */
	boolean isSessionRunning () {
		return sessionRunning && !exitRequested;
	}

	/**
	 * Runs one OpenXR frame: wait, begin, locate, {@code listener.render()}, render both eyes,
	 * optionally mirror one eye into the window, end. Does not allocate.
	 *
	 * @param listener     the application
	 * @param windowWidth  mirror window back buffer width
	 * @param windowHeight mirror window back buffer height
	 */
	void frame (XrApplicationListener listener, int windowWidth, int windowHeight) {
		check(xrWaitFrame(session, frameWaitInfo, frameState), "xrWaitFrame");
		check(xrBeginFrame(session, frameBeginInfo), "xrBeginFrame");
		long time = frameState.predictedDisplayTime();
		predictedDisplayTime = time;
		long period = frameState.predictedDisplayPeriod();
		if (period > 0) refreshRate = 1e9f / period;

		// head pose
		XrPoses.locate(viewSpace, appSpace, time, headLocation, input.head);

		// controllers
		controllers.update(time, appSpace, state == XrSessionState.FOCUSED);
		if (handTracking != null) handTracking.update(time, appSpace, state == XrSessionState.FOCUSED, input.hands);

		// eye views
		viewLocateInfo.displayTime(time);
		check(xrLocateViews(session, viewLocateInfo, viewState, viewCountOut, views), "xrLocateViews");
		boolean viewsValid = (viewState.viewStateFlags() & XR_VIEW_STATE_ORIENTATION_VALID_BIT) != 0;

		listener.render();

		int layerCount = 0;
		boolean passthroughOn = passthrough != null && passthrough.isEnabled();
		if (frameState.shouldRender() && viewsValid) {
			for (int eye = 0; eye < EYES; eye++) renderEye(listener, eye, windowWidth, windowHeight);
			// with passthrough: camera layer first, the eye images blended on top by their alpha
			XrCompositionLayerPassthroughFB cameraLayer = passthroughOn ? passthrough.getCompositionLayer() : null;
			if (cameraLayer != null) layers.put(layerCount++, cameraLayer.address());
			projectionLayer.layerFlags(passthroughOn ? XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT : 0);
			layers.put(layerCount++, projectionLayer.address());
		}

		frameEndInfo.displayTime(time).layerCount(layerCount).environmentBlendMode(
			passthroughOn && passthrough.usesBlendMode() ? XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND : XR_ENVIRONMENT_BLEND_MODE_OPAQUE);
		check(xrEndFrame(session, frameEndInfo), "xrEndFrame");
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
		GL11.glViewport(0, 0, windowWidth, windowHeight);
	}

	private void renderEye (XrApplicationListener listener, int eye, int windowWidth, int windowHeight) {
		XrSwapchain swapchain = swapchains[eye];
		check(xrAcquireSwapchainImage(swapchain, acquireInfo, imageIndex), "xrAcquireSwapchainImage");
		check(xrWaitSwapchainImage(swapchain, waitInfo), "xrWaitSwapchainImage");
		int fbo = framebuffers[eye][imageIndex.get(0)];

		long viewAddress = views.address() + (long)eye * XrView.SIZEOF;
		long projectionViewAddress = projectionViews.address() + (long)eye * XrCompositionLayerProjectionView.SIZEOF;
		memCopy(viewAddress + XrView.POSE, projectionViewAddress + XrCompositionLayerProjectionView.POSE, XrPosef.SIZEOF);
		memCopy(viewAddress + XrView.FOV, projectionViewAddress + XrCompositionLayerProjectionView.FOV, XrFovf.SIZEOF);
		XrPoses.read(viewAddress + XrView.POSE, eyePose);
		readFov(viewAddress + XrView.FOV, eyeFov);

		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
		GL11.glViewport(0, 0, eyeWidth[eye], eyeHeight[eye]);
		XrEyeCamera camera = eyeCameras[eye];
		camera.near = config.near;
		camera.far = config.far;
		camera.setFromView(eyePose, eyeFov);
		listener.renderEye(camera, eye);

		if (eye == config.mirrorEye) mirror(fbo, eye, windowWidth, windowHeight);

		check(xrReleaseSwapchainImage(swapchain, releaseInfo), "xrReleaseSwapchainImage");
	}

	/** Blits the eye image, aspect-fit, into the window's default framebuffer (before the image is released). */
	private void mirror (int fbo, int eye, int windowWidth, int windowHeight) {
		if (windowWidth <= 0 || windowHeight <= 0) return;
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, 0);
		GL11.glViewport(0, 0, windowWidth, windowHeight);
		GL11.glClearColor(0f, 0f, 0f, 1f);
		GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
		float scale = Math.min(windowWidth / (float)eyeWidth[eye], windowHeight / (float)eyeHeight[eye]);
		int w = (int)(eyeWidth[eye] * scale), h = (int)(eyeHeight[eye] * scale);
		int x = (windowWidth - w) / 2, y = (windowHeight - h) / 2;
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
		GL30.glBlitFramebuffer(0, 0, eyeWidth[eye], eyeHeight[eye], x, y, x + w, y + h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
	}

	private static void readFov (long fovAddress, XrFov out) {
		out.set(memGetFloat(fovAddress + XrFovf.ANGLELEFT), memGetFloat(fovAddress + XrFovf.ANGLERIGHT),
			memGetFloat(fovAddress + XrFovf.ANGLEUP), memGetFloat(fovAddress + XrFovf.ANGLEDOWN));
	}

	/** Destroys all GL and OpenXR resources in reverse creation order. Safe after a partial {@link #init()}. */
	void dispose () {
		for (int eye = 0; eye < EYES; eye++) {
			if (framebuffers[eye] != null) {
				for (int fbo : framebuffers[eye]) GL30.glDeleteFramebuffers(fbo);
				framebuffers[eye] = null;
			}
			if (depthBuffers[eye] != 0) {
				GL30.glDeleteRenderbuffers(depthBuffers[eye]);
				depthBuffers[eye] = 0;
			}
			if (swapchains[eye] != null) {
				xrDestroySwapchain(swapchains[eye]);
				swapchains[eye] = null;
			}
		}
		input.actions = null;
		if (passthrough != null) passthrough.dispose();
		passthrough = null;
		if (handTracking != null) handTracking.dispose();
		handTracking = null;
		if (controllers != null) controllers.dispose();
		controllers = null;
		if (viewSpace != null) xrDestroySpace(viewSpace);
		if (appSpace != null) xrDestroySpace(appSpace);
		viewSpace = appSpace = null;
		if (session != null) xrDestroySession(session);
		session = null;
		if (instance != null) xrDestroyInstance(instance);
		instance = null;
		XrResults.instance = null;

		if (eventBuffer != null) {
			eventBuffer.free();
			frameWaitInfo.free();
			frameState.free();
			frameBeginInfo.free();
			frameEndInfo.free();
			viewLocateInfo.free();
			viewState.free();
			views.free();
			headLocation.free();
			projectionViews.free();
			projectionLayer.free();
			acquireInfo.free();
			waitInfo.free();
			releaseInfo.free();
			eventBuffer = null;
		}
	}

	// --- XrSession ---

	@Override
	public XrSessionState getState () {
		return state;
	}

	@Override
	public boolean isRunning () {
		return isSessionRunning();
	}

	@Override
	public boolean isFocused () {
		return state == XrSessionState.FOCUSED;
	}

	@Override
	public int getEyeCount () {
		return EYES;
	}

	/** @return the OpenXR runtime name, e.g. "SteamVR/OpenXR" or "Oculus" */
	String getRuntimeName () {
		return runtimeName;
	}

	@Override
	public int getEyeWidth () {
		return eyeWidth[0];
	}

	@Override
	public int getEyeHeight () {
		return eyeHeight[0];
	}

	@Override
	public float getDisplayRefreshRate () {
		return refreshRate;
	}

	@Override
	public long getPredictedDisplayTime () {
		return predictedDisplayTime;
	}

	@Override
	public void requestExit () {
		if (session != null && sessionRunning) {
			check(xrRequestExitSession(session), "xrRequestExitSession");
		} else {
			exit();
		}
	}

	/** @return {@code true} if passthrough was requested in the configuration and the runtime offers it */
	@Override
	public boolean isPassthroughSupported () {
		return passthrough != null;
	}

	@Override
	public boolean isPassthroughEnabled () {
		return passthrough != null && passthrough.isEnabled();
	}

	@Override
	public void setPassthroughEnabled (boolean enabled) {
		if (passthrough != null) passthrough.setEnabled(enabled);
	}
}

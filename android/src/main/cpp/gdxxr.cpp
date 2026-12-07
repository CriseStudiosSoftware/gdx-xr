// gdx-xr Android native layer: a thin JNI wrapper around the Khronos OpenXR loader.
//
// All OpenXR state lives in one static struct. Every function is called from the single render
// thread that owns the EGL context. Per-frame data is exchanged through a direct ByteBuffer that
// Java allocates once (layout: see XrNative.java), so the frame loop creates no Java objects.
//
// Errors: every XrResult is checked; failures throw com.badlogic.gdx.utils.GdxRuntimeException
// with the result name and the function returns immediately.

#include <jni.h>
#include <android/log.h>
#include <EGL/egl.h>
#include <GLES3/gl3.h>

#define XR_USE_PLATFORM_ANDROID
#define XR_USE_GRAPHICS_API_OPENGL_ES
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>

#include <cstdio>
#include <cstring>
#include <vector>

#define TAG "gdx-xr"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

constexpr int EYES = 2;
constexpr XrViewConfigurationType VIEW_CONFIG = XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;
constexpr int64_t FORMAT_SRGB8_ALPHA8 = 0x8C43;
constexpr int64_t FORMAT_RGBA8 = 0x8058;

// Shared buffer layout (byte offsets, native byte order). Must match XrNative.java.
constexpr int OFF_DISPLAY_TIME = 0;      // int64 predicted display time
constexpr int OFF_DISPLAY_PERIOD = 8;    // int64 predicted display period
constexpr int OFF_SHOULD_RENDER = 16;    // int32 0/1
constexpr int OFF_VIEWS_VALID = 20;      // int32 0/1
constexpr int OFF_HEAD_FLAGS = 24;       // int32 bit0 orientation valid, bit1 position valid
constexpr int OFF_HEAD_POSE = 28;        // 7 floats: px py pz qx qy qz qw
constexpr int OFF_EYES = 56;             // per eye: 7 floats pose + 4 floats fov (l r u d)
constexpr int EYE_STRIDE = 44;
constexpr int OFF_EYE_WIDTH = 144;       // int32
constexpr int OFF_EYE_HEIGHT = 148;      // int32
constexpr int OFF_FORMAT = 152;          // int32 swapchain GL format
constexpr int OFF_SPACE = 156;           // int32 space actually used: 0 = STAGE, 1 = LOCAL, 2 = LOCAL_FLOOR
constexpr int OFF_REFRESH_RATE = 160;    // float display refresh rate after nInit (0 = unknown)
constexpr int OFF_FOVEATION = 164;       // int32 foveation level applied (0 = none / unsupported)
constexpr int OFF_MULTIVIEW = 168;       // int32 1 if single-pass multiview rendering is active
// Controllers, per hand (left, right):
//   +0 int32 flags: bit0 active, bit1/2 grip orientation/position valid, bit3/4 aim orientation/position valid
//   +4 int32 buttons: bit i = BUTTON_* below
//   +8 float trigger, +12 float squeeze, +16/+20 float thumbstick x/y
//   +24 grip pose (7 floats), +52 aim pose (7 floats)
constexpr int OFF_HANDS = 192;
constexpr int HAND_STRIDE = 80;
// Hand tracking, per hand (left, right): +0 int32 tracked, then 26 joints of JOINT_STRIDE bytes:
//   7 floats pose, float radius, int32 flags (bit0 orientation valid, bit1 position valid)
constexpr int OFF_JOINTS = 384;
constexpr int JOINT_STRIDE = 36;
constexpr int JOINTS_HAND_STRIDE = 4 + XR_HAND_JOINT_COUNT_EXT * JOINT_STRIDE;
constexpr int BUFFER_SIZE = 2304;

constexpr int HANDS = 2;
// Button bits; the order matches com.crisestudios.gdx.xr.XrButton (A, B, X, Y, MENU, THUMBSTICK).
enum Button { BUTTON_A, BUTTON_B, BUTTON_X, BUTTON_Y, BUTTON_MENU, BUTTON_THUMBSTICK, BUTTON_COUNT };

// Return codes of nPollEvent. Must match XrNative.java.
// Reference space ids. Must match XrNative.java.
constexpr int SPACE_STAGE = 0;
constexpr int SPACE_LOCAL = 1;
constexpr int SPACE_LOCAL_FLOOR = 2;

constexpr int EVENT_NONE = 0;
constexpr int EVENT_INSTANCE_LOSS = 1;
constexpr int EVENT_INTERACTION_PROFILE = 2;
constexpr int EVENT_STATE_BASE = 100;

struct State {
	JavaVM *vm = nullptr;
	jobject activity = nullptr; // global ref
	XrInstance instance = XR_NULL_HANDLE;
	XrSystemId systemId = XR_NULL_SYSTEM_ID;
	XrSession session = XR_NULL_HANDLE;
	XrSpace appSpace = XR_NULL_HANDLE;
	XrSpace viewSpace = XR_NULL_HANDLE;
	XrSwapchain swapchains[EYES] = {XR_NULL_HANDLE, XR_NULL_HANDLE};
	std::vector<XrSwapchainImageOpenGLESKHR> images[EYES];
	int32_t width[EYES] = {0, 0};
	int32_t height[EYES] = {0, 0};
	uint8_t *buffer = nullptr;
	bool sessionRunning = false;
	bool localFloorEnabled = false;
	bool focused = false;
	bool refreshRateEnabled = false;
	bool foveationEnabled = false;
	XrFoveationProfileFB foveationProfile = XR_NULL_HANDLE;

	// multiview (GL_OVR_multiview2): one 2-layer swapchain (index 0) rendered in a single pass
	bool multiview = false;
	GLuint multiviewDepth = 0;
	std::vector<GLuint> multiviewFbos;

	// hand tracking (XR_EXT_hand_tracking)
	bool handTrackingEnabled = false;
	XrHandTrackerEXT handTrackers[2] = {XR_NULL_HANDLE, XR_NULL_HANDLE};
	PFN_xrLocateHandJointsEXT locateHandJoints = nullptr;
	XrHandJointLocationEXT jointLocations[XR_HAND_JOINT_COUNT_EXT];

	// passthrough (XR_FB_passthrough)
	bool passthroughExtension = false;
	XrPassthroughFB passthrough = XR_NULL_HANDLE;
	XrPassthroughLayerFB passthroughLayer = XR_NULL_HANDLE;
	bool passthroughOn = false;
	XrCompositionLayerPassthroughFB passthroughComposition{XR_TYPE_COMPOSITION_LAYER_PASSTHROUGH_FB};

	// input
	XrPath handPaths[HANDS] = {XR_NULL_PATH, XR_NULL_PATH};
	XrActionSet actionSet = XR_NULL_HANDLE;
	XrAction gripPose = XR_NULL_HANDLE, aimPose = XR_NULL_HANDLE, trigger = XR_NULL_HANDLE, squeeze = XR_NULL_HANDLE,
		thumbstick = XR_NULL_HANDLE, haptic = XR_NULL_HANDLE;
	XrAction buttons[BUTTON_COUNT] = {};
	XrSpace gripSpaces[HANDS] = {XR_NULL_HANDLE, XR_NULL_HANDLE};
	XrSpace aimSpaces[HANDS] = {XR_NULL_HANDLE, XR_NULL_HANDLE};

	XrFrameState frameState{XR_TYPE_FRAME_STATE};
	XrView views[EYES] = {{XR_TYPE_VIEW}, {XR_TYPE_VIEW}};
	XrCompositionLayerProjectionView projectionViews[EYES] = {
		{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}, {XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}};
	XrCompositionLayerProjection layer{XR_TYPE_COMPOSITION_LAYER_PROJECTION};
	XrEventDataBuffer event{XR_TYPE_EVENT_DATA_BUFFER};
};

State s;

// --- error handling ---

const char *resultName (XrResult result) {
	static char name[XR_MAX_RESULT_STRING_SIZE];
	if (s.instance != XR_NULL_HANDLE && xrResultToString(s.instance, result, name) == XR_SUCCESS) return name;
	snprintf(name, sizeof(name), "XrResult(%d)", result);
	return name;
}

void throwException (JNIEnv *env, const char *message) {
	LOGE("%s", message);
	if (env->ExceptionCheck()) return;
	jclass cls = env->FindClass("com/badlogic/gdx/utils/GdxRuntimeException");
	if (cls == nullptr) return; // FindClass threw NoClassDefFoundError
	env->ThrowNew(cls, message);
}

/** @return true if the call succeeded; otherwise throws and returns false */
bool check (JNIEnv *env, XrResult result, const char *call) {
	if (XR_SUCCEEDED(result)) return true;
	char message[256];
	snprintf(message, sizeof(message), "%s failed: %s", call, resultName(result));
	throwException(env, message);
	return false;
}

#define CHECK(call, name) \
	do { \
		if (!check(env, (call), name)) return; \
	} while (0)
#define CHECK_RET(call, name, ret) \
	do { \
		if (!check(env, (call), name)) return ret; \
	} while (0)

template <typename T>
bool getProc (JNIEnv *env, const char *name, T *out) {
	XrResult result = xrGetInstanceProcAddr(s.instance, name, reinterpret_cast<PFN_xrVoidFunction *>(out));
	return check(env, result, name);
}

// --- buffer helpers ---

template <typename T>
void put (int offset, T value) {
	memcpy(s.buffer + offset, &value, sizeof(T));
}

void putPose (int offset, const XrPosef &pose) {
	const float values[7] = {pose.position.x, pose.position.y, pose.position.z, pose.orientation.x,
		pose.orientation.y, pose.orientation.z, pose.orientation.w};
	memcpy(s.buffer + offset, values, sizeof(values));
}

// --- init steps ---

bool initLoader (JNIEnv *env) {
	PFN_xrInitializeLoaderKHR initializeLoader = nullptr;
	XrResult result = xrGetInstanceProcAddr(XR_NULL_HANDLE, "xrInitializeLoaderKHR",
		reinterpret_cast<PFN_xrVoidFunction *>(&initializeLoader));
	if (!check(env, result, "xrGetInstanceProcAddr(xrInitializeLoaderKHR)")) return false;
	XrLoaderInitInfoAndroidKHR info{XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR};
	info.applicationVM = s.vm;
	info.applicationContext = s.activity;
	return check(env, initializeLoader(reinterpret_cast<XrLoaderInitInfoBaseHeaderKHR *>(&info)), "xrInitializeLoaderKHR");
}

bool createInstance (JNIEnv *env, const char *appName, int wantedSpace, bool wantRefreshRate, bool wantFoveation,
	bool wantHandTracking, bool wantPassthrough) {
	uint32_t count = 0;
	if (!check(env, xrEnumerateInstanceExtensionProperties(nullptr, 0, &count, nullptr), "xrEnumerateInstanceExtensionProperties"))
		return false;
	std::vector<XrExtensionProperties> properties(count, {XR_TYPE_EXTENSION_PROPERTIES});
	if (!check(env, xrEnumerateInstanceExtensionProperties(nullptr, count, &count, properties.data()),
		"xrEnumerateInstanceExtensionProperties"))
		return false;
	bool hasGles = false, hasAndroid = false, hasLocalFloor = false, hasRefreshRate = false, hasHands = false,
		hasPassthrough = false;
	int foveationExtensions = 0;
	for (const XrExtensionProperties &p : properties) {
		if (strcmp(p.extensionName, XR_EXT_HAND_TRACKING_EXTENSION_NAME) == 0) hasHands = true;
		if (strcmp(p.extensionName, XR_FB_PASSTHROUGH_EXTENSION_NAME) == 0) hasPassthrough = true;
		if (strcmp(p.extensionName, XR_FB_DISPLAY_REFRESH_RATE_EXTENSION_NAME) == 0) hasRefreshRate = true;
		if (strcmp(p.extensionName, XR_FB_SWAPCHAIN_UPDATE_STATE_EXTENSION_NAME) == 0
			|| strcmp(p.extensionName, XR_FB_FOVEATION_EXTENSION_NAME) == 0
			|| strcmp(p.extensionName, XR_FB_FOVEATION_CONFIGURATION_EXTENSION_NAME) == 0)
			foveationExtensions++;
		if (strcmp(p.extensionName, XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME) == 0) hasGles = true;
		if (strcmp(p.extensionName, XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME) == 0) hasAndroid = true;
		if (strcmp(p.extensionName, XR_EXT_LOCAL_FLOOR_EXTENSION_NAME) == 0) hasLocalFloor = true;
	}
	if (!hasGles || !hasAndroid) {
		throwException(env, "The OpenXR runtime lacks " XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME " or "
			XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME);
		return false;
	}
	s.localFloorEnabled = hasLocalFloor && wantedSpace == SPACE_LOCAL_FLOOR;
	s.refreshRateEnabled = hasRefreshRate && wantRefreshRate;
	s.foveationEnabled = foveationExtensions == 3 && wantFoveation;
	if (wantFoveation && !s.foveationEnabled) LOGI("Foveated rendering not supported by the runtime");
	s.handTrackingEnabled = hasHands && wantHandTracking;
	if (wantHandTracking && !hasHands) LOGI("Hand tracking not supported by the runtime");
	s.passthroughExtension = hasPassthrough && wantPassthrough;
	if (wantPassthrough && !hasPassthrough) LOGI("Passthrough not supported by the runtime");
	std::vector<const char *> extensions = {XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME, XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME};
	if (s.localFloorEnabled) extensions.push_back(XR_EXT_LOCAL_FLOOR_EXTENSION_NAME);
	if (s.refreshRateEnabled) extensions.push_back(XR_FB_DISPLAY_REFRESH_RATE_EXTENSION_NAME);
	if (s.handTrackingEnabled) extensions.push_back(XR_EXT_HAND_TRACKING_EXTENSION_NAME);
	if (s.passthroughExtension) extensions.push_back(XR_FB_PASSTHROUGH_EXTENSION_NAME);
	if (s.foveationEnabled) {
		extensions.push_back(XR_FB_SWAPCHAIN_UPDATE_STATE_EXTENSION_NAME);
		extensions.push_back(XR_FB_FOVEATION_EXTENSION_NAME);
		extensions.push_back(XR_FB_FOVEATION_CONFIGURATION_EXTENSION_NAME);
	}

	XrInstanceCreateInfoAndroidKHR android{XR_TYPE_INSTANCE_CREATE_INFO_ANDROID_KHR};
	android.applicationVM = s.vm;
	android.applicationActivity = s.activity;

	XrInstanceCreateInfo createInfo{XR_TYPE_INSTANCE_CREATE_INFO};
	createInfo.next = &android;
	strncpy(createInfo.applicationInfo.applicationName, appName, XR_MAX_APPLICATION_NAME_SIZE - 1);
	createInfo.applicationInfo.applicationVersion = 1;
	strncpy(createInfo.applicationInfo.engineName, "gdx-xr", XR_MAX_ENGINE_NAME_SIZE - 1);
	createInfo.applicationInfo.engineVersion = 1;
	createInfo.applicationInfo.apiVersion = XR_API_VERSION_1_0;
	createInfo.enabledExtensionCount = (uint32_t)extensions.size();
	createInfo.enabledExtensionNames = extensions.data();
	if (!check(env, xrCreateInstance(&createInfo, &s.instance), "xrCreateInstance")) return false;

	XrInstanceProperties instanceProperties{XR_TYPE_INSTANCE_PROPERTIES};
	if (!check(env, xrGetInstanceProperties(s.instance, &instanceProperties), "xrGetInstanceProperties")) return false;
	XrVersion v = instanceProperties.runtimeVersion;
	LOGI("OpenXR runtime: %s %d.%d.%d", instanceProperties.runtimeName, XR_VERSION_MAJOR(v), XR_VERSION_MINOR(v),
		XR_VERSION_PATCH(v));
	return true;
}

bool createSystem (JNIEnv *env) {
	XrSystemGetInfo getInfo{XR_TYPE_SYSTEM_GET_INFO};
	getInfo.formFactor = XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY;
	if (!check(env, xrGetSystem(s.instance, &getInfo, &s.systemId), "xrGetSystem")) return false;

	XrSystemProperties properties{XR_TYPE_SYSTEM_PROPERTIES};
	if (!check(env, xrGetSystemProperties(s.instance, s.systemId, &properties), "xrGetSystemProperties")) return false;

	uint32_t count = 0;
	if (!check(env, xrEnumerateViewConfigurationViews(s.instance, s.systemId, VIEW_CONFIG, 0, &count, nullptr),
		"xrEnumerateViewConfigurationViews"))
		return false;
	if (count != EYES) {
		throwException(env, "Expected 2 stereo views");
		return false;
	}
	XrViewConfigurationView configViews[EYES] = {{XR_TYPE_VIEW_CONFIGURATION_VIEW}, {XR_TYPE_VIEW_CONFIGURATION_VIEW}};
	if (!check(env, xrEnumerateViewConfigurationViews(s.instance, s.systemId, VIEW_CONFIG, EYES, &count, configViews),
		"xrEnumerateViewConfigurationViews"))
		return false;
	for (int eye = 0; eye < EYES; eye++) {
		s.width[eye] = (int32_t)configViews[eye].recommendedImageRectWidth;
		s.height[eye] = (int32_t)configViews[eye].recommendedImageRectHeight;
	}
	LOGI("System: %s, eye resolution %dx%d", properties.systemName, s.width[0], s.height[0]);

	// Required before xrCreateSession.
	PFN_xrGetOpenGLESGraphicsRequirementsKHR getRequirements = nullptr;
	if (!getProc(env, "xrGetOpenGLESGraphicsRequirementsKHR", &getRequirements)) return false;
	XrGraphicsRequirementsOpenGLESKHR requirements{XR_TYPE_GRAPHICS_REQUIREMENTS_OPENGL_ES_KHR};
	if (!check(env, getRequirements(s.instance, s.systemId, &requirements), "xrGetOpenGLESGraphicsRequirementsKHR")) return false;

	GLint major = 0, minor = 0;
	glGetIntegerv(GL_MAJOR_VERSION, &major);
	glGetIntegerv(GL_MINOR_VERSION, &minor);
	XrVersion version = XR_MAKE_VERSION(major, minor, 0);
	XrVersion min = requirements.minApiVersionSupported;
	if (version < min) {
		char message[128];
		snprintf(message, sizeof(message), "OpenGL ES %d.%d is too old for the OpenXR runtime, it requires %d.%d", major, minor,
			XR_VERSION_MAJOR(min), XR_VERSION_MINOR(min));
		throwException(env, message);
		return false;
	}
	return true;
}

bool createSession (JNIEnv *env, jlong display, jlong config, jlong context) {
	XrGraphicsBindingOpenGLESAndroidKHR binding{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};
	binding.display = reinterpret_cast<EGLDisplay>(display);
	binding.config = reinterpret_cast<EGLConfig>(config);
	binding.context = reinterpret_cast<EGLContext>(context);
	XrSessionCreateInfo createInfo{XR_TYPE_SESSION_CREATE_INFO};
	createInfo.next = &binding;
	createInfo.systemId = s.systemId;
	return check(env, xrCreateSession(s.instance, &createInfo, &s.session), "xrCreateSession");
}

bool createReferenceSpace (JNIEnv *env, XrReferenceSpaceType type, XrSpace *out) {
	XrReferenceSpaceCreateInfo createInfo{XR_TYPE_REFERENCE_SPACE_CREATE_INFO};
	createInfo.referenceSpaceType = type;
	createInfo.poseInReferenceSpace.orientation.w = 1.f;
	return check(env, xrCreateReferenceSpace(s.session, &createInfo, out), "xrCreateReferenceSpace");
}

bool createSpaces (JNIEnv *env, int wanted) {
	uint32_t count = 0;
	if (!check(env, xrEnumerateReferenceSpaces(s.session, 0, &count, nullptr), "xrEnumerateReferenceSpaces")) return false;
	std::vector<XrReferenceSpaceType> types(count);
	if (!check(env, xrEnumerateReferenceSpaces(s.session, count, &count, types.data()), "xrEnumerateReferenceSpaces"))
		return false;
	bool hasStage = false, hasLocalFloor = false;
	for (XrReferenceSpaceType type : types) {
		if (type == XR_REFERENCE_SPACE_TYPE_STAGE) hasStage = true;
		if (type == XR_REFERENCE_SPACE_TYPE_LOCAL_FLOOR_EXT) hasLocalFloor = s.localFloorEnabled;
	}
	// LOCAL_FLOOR -> STAGE -> LOCAL, STAGE -> LOCAL
	int used;
	XrReferenceSpaceType type;
	if (wanted == SPACE_LOCAL_FLOOR && hasLocalFloor) {
		used = SPACE_LOCAL_FLOOR;
		type = XR_REFERENCE_SPACE_TYPE_LOCAL_FLOOR_EXT;
	} else if (wanted != SPACE_LOCAL && hasStage) {
		used = SPACE_STAGE;
		type = XR_REFERENCE_SPACE_TYPE_STAGE;
	} else {
		used = SPACE_LOCAL;
		type = XR_REFERENCE_SPACE_TYPE_LOCAL;
	}
	if (!createReferenceSpace(env, type, &s.appSpace)) return false;
	if (!createReferenceSpace(env, XR_REFERENCE_SPACE_TYPE_VIEW, &s.viewSpace)) return false;
	static const char *names[] = {"STAGE", "LOCAL", "LOCAL_FLOOR"};
	if (used == wanted) LOGI("Reference space: %s", names[used]);
	else LOGI("Reference space: %s (%s not available)", names[used], names[wanted]);
	put<int32_t>(OFF_SPACE, used);
	return true;
}

bool createSwapchains (JNIEnv *env) {
	uint32_t count = 0;
	if (!check(env, xrEnumerateSwapchainFormats(s.session, 0, &count, nullptr), "xrEnumerateSwapchainFormats")) return false;
	std::vector<int64_t> formats(count);
	if (!check(env, xrEnumerateSwapchainFormats(s.session, count, &count, formats.data()), "xrEnumerateSwapchainFormats"))
		return false;
	if (count == 0) {
		throwException(env, "OpenXR runtime offers no swapchain formats");
		return false;
	}
	// sRGB: libGDX writes gamma-space colors; stored unchanged, the compositor reads them as sRGB.
	int64_t format = formats[0];
	bool found = false;
	for (int64_t f : formats) {
		if (f == FORMAT_SRGB8_ALPHA8) found = true;
	}
	if (found) {
		format = FORMAT_SRGB8_ALPHA8;
	} else {
		for (int64_t f : formats) {
			if (f == FORMAT_RGBA8) format = FORMAT_RGBA8;
		}
	}
	LOGI("Swapchain format: %s", format == FORMAT_SRGB8_ALPHA8 ? "GL_SRGB8_ALPHA8"
		: format == FORMAT_RGBA8 ? "GL_RGBA8" : "other");
	put<int32_t>(OFF_FORMAT, (int32_t)format);

	// multiview: a single swapchain with one array layer per eye; otherwise one swapchain per eye
	const int swapchainCount = s.multiview ? 1 : EYES;
	for (int eye = 0; eye < swapchainCount; eye++) {
		XrSwapchainCreateInfo createInfo{XR_TYPE_SWAPCHAIN_CREATE_INFO};
		createInfo.usageFlags = XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT | XR_SWAPCHAIN_USAGE_SAMPLED_BIT;
		createInfo.format = format;
		createInfo.sampleCount = 1;
		createInfo.width = (uint32_t)s.width[eye];
		createInfo.height = (uint32_t)s.height[eye];
		createInfo.faceCount = 1;
		createInfo.arraySize = s.multiview ? EYES : 1;
		createInfo.mipCount = 1;
		if (!check(env, xrCreateSwapchain(s.session, &createInfo, &s.swapchains[eye]), "xrCreateSwapchain")) return false;

		uint32_t imageCount = 0;
		if (!check(env, xrEnumerateSwapchainImages(s.swapchains[eye], 0, &imageCount, nullptr), "xrEnumerateSwapchainImages"))
			return false;
		s.images[eye].assign(imageCount, {XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR});
		if (!check(env, xrEnumerateSwapchainImages(s.swapchains[eye], imageCount, &imageCount,
			reinterpret_cast<XrSwapchainImageBaseHeader *>(s.images[eye].data())), "xrEnumerateSwapchainImages"))
			return false;

	}
	for (int eye = 0; eye < EYES; eye++) {
		XrCompositionLayerProjectionView &view = s.projectionViews[eye];
		view.subImage.swapchain = s.swapchains[s.multiview ? 0 : eye];
		view.subImage.imageArrayIndex = s.multiview ? (uint32_t)eye : 0;
		view.subImage.imageRect.offset = {0, 0};
		view.subImage.imageRect.extent = {s.width[eye], s.height[eye]};
	}
	put<int32_t>(OFF_EYE_WIDTH, s.width[0]);
	put<int32_t>(OFF_EYE_HEIGHT, s.height[0]);

	s.layer.space = s.appSpace;
	s.layer.viewCount = EYES;
	s.layer.views = s.projectionViews;
	return true;
}

// --- multiview (GL_OVR_multiview2) ---

typedef void (*PFN_glFramebufferTextureMultiviewOVR) (GLenum target, GLenum attachment, GLuint texture, GLint level,
	GLint baseViewIndex, GLsizei numViews);
PFN_glFramebufferTextureMultiviewOVR glFramebufferTextureMultiviewOVR = nullptr;

/** @return whether the current GL context supports GL_OVR_multiview2 (and the entry point resolves) */
bool multiviewSupported () {
	const char *extensions = reinterpret_cast<const char *>(glGetString(GL_EXTENSIONS));
	if (extensions == nullptr || strstr(extensions, "GL_OVR_multiview2") == nullptr) return false;
	glFramebufferTextureMultiviewOVR =
		reinterpret_cast<PFN_glFramebufferTextureMultiviewOVR>(eglGetProcAddress("glFramebufferTextureMultiviewOVR"));
	return glFramebufferTextureMultiviewOVR != nullptr;
}

void destroyMultiviewFramebuffers () {
	if (!s.multiviewFbos.empty()) glDeleteFramebuffers((GLsizei)s.multiviewFbos.size(), s.multiviewFbos.data());
	s.multiviewFbos.clear();
	if (s.multiviewDepth != 0) glDeleteTextures(1, &s.multiviewDepth);
	s.multiviewDepth = 0;
}

/**
 * One framebuffer per swapchain image: both array layers of the color image plus a shared 2-layer
 * depth/stencil array, attached as multiview. @return false if a framebuffer is incomplete
 */
bool createMultiviewFramebuffers () {
	glGenTextures(1, &s.multiviewDepth);
	glBindTexture(GL_TEXTURE_2D_ARRAY, s.multiviewDepth);
	glTexStorage3D(GL_TEXTURE_2D_ARRAY, 1, GL_DEPTH24_STENCIL8, s.width[0], s.height[0], EYES);
	glBindTexture(GL_TEXTURE_2D_ARRAY, 0);
	s.multiviewFbos.assign(s.images[0].size(), 0);
	glGenFramebuffers((GLsizei)s.multiviewFbos.size(), s.multiviewFbos.data());
	bool complete = true;
	for (size_t i = 0; i < s.multiviewFbos.size() && complete; i++) {
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, s.multiviewFbos[i]);
		glFramebufferTextureMultiviewOVR(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, s.images[0][i].image, 0, 0, EYES);
		glFramebufferTextureMultiviewOVR(GL_DRAW_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, s.multiviewDepth, 0, 0, EYES);
		GLenum status = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER);
		if (status != GL_FRAMEBUFFER_COMPLETE) {
			LOGE("Multiview framebuffer incomplete: 0x%x", status);
			complete = false;
		}
	}
	glBindFramebuffer(GL_FRAMEBUFFER, 0);
	if (!complete) destroyMultiviewFramebuffers();
	return complete;
}

/** Creates the swapchains, in multiview mode with framebuffers; falls back to per-eye swapchains if that fails. */
bool createSwapchainsAndFramebuffers (JNIEnv *env, bool wantMultiview) {
	s.multiview = wantMultiview && multiviewSupported();
	if (wantMultiview && !s.multiview) LOGI("Multiview: GL_OVR_multiview2 not available, rendering each eye separately");
	if (!createSwapchains(env)) return false;
	if (s.multiview && !createMultiviewFramebuffers()) {
		LOGI("Multiview: framebuffer setup failed, rendering each eye separately");
		xrDestroySwapchain(s.swapchains[0]);
		s.swapchains[0] = XR_NULL_HANDLE;
		s.images[0].clear();
		s.multiview = false;
		if (!createSwapchains(env)) return false;
	}
	if (s.multiview) LOGI("Multiview: enabled (single-pass stereo)");
	put<int32_t>(OFF_MULTIVIEW, s.multiview ? 1 : 0);
	return true;
}

// --- display refresh rate (XR_FB_display_refresh_rate) ---

/** Requests the highest supported rate <= {@code requested} (0 = keep the runtime default) and reports the current rate. */
bool applyRefreshRate (JNIEnv *env, float requested) {
	if (!s.refreshRateEnabled) return true;
	PFN_xrEnumerateDisplayRefreshRatesFB enumerate = nullptr;
	PFN_xrGetDisplayRefreshRateFB get = nullptr;
	PFN_xrRequestDisplayRefreshRateFB request = nullptr;
	if (!getProc(env, "xrEnumerateDisplayRefreshRatesFB", &enumerate) || !getProc(env, "xrGetDisplayRefreshRateFB", &get)
		|| !getProc(env, "xrRequestDisplayRefreshRateFB", &request))
		return false;
	uint32_t count = 0;
	if (!check(env, enumerate(s.session, 0, &count, nullptr), "xrEnumerateDisplayRefreshRatesFB")) return false;
	std::vector<float> rates(count);
	if (!check(env, enumerate(s.session, count, &count, rates.data()), "xrEnumerateDisplayRefreshRatesFB")) return false;
	char list[128] = "";
	for (float rate : rates) snprintf(list + strlen(list), sizeof(list) - strlen(list), "%s%.0f", list[0] ? ", " : "", rate);
	LOGI("Display refresh rates: %s Hz", list);

	if (requested > 0.f && count > 0) {
		float best = 0.f, lowest = rates[0];
		for (float rate : rates) {
			if (rate <= requested + 0.5f && rate > best) best = rate;
			if (rate < lowest) lowest = rate;
		}
		if (best == 0.f) best = lowest;
		LOGI("Requesting display refresh rate: %.0f Hz", best);
		if (!check(env, request(s.session, best), "xrRequestDisplayRefreshRateFB")) return false;
	}
	float current = 0.f;
	if (!check(env, get(s.session, &current), "xrGetDisplayRefreshRateFB")) return false;
	LOGI("Display refresh rate: %.0f Hz (a requested change takes effect asynchronously)", current);
	put<float>(OFF_REFRESH_RATE, current);
	return true;
}

// --- foveated rendering (XR_FB_foveation) ---

/** Creates a level-based foveation profile and applies it to both eye swapchains. {@code level} 0 = off. */
bool applyFoveation (JNIEnv *env, int level, bool dynamic) {
	put<int32_t>(OFF_FOVEATION, 0);
	if (!s.foveationEnabled || level <= 0) return true;
	PFN_xrCreateFoveationProfileFB createProfile = nullptr;
	PFN_xrUpdateSwapchainFB updateSwapchain = nullptr;
	if (!getProc(env, "xrCreateFoveationProfileFB", &createProfile) || !getProc(env, "xrUpdateSwapchainFB", &updateSwapchain))
		return false;
	XrFoveationLevelProfileCreateInfoFB levelInfo{XR_TYPE_FOVEATION_LEVEL_PROFILE_CREATE_INFO_FB};
	levelInfo.level = (XrFoveationLevelFB)(level > 3 ? 3 : level);
	levelInfo.verticalOffset = 0.f;
	levelInfo.dynamic = dynamic ? XR_FOVEATION_DYNAMIC_LEVEL_ENABLED_FB : XR_FOVEATION_DYNAMIC_DISABLED_FB;
	XrFoveationProfileCreateInfoFB profileInfo{XR_TYPE_FOVEATION_PROFILE_CREATE_INFO_FB};
	profileInfo.next = &levelInfo;
	if (!check(env, createProfile(s.session, &profileInfo, &s.foveationProfile), "xrCreateFoveationProfileFB")) return false;
	for (int eye = 0; eye < EYES; eye++) {
		if (s.swapchains[eye] == XR_NULL_HANDLE) continue; // multiview: one swapchain
		XrSwapchainStateFoveationFB state{XR_TYPE_SWAPCHAIN_STATE_FOVEATION_FB};
		state.profile = s.foveationProfile;
		if (!check(env, updateSwapchain(s.swapchains[eye], reinterpret_cast<XrSwapchainStateBaseHeaderFB *>(&state)),
			"xrUpdateSwapchainFB"))
			return false;
	}
	static const char *names[] = {"none", "low", "medium", "high"};
	LOGI("Foveated rendering: %s%s", names[levelInfo.level], dynamic ? " (dynamic)" : "");
	put<int32_t>(OFF_FOVEATION, levelInfo.level);
	return true;
}

void destroyFoveation () {
	if (s.foveationProfile == XR_NULL_HANDLE) return;
	PFN_xrDestroyFoveationProfileFB destroyProfile = nullptr;
	if (xrGetInstanceProcAddr(s.instance, "xrDestroyFoveationProfileFB", reinterpret_cast<PFN_xrVoidFunction *>(&destroyProfile))
			== XR_SUCCESS
		&& destroyProfile != nullptr)
		destroyProfile(s.foveationProfile);
	s.foveationProfile = XR_NULL_HANDLE;
}

// --- hand tracking (XR_EXT_hand_tracking) ---

/** Creates one hand tracker per hand. Failures (e.g. missing HAND_TRACKING permission) only disable the feature. */
bool createHandTrackers (JNIEnv *env) {
	if (!s.handTrackingEnabled) return true;
	XrSystemHandTrackingPropertiesEXT handProperties{XR_TYPE_SYSTEM_HAND_TRACKING_PROPERTIES_EXT};
	XrSystemProperties properties{XR_TYPE_SYSTEM_PROPERTIES};
	properties.next = &handProperties;
	if (!check(env, xrGetSystemProperties(s.instance, s.systemId, &properties), "xrGetSystemProperties")) return false;
	PFN_xrCreateHandTrackerEXT createHandTracker = nullptr;
	if (!handProperties.supportsHandTracking || !getProc(env, "xrCreateHandTrackerEXT", &createHandTracker)
		|| !getProc(env, "xrLocateHandJointsEXT", &s.locateHandJoints)) {
		LOGI("Hand tracking not supported by the system");
		s.handTrackingEnabled = false;
		return !env->ExceptionCheck();
	}
	for (int h = 0; h < HANDS; h++) {
		XrHandTrackerCreateInfoEXT createInfo{XR_TYPE_HAND_TRACKER_CREATE_INFO_EXT};
		createInfo.hand = h == 0 ? XR_HAND_LEFT_EXT : XR_HAND_RIGHT_EXT;
		createInfo.handJointSet = XR_HAND_JOINT_SET_DEFAULT_EXT;
		XrResult result = createHandTracker(s.session, &createInfo, &s.handTrackers[h]);
		if (XR_FAILED(result)) {
			LOGE("xrCreateHandTrackerEXT failed: %s (missing com.oculus.permission.HAND_TRACKING?)", resultName(result));
			s.handTrackingEnabled = false;
			return true;
		}
	}
	LOGI("Hand tracking: enabled");
	return true;
}

void destroyHandTrackers () {
	PFN_xrDestroyHandTrackerEXT destroyHandTracker = nullptr;
	if (s.instance != XR_NULL_HANDLE)
		xrGetInstanceProcAddr(s.instance, "xrDestroyHandTrackerEXT", reinterpret_cast<PFN_xrVoidFunction *>(&destroyHandTracker));
	for (XrHandTrackerEXT &tracker : s.handTrackers) {
		if (tracker != XR_NULL_HANDLE && destroyHandTracker != nullptr) destroyHandTracker(tracker);
		tracker = XR_NULL_HANDLE;
	}
	s.locateHandJoints = nullptr;
}

/** Writes both hands' joints into the buffer. Untracked hands (or no focus) read as zero. */
bool updateHands (JNIEnv *env, XrTime time) {
	memset(s.buffer + OFF_JOINTS, 0, HANDS * JOINTS_HAND_STRIDE);
	if (!s.handTrackingEnabled || !s.focused) return true;
	for (int h = 0; h < HANDS; h++) {
		XrHandJointsLocateInfoEXT locateInfo{XR_TYPE_HAND_JOINTS_LOCATE_INFO_EXT};
		locateInfo.baseSpace = s.appSpace;
		locateInfo.time = time;
		XrHandJointLocationsEXT locations{XR_TYPE_HAND_JOINT_LOCATIONS_EXT};
		locations.jointCount = XR_HAND_JOINT_COUNT_EXT;
		locations.jointLocations = s.jointLocations;
		if (!check(env, s.locateHandJoints(s.handTrackers[h], &locateInfo, &locations), "xrLocateHandJointsEXT")) return false;
		if (!locations.isActive) continue;
		int base = OFF_JOINTS + h * JOINTS_HAND_STRIDE;
		put<int32_t>(base, 1);
		for (int j = 0; j < XR_HAND_JOINT_COUNT_EXT; j++) {
			const XrHandJointLocationEXT &joint = s.jointLocations[j];
			int offset = base + 4 + j * JOINT_STRIDE;
			putPose(offset, joint.pose);
			put<float>(offset + 28, joint.radius);
			put<int32_t>(offset + 32, ((joint.locationFlags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT) ? 1 : 0)
				| ((joint.locationFlags & XR_SPACE_LOCATION_POSITION_VALID_BIT) ? 2 : 0));
		}
	}
	return true;
}

// --- passthrough (XR_FB_passthrough) ---

/** Creates the (paused) passthrough feature and layer. Failures (e.g. missing manifest feature) only disable it. */
bool createPassthrough (JNIEnv *) {
	if (!s.passthroughExtension) return true;
	PFN_xrCreatePassthroughFB createPassthrough = nullptr;
	PFN_xrCreatePassthroughLayerFB createLayer = nullptr;
	xrGetInstanceProcAddr(s.instance, "xrCreatePassthroughFB", reinterpret_cast<PFN_xrVoidFunction *>(&createPassthrough));
	xrGetInstanceProcAddr(s.instance, "xrCreatePassthroughLayerFB", reinterpret_cast<PFN_xrVoidFunction *>(&createLayer));
	XrResult result = XR_ERROR_FUNCTION_UNSUPPORTED;
	if (createPassthrough != nullptr && createLayer != nullptr) {
		XrPassthroughCreateInfoFB createInfo{XR_TYPE_PASSTHROUGH_CREATE_INFO_FB};
		result = createPassthrough(s.session, &createInfo, &s.passthrough);
		if (XR_SUCCEEDED(result)) {
			XrPassthroughLayerCreateInfoFB layerInfo{XR_TYPE_PASSTHROUGH_LAYER_CREATE_INFO_FB};
			layerInfo.passthrough = s.passthrough;
			layerInfo.purpose = XR_PASSTHROUGH_LAYER_PURPOSE_RECONSTRUCTION_FB;
			result = createLayer(s.session, &layerInfo, &s.passthroughLayer);
		}
	}
	if (XR_FAILED(result)) {
		LOGE("Passthrough unavailable: %s (missing com.oculus.feature.PASSTHROUGH in the manifest?)", resultName(result));
		s.passthroughExtension = false;
		return true;
	}
	s.passthroughComposition.flags = XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT;
	s.passthroughComposition.space = XR_NULL_HANDLE;
	s.passthroughComposition.layerHandle = s.passthroughLayer;
	LOGI("Passthrough: available");
	return true;
}

void destroyPassthrough () {
	if (s.instance != XR_NULL_HANDLE) {
		PFN_xrDestroyPassthroughLayerFB destroyLayer = nullptr;
		PFN_xrDestroyPassthroughFB destroyPassthrough = nullptr;
		xrGetInstanceProcAddr(s.instance, "xrDestroyPassthroughLayerFB", reinterpret_cast<PFN_xrVoidFunction *>(&destroyLayer));
		xrGetInstanceProcAddr(s.instance, "xrDestroyPassthroughFB", reinterpret_cast<PFN_xrVoidFunction *>(&destroyPassthrough));
		if (s.passthroughLayer != XR_NULL_HANDLE && destroyLayer != nullptr) destroyLayer(s.passthroughLayer);
		if (s.passthrough != XR_NULL_HANDLE && destroyPassthrough != nullptr) destroyPassthrough(s.passthrough);
	}
	s.passthroughLayer = XR_NULL_HANDLE;
	s.passthrough = XR_NULL_HANDLE;
	s.passthroughOn = false;
}

// --- input (OpenXR actions) ---

bool stringToPath (JNIEnv *env, const char *string, XrPath *out) {
	char call[160];
	snprintf(call, sizeof(call), "xrStringToPath(%s)", string);
	return check(env, xrStringToPath(s.instance, string, out), call);
}

bool createAction (JNIEnv *env, const char *name, const char *localizedName, XrActionType type, XrAction *out) {
	XrActionCreateInfo createInfo{XR_TYPE_ACTION_CREATE_INFO};
	strncpy(createInfo.actionName, name, XR_MAX_ACTION_NAME_SIZE - 1);
	strncpy(createInfo.localizedActionName, localizedName, XR_MAX_LOCALIZED_ACTION_NAME_SIZE - 1);
	createInfo.actionType = type;
	createInfo.countSubactionPaths = HANDS;
	createInfo.subactionPaths = s.handPaths;
	char call[96];
	snprintf(call, sizeof(call), "xrCreateAction(%s)", name);
	return check(env, xrCreateAction(s.actionSet, &createInfo, out), call);
}

struct Binding {
	XrAction action;
	const char *path;
};

/** Suggests bindings for one profile; a rejected profile is logged and ignored so the others still apply. */
bool suggest (JNIEnv *env, const char *profile, const Binding *bindings, int count) {
	std::vector<XrActionSuggestedBinding> suggested(count);
	for (int i = 0; i < count; i++) {
		suggested[i].action = bindings[i].action;
		if (!stringToPath(env, bindings[i].path, &suggested[i].binding)) return false;
	}
	XrInteractionProfileSuggestedBinding info{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};
	if (!stringToPath(env, profile, &info.interactionProfile)) return false;
	info.countSuggestedBindings = (uint32_t)count;
	info.suggestedBindings = suggested.data();
	XrResult result = xrSuggestInteractionProfileBindings(s.instance, &info);
	if (XR_FAILED(result)) LOGI("Bindings for %s rejected: %s", profile, resultName(result));
	return true;
}

bool createActionSpace (JNIEnv *env, XrAction action, XrPath subactionPath, XrSpace *out) {
	XrActionSpaceCreateInfo createInfo{XR_TYPE_ACTION_SPACE_CREATE_INFO};
	createInfo.action = action;
	createInfo.subactionPath = subactionPath;
	createInfo.poseInActionSpace.orientation.w = 1.f;
	return check(env, xrCreateActionSpace(s.session, &createInfo, out), "xrCreateActionSpace");
}

/** Action set "gameplay" with the same actions and bindings as the desktop backend (XrControllers.java). */
bool createInput (JNIEnv *env) {
	if (!stringToPath(env, "/user/hand/left", &s.handPaths[0]) || !stringToPath(env, "/user/hand/right", &s.handPaths[1]))
		return false;
	XrActionSetCreateInfo setInfo{XR_TYPE_ACTION_SET_CREATE_INFO};
	strncpy(setInfo.actionSetName, "gameplay", XR_MAX_ACTION_SET_NAME_SIZE - 1);
	strncpy(setInfo.localizedActionSetName, "Gameplay", XR_MAX_LOCALIZED_ACTION_SET_NAME_SIZE - 1);
	if (!check(env, xrCreateActionSet(s.instance, &setInfo, &s.actionSet), "xrCreateActionSet")) return false;

	bool ok = createAction(env, "grip_pose", "Grip pose", XR_ACTION_TYPE_POSE_INPUT, &s.gripPose)
		&& createAction(env, "aim_pose", "Aim pose", XR_ACTION_TYPE_POSE_INPUT, &s.aimPose)
		&& createAction(env, "trigger", "Trigger", XR_ACTION_TYPE_FLOAT_INPUT, &s.trigger)
		&& createAction(env, "squeeze", "Squeeze", XR_ACTION_TYPE_FLOAT_INPUT, &s.squeeze)
		&& createAction(env, "thumbstick", "Thumbstick", XR_ACTION_TYPE_VECTOR2F_INPUT, &s.thumbstick)
		&& createAction(env, "button_a", "A button", XR_ACTION_TYPE_BOOLEAN_INPUT, &s.buttons[BUTTON_A])
		&& createAction(env, "button_b", "B button", XR_ACTION_TYPE_BOOLEAN_INPUT, &s.buttons[BUTTON_B])
		&& createAction(env, "button_x", "X button", XR_ACTION_TYPE_BOOLEAN_INPUT, &s.buttons[BUTTON_X])
		&& createAction(env, "button_y", "Y button", XR_ACTION_TYPE_BOOLEAN_INPUT, &s.buttons[BUTTON_Y])
		&& createAction(env, "menu", "Menu button", XR_ACTION_TYPE_BOOLEAN_INPUT, &s.buttons[BUTTON_MENU])
		&& createAction(env, "thumbstick_click", "Thumbstick click", XR_ACTION_TYPE_BOOLEAN_INPUT, &s.buttons[BUTTON_THUMBSTICK])
		&& createAction(env, "haptic", "Vibration", XR_ACTION_TYPE_VIBRATION_OUTPUT, &s.haptic);
	if (!ok) return false;

	// Meta Touch (Quest 2/Pro/3 via the runtime's mapping): X/Y/menu on the left, A/B on the right.
	const Binding touch[] = {
		{s.gripPose, "/user/hand/left/input/grip/pose"}, {s.gripPose, "/user/hand/right/input/grip/pose"},
		{s.aimPose, "/user/hand/left/input/aim/pose"}, {s.aimPose, "/user/hand/right/input/aim/pose"},
		{s.trigger, "/user/hand/left/input/trigger/value"}, {s.trigger, "/user/hand/right/input/trigger/value"},
		{s.squeeze, "/user/hand/left/input/squeeze/value"}, {s.squeeze, "/user/hand/right/input/squeeze/value"},
		{s.thumbstick, "/user/hand/left/input/thumbstick"}, {s.thumbstick, "/user/hand/right/input/thumbstick"},
		{s.buttons[BUTTON_THUMBSTICK], "/user/hand/left/input/thumbstick/click"},
		{s.buttons[BUTTON_THUMBSTICK], "/user/hand/right/input/thumbstick/click"},
		{s.buttons[BUTTON_X], "/user/hand/left/input/x/click"}, {s.buttons[BUTTON_Y], "/user/hand/left/input/y/click"},
		{s.buttons[BUTTON_MENU], "/user/hand/left/input/menu/click"},
		{s.buttons[BUTTON_A], "/user/hand/right/input/a/click"}, {s.buttons[BUTTON_B], "/user/hand/right/input/b/click"},
		{s.haptic, "/user/hand/left/output/haptic"}, {s.haptic, "/user/hand/right/output/haptic"}};
	// Fallback for any runtime: select acts as a full trigger press.
	const Binding simple[] = {
		{s.gripPose, "/user/hand/left/input/grip/pose"}, {s.gripPose, "/user/hand/right/input/grip/pose"},
		{s.aimPose, "/user/hand/left/input/aim/pose"}, {s.aimPose, "/user/hand/right/input/aim/pose"},
		{s.trigger, "/user/hand/left/input/select/click"}, {s.trigger, "/user/hand/right/input/select/click"},
		{s.buttons[BUTTON_MENU], "/user/hand/left/input/menu/click"}, {s.buttons[BUTTON_MENU], "/user/hand/right/input/menu/click"},
		{s.haptic, "/user/hand/left/output/haptic"}, {s.haptic, "/user/hand/right/output/haptic"}};
	if (!suggest(env, "/interaction_profiles/oculus/touch_controller", touch, sizeof(touch) / sizeof(touch[0]))) return false;
	if (!suggest(env, "/interaction_profiles/khr/simple_controller", simple, sizeof(simple) / sizeof(simple[0]))) return false;

	XrSessionActionSetsAttachInfo attachInfo{XR_TYPE_SESSION_ACTION_SETS_ATTACH_INFO};
	attachInfo.countActionSets = 1;
	attachInfo.actionSets = &s.actionSet;
	if (!check(env, xrAttachSessionActionSets(s.session, &attachInfo), "xrAttachSessionActionSets")) return false;

	for (int h = 0; h < HANDS; h++) {
		if (!createActionSpace(env, s.gripPose, s.handPaths[h], &s.gripSpaces[h])) return false;
		if (!createActionSpace(env, s.aimPose, s.handPaths[h], &s.aimSpaces[h])) return false;
	}
	return true;
}

/** Writes one action space's pose and its two valid bits (shifted by {@code bit}) into a hand record. */
bool locateHandPose (JNIEnv *env, XrSpace space, XrTime time, int offset, int bit, int32_t *flags) {
	XrSpaceLocation location{XR_TYPE_SPACE_LOCATION};
	if (!check(env, xrLocateSpace(space, s.appSpace, time, &location), "xrLocateSpace")) return false;
	if (location.locationFlags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT) *flags |= 1 << bit;
	if (location.locationFlags & XR_SPACE_LOCATION_POSITION_VALID_BIT) *flags |= 1 << (bit + 1);
	putPose(offset, location.pose);
	return true;
}

/** Syncs actions and writes both hands into the buffer. Without focus both hands read inactive. */
bool updateInput (JNIEnv *env, XrTime time) {
	memset(s.buffer + OFF_HANDS, 0, HANDS * HAND_STRIDE);
	if (!s.focused) return true;
	XrActiveActionSet active{s.actionSet, XR_NULL_PATH};
	XrActionsSyncInfo syncInfo{XR_TYPE_ACTIONS_SYNC_INFO};
	syncInfo.countActiveActionSets = 1;
	syncInfo.activeActionSets = &active;
	XrResult result = xrSyncActions(s.session, &syncInfo);
	if (!check(env, result, "xrSyncActions")) return false;
	if (result == XR_SESSION_NOT_FOCUSED) return true;

	for (int h = 0; h < HANDS; h++) {
		int base = OFF_HANDS + h * HAND_STRIDE;
		XrActionStateGetInfo getInfo{XR_TYPE_ACTION_STATE_GET_INFO};
		getInfo.subactionPath = s.handPaths[h];

		getInfo.action = s.gripPose;
		XrActionStatePose pose{XR_TYPE_ACTION_STATE_POSE};
		if (!check(env, xrGetActionStatePose(s.session, &getInfo, &pose), "xrGetActionStatePose")) return false;
		if (!pose.isActive) continue;
		int32_t flags = 1;

		XrActionStateFloat value{XR_TYPE_ACTION_STATE_FLOAT};
		getInfo.action = s.trigger;
		if (!check(env, xrGetActionStateFloat(s.session, &getInfo, &value), "xrGetActionStateFloat")) return false;
		put<float>(base + 8, value.isActive ? value.currentState : 0.f);
		value = {XR_TYPE_ACTION_STATE_FLOAT};
		getInfo.action = s.squeeze;
		if (!check(env, xrGetActionStateFloat(s.session, &getInfo, &value), "xrGetActionStateFloat")) return false;
		put<float>(base + 12, value.isActive ? value.currentState : 0.f);

		XrActionStateVector2f stick{XR_TYPE_ACTION_STATE_VECTOR2F};
		getInfo.action = s.thumbstick;
		if (!check(env, xrGetActionStateVector2f(s.session, &getInfo, &stick), "xrGetActionStateVector2f")) return false;
		put<float>(base + 16, stick.isActive ? stick.currentState.x : 0.f);
		put<float>(base + 20, stick.isActive ? stick.currentState.y : 0.f);

		int32_t buttons = 0;
		for (int b = 0; b < BUTTON_COUNT; b++) {
			XrActionStateBoolean button{XR_TYPE_ACTION_STATE_BOOLEAN};
			getInfo.action = s.buttons[b];
			if (!check(env, xrGetActionStateBoolean(s.session, &getInfo, &button), "xrGetActionStateBoolean")) return false;
			if (button.isActive && button.currentState) buttons |= 1 << b;
		}
		put<int32_t>(base + 4, buttons);

		if (!locateHandPose(env, s.gripSpaces[h], time, base + 24, 1, &flags)) return false;
		if (!locateHandPose(env, s.aimSpaces[h], time, base + 52, 3, &flags)) return false;
		put<int32_t>(base, flags);
	}
	return true;
}

void destroyInput () {
	for (int h = 0; h < HANDS; h++) {
		if (s.gripSpaces[h] != XR_NULL_HANDLE) xrDestroySpace(s.gripSpaces[h]);
		if (s.aimSpaces[h] != XR_NULL_HANDLE) xrDestroySpace(s.aimSpaces[h]);
		s.gripSpaces[h] = s.aimSpaces[h] = XR_NULL_HANDLE;
	}
	if (s.actionSet != XR_NULL_HANDLE) xrDestroyActionSet(s.actionSet); // also destroys its actions
	s.actionSet = XR_NULL_HANDLE;
	s.gripPose = s.aimPose = s.trigger = s.squeeze = s.thumbstick = s.haptic = XR_NULL_HANDLE;
	for (XrAction &b : s.buttons) b = XR_NULL_HANDLE;
}

void destroyAll () {
	destroyHandTrackers();
	destroyPassthrough();
	destroyInput();
	destroyFoveation();
	destroyMultiviewFramebuffers();
	s.multiview = false;
	for (int eye = 0; eye < EYES; eye++) {
		if (s.swapchains[eye] != XR_NULL_HANDLE) xrDestroySwapchain(s.swapchains[eye]);
		s.swapchains[eye] = XR_NULL_HANDLE;
		s.images[eye].clear();
	}
	if (s.viewSpace != XR_NULL_HANDLE) xrDestroySpace(s.viewSpace);
	if (s.appSpace != XR_NULL_HANDLE) xrDestroySpace(s.appSpace);
	s.viewSpace = s.appSpace = XR_NULL_HANDLE;
	if (s.session != XR_NULL_HANDLE) xrDestroySession(s.session);
	s.session = XR_NULL_HANDLE;
	if (s.instance != XR_NULL_HANDLE) xrDestroyInstance(s.instance);
	s.instance = XR_NULL_HANDLE;
	s.sessionRunning = false;
	s.localFloorEnabled = false;
	s.focused = false;
	s.refreshRateEnabled = s.foveationEnabled = s.handTrackingEnabled = s.passthroughExtension = false;
	s.buffer = nullptr;
}

} // namespace

// --- JNI ---

#define JNI_FN(name) Java_com_crisestudios_gdx_xr_android_XrNative_##name

extern "C" {

JNIEXPORT jint JNI_OnLoad (JavaVM *vm, void *) {
	s.vm = vm;
	return JNI_VERSION_1_6;
}

JNIEXPORT void JNICALL JNI_FN(nInit) (JNIEnv *env, jclass, jobject activity, jstring appName, jlong display, jlong config,
	jlong context, jint referenceSpace, jfloat refreshRate, jint foveationLevel, jboolean foveationDynamic, jboolean handTracking,
	jboolean passthrough, jboolean multiview, jobject buffer) {
	if (env->GetDirectBufferCapacity(buffer) < BUFFER_SIZE) {
		throwException(env, "XrNative buffer too small");
		return;
	}
	s.buffer = static_cast<uint8_t *>(env->GetDirectBufferAddress(buffer));
	if (s.activity == nullptr) s.activity = env->NewGlobalRef(activity);

	const char *name = env->GetStringUTFChars(appName, nullptr);
	if (referenceSpace < SPACE_STAGE || referenceSpace > SPACE_LOCAL_FLOOR) referenceSpace = SPACE_STAGE;
	bool ok = initLoader(env) && createInstance(env, name, referenceSpace, refreshRate > 0.f, foveationLevel > 0,
		handTracking == JNI_TRUE, passthrough == JNI_TRUE);
	env->ReleaseStringUTFChars(appName, name);
	if (ok) ok = createSystem(env) && createSession(env, display, config, context) && createSpaces(env, referenceSpace)
		&& createInput(env) && createHandTrackers(env) && createPassthrough(env) && createSwapchainsAndFramebuffers(env, multiview == JNI_TRUE) && applyRefreshRate(env, refreshRate)
		&& applyFoveation(env, foveationLevel, foveationDynamic == JNI_TRUE);
	if (!ok) destroyAll();
}

JNIEXPORT jint JNICALL JNI_FN(nGetSwapchainImages) (JNIEnv *env, jclass, jint eye, jintArray out) {
	jint count = (jint)s.images[eye].size();
	if (out != nullptr) {
		jint n = env->GetArrayLength(out) < count ? env->GetArrayLength(out) : count;
		for (jint i = 0; i < n; i++) {
			jint image = (jint)s.images[eye][i].image;
			env->SetIntArrayRegion(out, i, 1, &image);
		}
	}
	return count;
}

/** Copies the multiview framebuffer names (one per swapchain image) into {@code out}. @return their count */
JNIEXPORT jint JNICALL JNI_FN(nGetMultiviewFramebuffers) (JNIEnv *env, jclass, jintArray out) {
	jint count = (jint)s.multiviewFbos.size();
	if (out != nullptr) {
		jint n = env->GetArrayLength(out) < count ? env->GetArrayLength(out) : count;
		for (jint i = 0; i < n; i++) {
			jint fbo = (jint)s.multiviewFbos[i];
			env->SetIntArrayRegion(out, i, 1, &fbo);
		}
	}
	return count;
}

JNIEXPORT jint JNICALL JNI_FN(nPollEvent) (JNIEnv *env, jclass) {
	while (true) {
		s.event.type = XR_TYPE_EVENT_DATA_BUFFER;
		s.event.next = nullptr;
		XrResult result = xrPollEvent(s.instance, &s.event);
		if (result == XR_EVENT_UNAVAILABLE) return EVENT_NONE;
		CHECK_RET(result, "xrPollEvent", EVENT_NONE);
		switch (s.event.type) {
		case XR_TYPE_EVENT_DATA_INSTANCE_LOSS_PENDING:
			return EVENT_INSTANCE_LOSS;
		case XR_TYPE_EVENT_DATA_INTERACTION_PROFILE_CHANGED:
			return EVENT_INTERACTION_PROFILE;
		case XR_TYPE_EVENT_DATA_DISPLAY_REFRESH_RATE_CHANGED_FB: {
			auto *changed = reinterpret_cast<XrEventDataDisplayRefreshRateChangedFB *>(&s.event);
			LOGI("Display refresh rate changed: %.0f -> %.0f Hz", changed->fromDisplayRefreshRate, changed->toDisplayRefreshRate);
			put<float>(OFF_REFRESH_RATE, changed->toDisplayRefreshRate);
			break;
		}
		case XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED: {
			XrSessionState state = reinterpret_cast<XrEventDataSessionStateChanged *>(&s.event)->state;
			s.focused = state == XR_SESSION_STATE_FOCUSED;
			if (state == XR_SESSION_STATE_READY) {
				XrSessionBeginInfo beginInfo{XR_TYPE_SESSION_BEGIN_INFO};
				beginInfo.primaryViewConfigurationType = VIEW_CONFIG;
				CHECK_RET(xrBeginSession(s.session, &beginInfo), "xrBeginSession", EVENT_NONE);
				s.sessionRunning = true;
			} else if (state == XR_SESSION_STATE_STOPPING) {
				s.sessionRunning = false;
				CHECK_RET(xrEndSession(s.session), "xrEndSession", EVENT_NONE);
			} else if (state == XR_SESSION_STATE_EXITING || state == XR_SESSION_STATE_LOSS_PENDING) {
				s.sessionRunning = false;
			}
			return EVENT_STATE_BASE + (jint)state;
		}
		default:
			break; // events we don't handle yet: keep draining
		}
	}
}

JNIEXPORT jboolean JNICALL JNI_FN(nIsSessionRunning) (JNIEnv *, jclass) {
	return s.sessionRunning ? JNI_TRUE : JNI_FALSE;
}

/** xrWaitFrame + xrBeginFrame + head pose + xrLocateViews; results go to the shared buffer. */
JNIEXPORT void JNICALL JNI_FN(nBeginFrame) (JNIEnv *env, jclass) {
	XrFrameWaitInfo waitInfo{XR_TYPE_FRAME_WAIT_INFO};
	s.frameState = {XR_TYPE_FRAME_STATE};
	CHECK(xrWaitFrame(s.session, &waitInfo, &s.frameState), "xrWaitFrame");
	XrFrameBeginInfo beginInfo{XR_TYPE_FRAME_BEGIN_INFO};
	CHECK(xrBeginFrame(s.session, &beginInfo), "xrBeginFrame");
	XrTime time = s.frameState.predictedDisplayTime;
	put<int64_t>(OFF_DISPLAY_TIME, time);
	put<int64_t>(OFF_DISPLAY_PERIOD, s.frameState.predictedDisplayPeriod);
	put<int32_t>(OFF_SHOULD_RENDER, s.frameState.shouldRender ? 1 : 0);

	XrSpaceLocation head{XR_TYPE_SPACE_LOCATION};
	CHECK(xrLocateSpace(s.viewSpace, s.appSpace, time, &head), "xrLocateSpace");
	int32_t flags = ((head.locationFlags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT) ? 1 : 0)
		| ((head.locationFlags & XR_SPACE_LOCATION_POSITION_VALID_BIT) ? 2 : 0);
	put<int32_t>(OFF_HEAD_FLAGS, flags);
	putPose(OFF_HEAD_POSE, head.pose);
	if (!updateInput(env, time) || !updateHands(env, time)) return;

	XrViewLocateInfo locateInfo{XR_TYPE_VIEW_LOCATE_INFO};
	locateInfo.viewConfigurationType = VIEW_CONFIG;
	locateInfo.displayTime = time;
	locateInfo.space = s.appSpace;
	XrViewState viewState{XR_TYPE_VIEW_STATE};
	uint32_t viewCount = 0;
	s.views[0].type = s.views[1].type = XR_TYPE_VIEW;
	CHECK(xrLocateViews(s.session, &locateInfo, &viewState, EYES, &viewCount, s.views), "xrLocateViews");
	put<int32_t>(OFF_VIEWS_VALID, (viewState.viewStateFlags & XR_VIEW_STATE_ORIENTATION_VALID_BIT) ? 1 : 0);
	for (int eye = 0; eye < EYES; eye++) {
		int offset = OFF_EYES + eye * EYE_STRIDE;
		putPose(offset, s.views[eye].pose);
		const XrFovf &fov = s.views[eye].fov;
		const float angles[4] = {fov.angleLeft, fov.angleRight, fov.angleUp, fov.angleDown};
		memcpy(s.buffer + offset + 28, angles, sizeof(angles));
		s.projectionViews[eye].pose = s.views[eye].pose;
		s.projectionViews[eye].fov = s.views[eye].fov;
	}
}

/** Acquires and waits for the eye's next swapchain image. @return its index, or -1 after an exception */
JNIEXPORT jint JNICALL JNI_FN(nAcquireImage) (JNIEnv *env, jclass, jint eye) {
	XrSwapchainImageAcquireInfo acquireInfo{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};
	uint32_t index = 0;
	CHECK_RET(xrAcquireSwapchainImage(s.swapchains[eye], &acquireInfo, &index), "xrAcquireSwapchainImage", -1);
	XrSwapchainImageWaitInfo waitInfo{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};
	waitInfo.timeout = XR_INFINITE_DURATION;
	CHECK_RET(xrWaitSwapchainImage(s.swapchains[eye], &waitInfo), "xrWaitSwapchainImage", -1);
	return (jint)index;
}

JNIEXPORT void JNICALL JNI_FN(nReleaseImage) (JNIEnv *env, jclass, jint eye) {
	XrSwapchainImageReleaseInfo releaseInfo{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};
	CHECK(xrReleaseSwapchainImage(s.swapchains[eye], &releaseInfo), "xrReleaseSwapchainImage");
}

/** @param submitLayer true to submit the projection layer, false to submit an empty frame */
JNIEXPORT void JNICALL JNI_FN(nEndFrame) (JNIEnv *env, jclass, jboolean submitLayer) {
	// With passthrough: camera layer first, the projection layer blended on top using its alpha.
	const XrCompositionLayerBaseHeader *layers[2];
	uint32_t count = 0;
	if (s.passthroughOn) layers[count++] = reinterpret_cast<XrCompositionLayerBaseHeader *>(&s.passthroughComposition);
	if (submitLayer) {
		s.layer.layerFlags = s.passthroughOn ? XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT : 0;
		layers[count++] = reinterpret_cast<XrCompositionLayerBaseHeader *>(&s.layer);
	}
	XrFrameEndInfo endInfo{XR_TYPE_FRAME_END_INFO};
	endInfo.displayTime = s.frameState.predictedDisplayTime;
	endInfo.environmentBlendMode = XR_ENVIRONMENT_BLEND_MODE_OPAQUE;
	endInfo.layerCount = count;
	endInfo.layers = layers;
	CHECK(xrEndFrame(s.session, &endInfo), "xrEndFrame");
}

/** @return whether passthrough could be created (supported, enabled in the config, allowed by the manifest) */
JNIEXPORT jboolean JNICALL JNI_FN(nIsPassthroughSupported) (JNIEnv *, jclass) {
	return s.passthroughLayer != XR_NULL_HANDLE ? JNI_TRUE : JNI_FALSE;
}

/** Starts or pauses passthrough and its layer. @return the new state */
JNIEXPORT jboolean JNICALL JNI_FN(nSetPassthrough) (JNIEnv *env, jclass, jboolean enabled) {
	bool on = enabled == JNI_TRUE;
	if (s.passthroughLayer == XR_NULL_HANDLE || on == s.passthroughOn) return s.passthroughOn ? JNI_TRUE : JNI_FALSE;
	PFN_xrPassthroughStartFB start = nullptr;
	PFN_xrPassthroughPauseFB pause = nullptr;
	PFN_xrPassthroughLayerResumeFB resumeLayer = nullptr;
	PFN_xrPassthroughLayerPauseFB pauseLayer = nullptr;
	if (!getProc(env, "xrPassthroughStartFB", &start) || !getProc(env, "xrPassthroughPauseFB", &pause)
		|| !getProc(env, "xrPassthroughLayerResumeFB", &resumeLayer) || !getProc(env, "xrPassthroughLayerPauseFB", &pauseLayer))
		return JNI_FALSE;
	if (on) {
		CHECK_RET(start(s.passthrough), "xrPassthroughStartFB", JNI_FALSE);
		CHECK_RET(resumeLayer(s.passthroughLayer), "xrPassthroughLayerResumeFB", JNI_FALSE);
	} else {
		CHECK_RET(pauseLayer(s.passthroughLayer), "xrPassthroughLayerPauseFB", JNI_TRUE);
		CHECK_RET(pause(s.passthrough), "xrPassthroughPauseFB", JNI_TRUE);
	}
	s.passthroughOn = on;
	LOGI("Passthrough: %s", on ? "on" : "off");
	return on ? JNI_TRUE : JNI_FALSE;
}

/** Starts a vibration; ignored without focus. @param durationNanos <= 0 for the shortest pulse; frequency 0 = default */
JNIEXPORT void JNICALL JNI_FN(nVibrate) (JNIEnv *env, jclass, jint hand, jfloat amplitude, jlong durationNanos, jfloat frequency) {
	if (!s.focused || s.haptic == XR_NULL_HANDLE) return;
	XrHapticActionInfo info{XR_TYPE_HAPTIC_ACTION_INFO};
	info.action = s.haptic;
	info.subactionPath = s.handPaths[hand];
	XrHapticVibration vibration{XR_TYPE_HAPTIC_VIBRATION};
	vibration.amplitude = amplitude < 0.f ? 0.f : amplitude > 1.f ? 1.f : amplitude;
	vibration.duration = durationNanos <= 0 ? XR_MIN_HAPTIC_DURATION : durationNanos;
	vibration.frequency = frequency <= 0.f ? XR_FREQUENCY_UNSPECIFIED : frequency;
	CHECK(xrApplyHapticFeedback(s.session, &info, reinterpret_cast<XrHapticBaseHeader *>(&vibration)), "xrApplyHapticFeedback");
}

JNIEXPORT void JNICALL JNI_FN(nStopVibration) (JNIEnv *env, jclass, jint hand) {
	if (!s.focused || s.haptic == XR_NULL_HANDLE) return;
	XrHapticActionInfo info{XR_TYPE_HAPTIC_ACTION_INFO};
	info.action = s.haptic;
	info.subactionPath = s.handPaths[hand];
	CHECK(xrStopHapticFeedback(s.session, &info), "xrStopHapticFeedback");
}

/** Logs the interaction profile currently bound to each hand (called on profile-change events). */
JNIEXPORT void JNICALL JNI_FN(nLogInteractionProfiles) (JNIEnv *env, jclass) {
	static const char *names[] = {"LEFT", "RIGHT"};
	for (int h = 0; h < HANDS; h++) {
		XrInteractionProfileState profile{XR_TYPE_INTERACTION_PROFILE_STATE};
		CHECK(xrGetCurrentInteractionProfile(s.session, s.handPaths[h], &profile), "xrGetCurrentInteractionProfile");
		char path[XR_MAX_PATH_LENGTH] = "none";
		uint32_t length = 0;
		if (profile.interactionProfile != XR_NULL_PATH) {
			CHECK(xrPathToString(s.instance, profile.interactionProfile, sizeof(path), &length, path), "xrPathToString");
		}
		LOGI("Interaction profile %s: %s", names[h], path);
	}
}

JNIEXPORT void JNICALL JNI_FN(nRequestExit) (JNIEnv *env, jclass) {
	if (s.session != XR_NULL_HANDLE && s.sessionRunning) CHECK(xrRequestExitSession(s.session), "xrRequestExitSession");
}

/** Destroys swapchains, spaces, session and instance. Safe after a partial nInit. */
JNIEXPORT void JNICALL JNI_FN(nDestroy) (JNIEnv *env, jclass) {
	destroyAll();
	if (s.activity != nullptr) env->DeleteGlobalRef(s.activity);
	s.activity = nullptr;
	LOGI("OpenXR resources destroyed");
}

} // extern "C"

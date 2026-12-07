package com.crisestudios.gdx.xr.lwjgl3;

import static com.crisestudios.gdx.xr.lwjgl3.XrResults.check;
import static org.lwjgl.openxr.XR10.*;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.system.MemoryUtil.memGetFloat;

import com.badlogic.gdx.Gdx;
import com.crisestudios.gdx.xr.XrButton;
import com.crisestudios.gdx.xr.XrControllerState;
import com.crisestudios.gdx.xr.XrHand;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.openxr.XrAction;
import org.lwjgl.openxr.XrActionCreateInfo;
import org.lwjgl.openxr.XrActionSet;
import org.lwjgl.openxr.XrActionSetCreateInfo;
import org.lwjgl.openxr.XrActionSpaceCreateInfo;
import org.lwjgl.openxr.XrActionStateBoolean;
import org.lwjgl.openxr.XrActionStateFloat;
import org.lwjgl.openxr.XrActionStateGetInfo;
import org.lwjgl.openxr.XrActionStatePose;
import org.lwjgl.openxr.XrActionStateVector2f;
import org.lwjgl.openxr.XrActionSuggestedBinding;
import org.lwjgl.openxr.XrActionsSyncInfo;
import org.lwjgl.openxr.XrActiveActionSet;
import org.lwjgl.openxr.XrHapticActionInfo;
import org.lwjgl.openxr.XrHapticBaseHeader;
import org.lwjgl.openxr.XrHapticVibration;
import org.lwjgl.openxr.XrInstance;
import org.lwjgl.openxr.XrInteractionProfileState;
import org.lwjgl.openxr.XrInteractionProfileSuggestedBinding;
import org.lwjgl.openxr.XrSessionActionSetsAttachInfo;
import org.lwjgl.openxr.XrSpace;
import org.lwjgl.openxr.XrSpaceLocation;
import org.lwjgl.openxr.XrVector2f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Controller input through the OpenXR action system: one action set with pose, analog, button and
 * haptic actions for both hands, suggested bindings for common controllers, and a per-frame update
 * that writes into an {@link XrControllerState}. Per-frame work does not allocate.
 */
final class XrControllers {

	private static final String TAG = "gdx-xr";
	private static final XrHand[] HANDS = XrHand.values();
	private static final XrButton[] BUTTONS = XrButton.values();
	private static final String LEFT = "/user/hand/left";
	private static final String RIGHT = "/user/hand/right";

	private final XrInstance instance;
	private final org.lwjgl.openxr.XrSession session;
	private final XrControllerState state;
	private final long[] handPaths = new long[HANDS.length];

	private XrActionSet actionSet;
	private XrAction gripPose, aimPose, trigger, squeeze, thumbstick, haptic;
	/** Digital actions indexed by {@link XrButton#ordinal()}; TRIGGER/SQUEEZE stay null (derived from analog). */
	private final XrAction[] buttons = new XrAction[BUTTONS.length];
	private final XrSpace[] gripSpaces = new XrSpace[HANDS.length];
	private final XrSpace[] aimSpaces = new XrSpace[HANDS.length];
	private boolean focused;

	// reusable per-frame structs
	private XrActiveActionSet.Buffer activeSets;
	private XrActionsSyncInfo syncInfo;
	private XrActionStateGetInfo getInfo;
	private XrActionStatePose poseState;
	private XrActionStateFloat floatState;
	private XrActionStateBoolean booleanState;
	private XrActionStateVector2f vectorState;
	private XrSpaceLocation location;
	private XrHapticActionInfo hapticInfo;
	private XrHapticVibration vibration;
	private XrHapticBaseHeader vibrationHeader;

	XrControllers (XrInstance instance, org.lwjgl.openxr.XrSession session, XrControllerState state) {
		this.instance = instance;
		this.session = session;
		this.state = state;
	}

	/** Creates actions, suggests bindings, attaches the action set and creates the pose spaces. */
	void init () {
		try (MemoryStack stack = stackPush()) {
			handPaths[XrHand.LEFT.ordinal()] = path(stack, LEFT);
			handPaths[XrHand.RIGHT.ordinal()] = path(stack, RIGHT);

			XrActionSetCreateInfo setInfo = XrActionSetCreateInfo.calloc(stack)
				.type$Default()
				.actionSetName(stack.UTF8("gameplay"))
				.localizedActionSetName(stack.UTF8("Gameplay"))
				.priority(0);
			PointerBuffer handle = stack.mallocPointer(1);
			check(xrCreateActionSet(instance, setInfo, handle), "xrCreateActionSet");
			actionSet = new XrActionSet(handle.get(0), instance);

			gripPose = createAction(stack, "grip_pose", "Grip pose", XR_ACTION_TYPE_POSE_INPUT);
			aimPose = createAction(stack, "aim_pose", "Aim pose", XR_ACTION_TYPE_POSE_INPUT);
			trigger = createAction(stack, "trigger", "Trigger", XR_ACTION_TYPE_FLOAT_INPUT);
			squeeze = createAction(stack, "squeeze", "Squeeze", XR_ACTION_TYPE_FLOAT_INPUT);
			thumbstick = createAction(stack, "thumbstick", "Thumbstick", XR_ACTION_TYPE_VECTOR2F_INPUT);
			buttons[XrButton.A.ordinal()] = createAction(stack, "button_a", "A button", XR_ACTION_TYPE_BOOLEAN_INPUT);
			buttons[XrButton.B.ordinal()] = createAction(stack, "button_b", "B button", XR_ACTION_TYPE_BOOLEAN_INPUT);
			buttons[XrButton.X.ordinal()] = createAction(stack, "button_x", "X button", XR_ACTION_TYPE_BOOLEAN_INPUT);
			buttons[XrButton.Y.ordinal()] = createAction(stack, "button_y", "Y button", XR_ACTION_TYPE_BOOLEAN_INPUT);
			buttons[XrButton.MENU.ordinal()] = createAction(stack, "menu", "Menu button", XR_ACTION_TYPE_BOOLEAN_INPUT);
			buttons[XrButton.THUMBSTICK.ordinal()] = createAction(stack, "thumbstick_click", "Thumbstick click",
				XR_ACTION_TYPE_BOOLEAN_INPUT);
			haptic = createAction(stack, "haptic", "Vibration", XR_ACTION_TYPE_VIBRATION_OUTPUT);

			suggestTouchBindings(stack);
			suggestIndexBindings(stack);
			suggestSimpleBindings(stack);

			PointerBuffer sets = stack.pointers(actionSet);
			check(xrAttachSessionActionSets(session, XrSessionActionSetsAttachInfo.calloc(stack).type$Default().actionSets(sets)),
				"xrAttachSessionActionSets");

			for (int h = 0; h < HANDS.length; h++) {
				gripSpaces[h] = createActionSpace(stack, gripPose, handPaths[h]);
				aimSpaces[h] = createActionSpace(stack, aimPose, handPaths[h]);
			}
		}
		allocateFrameStructs();
	}

	private long path (MemoryStack stack, String path) {
		LongBuffer out = stack.mallocLong(1);
		check(xrStringToPath(instance, path, out), "xrStringToPath(" + path + ")");
		return out.get(0);
	}

	private XrAction createAction (MemoryStack stack, String name, String localizedName, int type) {
		XrActionCreateInfo createInfo = XrActionCreateInfo.calloc(stack)
			.type$Default()
			.actionName(stack.UTF8(name))
			.localizedActionName(stack.UTF8(localizedName))
			.actionType(type)
			.subactionPaths(stack.longs(handPaths));
		PointerBuffer handle = stack.mallocPointer(1);
		check(xrCreateAction(actionSet, createInfo, handle), "xrCreateAction(" + name + ")");
		return new XrAction(handle.get(0), actionSet);
	}

	private XrSpace createActionSpace (MemoryStack stack, XrAction action, long subactionPath) {
		XrActionSpaceCreateInfo createInfo = XrActionSpaceCreateInfo.calloc(stack)
			.type$Default()
			.action(action)
			.subactionPath(subactionPath);
		createInfo.poseInActionSpace().orientation().w(1f);
		PointerBuffer handle = stack.mallocPointer(1);
		check(xrCreateActionSpace(session, createInfo, handle), "xrCreateActionSpace");
		return new XrSpace(handle.get(0), session);
	}

	/** Meta Touch controllers (Quest via Link / Steam Link). X/Y/menu on the left, A/B on the right. */
	private void suggestTouchBindings (MemoryStack stack) {
		suggest(stack, "/interaction_profiles/oculus/touch_controller",
			gripPose, LEFT + "/input/grip/pose", gripPose, RIGHT + "/input/grip/pose",
			aimPose, LEFT + "/input/aim/pose", aimPose, RIGHT + "/input/aim/pose",
			trigger, LEFT + "/input/trigger/value", trigger, RIGHT + "/input/trigger/value",
			squeeze, LEFT + "/input/squeeze/value", squeeze, RIGHT + "/input/squeeze/value",
			thumbstick, LEFT + "/input/thumbstick", thumbstick, RIGHT + "/input/thumbstick",
			buttons[XrButton.THUMBSTICK.ordinal()], LEFT + "/input/thumbstick/click",
			buttons[XrButton.THUMBSTICK.ordinal()], RIGHT + "/input/thumbstick/click",
			buttons[XrButton.X.ordinal()], LEFT + "/input/x/click", buttons[XrButton.Y.ordinal()], LEFT + "/input/y/click",
			buttons[XrButton.MENU.ordinal()], LEFT + "/input/menu/click",
			buttons[XrButton.A.ordinal()], RIGHT + "/input/a/click", buttons[XrButton.B.ordinal()], RIGHT + "/input/b/click",
			haptic, LEFT + "/output/haptic", haptic, RIGHT + "/output/haptic");
	}

	/** Valve Index controllers. Both have A/B; the left pair is reported as X/Y to match Touch. */
	private void suggestIndexBindings (MemoryStack stack) {
		suggest(stack, "/interaction_profiles/valve/index_controller",
			gripPose, LEFT + "/input/grip/pose", gripPose, RIGHT + "/input/grip/pose",
			aimPose, LEFT + "/input/aim/pose", aimPose, RIGHT + "/input/aim/pose",
			trigger, LEFT + "/input/trigger/value", trigger, RIGHT + "/input/trigger/value",
			squeeze, LEFT + "/input/squeeze/value", squeeze, RIGHT + "/input/squeeze/value",
			thumbstick, LEFT + "/input/thumbstick", thumbstick, RIGHT + "/input/thumbstick",
			buttons[XrButton.THUMBSTICK.ordinal()], LEFT + "/input/thumbstick/click",
			buttons[XrButton.THUMBSTICK.ordinal()], RIGHT + "/input/thumbstick/click",
			buttons[XrButton.X.ordinal()], LEFT + "/input/a/click", buttons[XrButton.Y.ordinal()], LEFT + "/input/b/click",
			buttons[XrButton.A.ordinal()], RIGHT + "/input/a/click", buttons[XrButton.B.ordinal()], RIGHT + "/input/b/click",
			haptic, LEFT + "/output/haptic", haptic, RIGHT + "/output/haptic");
	}

	/** Khronos simple controller: fallback for any runtime. Select acts as a full trigger press. */
	private void suggestSimpleBindings (MemoryStack stack) {
		suggest(stack, "/interaction_profiles/khr/simple_controller",
			gripPose, LEFT + "/input/grip/pose", gripPose, RIGHT + "/input/grip/pose",
			aimPose, LEFT + "/input/aim/pose", aimPose, RIGHT + "/input/aim/pose",
			trigger, LEFT + "/input/select/click", trigger, RIGHT + "/input/select/click",
			buttons[XrButton.MENU.ordinal()], LEFT + "/input/menu/click",
			buttons[XrButton.MENU.ordinal()], RIGHT + "/input/menu/click",
			haptic, LEFT + "/output/haptic", haptic, RIGHT + "/output/haptic");
	}

	/**
	 * Suggests bindings for one interaction profile. A runtime that does not know the profile may
	 * reject it; that is logged and ignored so the other profiles still apply.
	 *
	 * @param pairs alternating {@link XrAction} and binding path strings
	 */
	private void suggest (MemoryStack stack, String profile, Object... pairs) {
		XrActionSuggestedBinding.Buffer bindings = XrActionSuggestedBinding.calloc(pairs.length / 2, stack);
		for (int i = 0; i < pairs.length; i += 2) {
			bindings.get(i / 2).action((XrAction)pairs[i]).binding(path(stack, (String)pairs[i + 1]));
		}
		XrInteractionProfileSuggestedBinding suggested = XrInteractionProfileSuggestedBinding.calloc(stack)
			.type$Default()
			.interactionProfile(path(stack, profile))
			.suggestedBindings(bindings);
		int result = xrSuggestInteractionProfileBindings(instance, suggested);
		if (XR_FAILED(result)) Gdx.app.log(TAG, "Bindings for " + profile + " rejected: " + XrResults.name(result));
	}

	private void allocateFrameStructs () {
		activeSets = XrActiveActionSet.calloc(1);
		activeSets.get(0).actionSet(actionSet).subactionPath(XR_NULL_PATH);
		syncInfo = XrActionsSyncInfo.calloc().type$Default().activeActionSets(activeSets);
		getInfo = XrActionStateGetInfo.calloc().type$Default();
		poseState = XrActionStatePose.calloc().type$Default();
		floatState = XrActionStateFloat.calloc().type$Default();
		booleanState = XrActionStateBoolean.calloc().type$Default();
		vectorState = XrActionStateVector2f.calloc().type$Default();
		location = XrSpaceLocation.calloc().type$Default();
		hapticInfo = XrHapticActionInfo.calloc().type$Default().action(haptic);
		vibration = XrHapticVibration.calloc().type$Default();
		vibrationHeader = XrHapticBaseHeader.create(vibration.address());
	}

	/**
	 * Syncs actions and updates the controller state for this frame. Without focus the runtime
	 * delivers no input, so both hands are reset.
	 *
	 * @param time      predicted display time of the frame
	 * @param baseSpace space the poses are expressed in
	 * @param hasFocus  {@code true} if the session is {@code FOCUSED}
	 */
	void update (long time, XrSpace baseSpace, boolean hasFocus) {
		state.beginFrame();
		focused = hasFocus && check(xrSyncActions(session, syncInfo), "xrSyncActions") != XR_SESSION_NOT_FOCUSED;
		for (int h = 0; h < HANDS.length; h++) {
			XrHand hand = HANDS[h];
			if (!focused) {
				state.reset(hand);
				continue;
			}
			getInfo.subactionPath(handPaths[h]);
			getInfo.action(gripPose);
			check(xrGetActionStatePose(session, getInfo, poseState), "xrGetActionStatePose");
			if (!poseState.isActive()) {
				state.reset(hand);
				continue;
			}
			state.setActive(hand, true);
			state.setTrigger(hand, readFloat(trigger));
			state.setSqueeze(hand, readFloat(squeeze));

			getInfo.action(thumbstick);
			check(xrGetActionStateVector2f(session, getInfo, vectorState), "xrGetActionStateVector2f");
			if (vectorState.isActive()) {
				long v = vectorState.address() + XrActionStateVector2f.CURRENTSTATE;
				state.setThumbstick(hand, memGetFloat(v + XrVector2f.X), memGetFloat(v + XrVector2f.Y));
			} else {
				state.setThumbstick(hand, 0f, 0f);
			}

			for (int b = 0; b < BUTTONS.length; b++) {
				XrAction action = buttons[b];
				if (action == null) continue;
				getInfo.action(action);
				check(xrGetActionStateBoolean(session, getInfo, booleanState), "xrGetActionStateBoolean");
				state.setButton(hand, BUTTONS[b], booleanState.isActive() && booleanState.currentState());
			}

			XrPoses.locate(gripSpaces[h], baseSpace, time, location, state.getGripPose(hand));
			XrPoses.locate(aimSpaces[h], baseSpace, time, location, state.getAimPose(hand));
		}
	}

	private float readFloat (XrAction action) {
		getInfo.action(action);
		check(xrGetActionStateFloat(session, getInfo, floatState), "xrGetActionStateFloat");
		return floatState.isActive() ? floatState.currentState() : 0f;
	}

	/**
	 * Starts a vibration; ignored while the session has no focus.
	 *
	 * @param hand            which controller
	 * @param amplitude       strength in {@code [0, 1]}
	 * @param durationSeconds duration, {@code <= 0} for the runtime's minimal pulse
	 * @param frequencyHz     frequency, {@code 0} for the runtime's default
	 */
	void vibrate (XrHand hand, float amplitude, float durationSeconds, float frequencyHz) {
		if (!focused) return;
		hapticInfo.subactionPath(handPaths[hand.ordinal()]);
		vibration.amplitude(Math.max(0f, Math.min(1f, amplitude)))
			.duration(durationSeconds <= 0f ? XR_MIN_HAPTIC_DURATION : (long)(durationSeconds * 1e9))
			.frequency(frequencyHz <= 0f ? XR_FREQUENCY_UNSPECIFIED : frequencyHz);
		check(xrApplyHapticFeedback(session, hapticInfo, vibrationHeader), "xrApplyHapticFeedback");
	}

	/**
	 * Stops any running vibration; ignored while the session has no focus.
	 *
	 * @param hand which controller
	 */
	void stopVibration (XrHand hand) {
		if (!focused) return;
		hapticInfo.subactionPath(handPaths[hand.ordinal()]);
		check(xrStopHapticFeedback(session, hapticInfo), "xrStopHapticFeedback");
	}

	/** Logs the interaction profile currently bound for each hand (called on profile-change events). */
	void logInteractionProfiles () {
		try (MemoryStack stack = stackPush()) {
			XrInteractionProfileState profile = XrInteractionProfileState.calloc(stack).type$Default();
			IntBuffer length = stack.mallocInt(1);
			ByteBuffer name = stack.malloc(XR_MAX_PATH_LENGTH);
			for (int h = 0; h < HANDS.length; h++) {
				check(xrGetCurrentInteractionProfile(session, handPaths[h], profile), "xrGetCurrentInteractionProfile");
				String text = "none";
				if (profile.interactionProfile() != XR_NULL_PATH) {
					check(xrPathToString(instance, profile.interactionProfile(), length, name), "xrPathToString");
					text = MemoryUtil.memUTF8(name, length.get(0) - 1);
				}
				Gdx.app.log(TAG, "Interaction profile " + HANDS[h] + ": " + text);
			}
		}
	}

	/** Destroys spaces, actions and the action set. Must run before the session is destroyed. */
	void dispose () {
		for (int h = 0; h < HANDS.length; h++) {
			if (gripSpaces[h] != null) xrDestroySpace(gripSpaces[h]);
			if (aimSpaces[h] != null) xrDestroySpace(aimSpaces[h]);
			gripSpaces[h] = aimSpaces[h] = null;
		}
		if (actionSet != null) xrDestroyActionSet(actionSet); // also destroys its actions
		actionSet = null;
		if (activeSets != null) {
			activeSets.free();
			syncInfo.free();
			getInfo.free();
			poseState.free();
			floatState.free();
			booleanState.free();
			vectorState.free();
			location.free();
			hapticInfo.free();
			vibration.free();
			activeSets = null;
		}
	}
}

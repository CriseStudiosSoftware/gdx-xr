package com.crisestudios.gdx.xr.lwjgl3;

import static com.crisestudios.gdx.xr.lwjgl3.XrResults.check;
import static org.lwjgl.openxr.EXTHandTracking.*;
import static org.lwjgl.openxr.EXTHandTrackingDataSource.XR_HAND_TRACKING_DATA_SOURCE_UNOBSTRUCTED_EXT;
import static org.lwjgl.openxr.XR10.XR_SPACE_LOCATION_ORIENTATION_VALID_BIT;
import static org.lwjgl.openxr.XR10.XR_SPACE_LOCATION_POSITION_VALID_BIT;
import static org.lwjgl.openxr.XR10.xrGetSystemProperties;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.system.MemoryUtil.memGetFloat;
import static org.lwjgl.system.MemoryUtil.memGetLong;

import com.badlogic.gdx.Gdx;
import com.crisestudios.gdx.xr.XrHand;
import com.crisestudios.gdx.xr.XrHandJoints;
import com.crisestudios.gdx.xr.XrPose;
import org.lwjgl.PointerBuffer;
import org.lwjgl.openxr.XrHandJointLocationEXT;
import org.lwjgl.openxr.XrHandJointLocationsEXT;
import org.lwjgl.openxr.XrHandJointsLocateInfoEXT;
import org.lwjgl.openxr.XrHandTrackerCreateInfoEXT;
import org.lwjgl.openxr.XrHandTrackerEXT;
import org.lwjgl.openxr.XrHandTrackingDataSourceInfoEXT;
import org.lwjgl.openxr.XrHandTrackingDataSourceStateEXT;
import org.lwjgl.openxr.XrInstance;
import org.lwjgl.openxr.XrSession;
import org.lwjgl.openxr.XrSpace;
import org.lwjgl.openxr.XrSystemHandTrackingPropertiesEXT;
import org.lwjgl.openxr.XrSystemProperties;
import org.lwjgl.system.MemoryStack;

/**
 * Desktop hand tracking via {@code XR_EXT_hand_tracking} (e.g. Meta Horizon Link, SteamVR with
 * hand-tracking capable devices). Writes both hands' 26 joints into an {@link XrHandJoints} every
 * frame without allocating.
 * <p>
 * Some runtimes (SteamVR) also report a hand skeleton simulated from the held controllers. With
 * {@code XR_EXT_hand_tracking_data_source} only optically tracked ("unobstructed") hands are
 * requested, so a hand counts as tracked only when the controllers are put down, as on the Quest.
 */
final class XrHandTracking {

	private static final XrHand[] HANDS = XrHand.values();

	private final XrHandTrackerEXT[] trackers = new XrHandTrackerEXT[HANDS.length];
	private XrHandJointsLocateInfoEXT locateInfo;
	private XrHandJointLocationsEXT locations;
	private XrHandJointLocationEXT.Buffer joints;
	/** Chained to {@link #locations} if the data-source extension is enabled, else {@code null}. */
	private XrHandTrackingDataSourceStateEXT dataSourceState;

	private XrHandTracking () {
	}

	/**
	 * Creates trackers for both hands if the system supports it.
	 *
	 * @param dataSourceExtension whether {@code XR_EXT_hand_tracking_data_source} was enabled
	 * @return the hand tracking, or {@code null} if the system has none (logged)
	 */
	static XrHandTracking create (XrInstance instance, long systemId, XrSession session, boolean dataSourceExtension) {
		try (MemoryStack stack = stackPush()) {
			XrSystemHandTrackingPropertiesEXT handProperties = XrSystemHandTrackingPropertiesEXT.calloc(stack).type$Default();
			XrSystemProperties properties = XrSystemProperties.calloc(stack).type$Default().next(handProperties.address());
			check(xrGetSystemProperties(instance, systemId, properties), "xrGetSystemProperties");
			if (!handProperties.supportsHandTracking()) {
				Gdx.app.log("gdx-xr", "Hand tracking not supported by the system");
				return null;
			}
			XrHandTracking tracking = new XrHandTracking();
			PointerBuffer handle = stack.mallocPointer(1);
			long next = 0L;
			if (dataSourceExtension) {
				next = XrHandTrackingDataSourceInfoEXT.calloc(stack)
					.type$Default()
					.requestedDataSources(stack.ints(XR_HAND_TRACKING_DATA_SOURCE_UNOBSTRUCTED_EXT))
					.address();
			}
			for (int h = 0; h < HANDS.length; h++) {
				XrHandTrackerCreateInfoEXT createInfo = XrHandTrackerCreateInfoEXT.calloc(stack)
					.type$Default()
					.next(next)
					.hand(HANDS[h] == XrHand.LEFT ? XR_HAND_LEFT_EXT : XR_HAND_RIGHT_EXT)
					.handJointSet(XR_HAND_JOINT_SET_DEFAULT_EXT);
				check(xrCreateHandTrackerEXT(session, createInfo, handle), "xrCreateHandTrackerEXT");
				tracking.trackers[h] = new XrHandTrackerEXT(handle.get(0), session);
			}
			tracking.joints = XrHandJointLocationEXT.calloc(XR_HAND_JOINT_COUNT_EXT);
			tracking.locations = XrHandJointLocationsEXT.calloc().type$Default().jointLocations(tracking.joints);
			if (dataSourceExtension) {
				tracking.dataSourceState = XrHandTrackingDataSourceStateEXT.calloc().type$Default();
				tracking.locations.next(tracking.dataSourceState.address());
			}
			tracking.locateInfo = XrHandJointsLocateInfoEXT.calloc().type$Default();
			Gdx.app.log("gdx-xr", "Hand tracking: enabled" + (dataSourceExtension ? " (optical hands only)" : ""));
			return tracking;
		}
	}

	/**
	 * Locates both hands. Without focus, or when a hand is not tracked, it reads as untracked.
	 *
	 * @param time      predicted display time
	 * @param baseSpace application reference space
	 * @param focused   whether the session has input focus
	 * @param out       receives the joint data
	 */
	void update (long time, XrSpace baseSpace, boolean focused, XrHandJoints out) {
		locateInfo.baseSpace(baseSpace).time(time);
		for (int h = 0; h < HANDS.length; h++) {
			XrHand hand = HANDS[h];
			out.reset(hand);
			if (!focused) continue;
			check(xrLocateHandJointsEXT(trackers[h], locateInfo, locations), "xrLocateHandJointsEXT");
			if (!locations.isActive()) continue;
			// a runtime may still deliver controller-simulated hands: ignore them
			if (dataSourceState != null
				&& (!dataSourceState.isActive() || dataSourceState.dataSource() != XR_HAND_TRACKING_DATA_SOURCE_UNOBSTRUCTED_EXT)) continue;
			out.setTracked(hand, true);
			long base = joints.address();
			for (int j = 0; j < XR_HAND_JOINT_COUNT_EXT; j++) {
				long address = base + (long)j * XrHandJointLocationEXT.SIZEOF;
				long flags = memGetLong(address + XrHandJointLocationEXT.LOCATIONFLAGS);
				XrPose pose = out.getPose(hand, j);
				XrPoses.read(address + XrHandJointLocationEXT.POSE, pose);
				pose.orientationValid = (flags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT) != 0;
				pose.positionValid = (flags & XR_SPACE_LOCATION_POSITION_VALID_BIT) != 0;
				out.setRadius(hand, j, memGetFloat(address + XrHandJointLocationEXT.RADIUS));
			}
		}
	}

	void dispose () {
		for (int h = 0; h < trackers.length; h++) {
			if (trackers[h] != null) xrDestroyHandTrackerEXT(trackers[h]);
			trackers[h] = null;
		}
		if (joints != null) {
			joints.free();
			locations.free();
			locateInfo.free();
			if (dataSourceState != null) dataSourceState.free();
			dataSourceState = null;
			joints = null;
		}
	}
}
